/* SPDX-License-Identifier: GPL-2.0-only */
#if defined(__riscv)

#include "../syscall_hook.h"

#include <linux/kallsyms.h>
#include <linux/mutex.h>
#include <asm/cacheflush.h>
#include <asm/unistd.h>
#include "core/unload.h"
#include "infra/symbol_resolver.h"
#include "../patch_memory.h"
#include "arch.h"
#include "klog.h" // IWYU pragma: keep
#include "syscall_regs.h"

syscall_fn_t *ksu_syscall_table = NULL;
int ksu_dispatcher_nr = -1;

long ksu_call_syscall(int nr, const struct pt_regs *regs)
{
#ifdef CONFIG_COMPAT
    if (unlikely(is_compat_task())) {
        pr_err("compat but hooked! Please report this as a issue");
        return -EOPNOTSUPP;
    }
#endif

    return ksu_syscall_table[nr](regs);
}

// Hook registration table: read with READ_ONCE from tracepoint/dispatcher
// context, written with WRITE_ONCE from init/exit context.
static ksu_syscall_hook_fn syscall_hooks[__NR_syscalls];

// Track all hooked syscall entries for restoration.
// Protected by hooked_entries_lock.
struct syscall_hook_entry {
    int nr;
    syscall_fn_t orig;
};

static DEFINE_MUTEX(hooked_entries_lock);
static struct syscall_hook_entry hooked_entries[16];
static int hooked_count = 0;

static int patch_syscall_table(int nr, syscall_fn_t fn)
{
    if (ksu_syscall_table == NULL)
        return -ENOENT;
    if (nr < 0 || nr >= __NR_syscalls)
        return -EINVAL;

    pr_info("patch syscall %d, 0x%lx -> 0x%lx\n", nr, (unsigned long)READ_ONCE(ksu_syscall_table[nr]),
            (unsigned long)fn);

    if (ksu_patch_text(&ksu_syscall_table[nr], &fn, sizeof(fn), KSU_PATCH_TEXT_FLUSH_DCACHE) ||
        READ_ONCE(ksu_syscall_table[nr]) != fn) {
        pr_err("patch syscall %d failed\n", nr);
        return -EIO;
    }

    return 0;
}

// Direct syscall table patching: overwrite syscall_table[nr] with fn,
// save original to *old, and record for restoration at module exit.
void ksu_syscall_table_hook(int nr, syscall_fn_t fn, syscall_fn_t *old)
{
    if (ksu_syscall_table == NULL)
        return;
    if (nr < 0 || nr >= __NR_syscalls) {
        pr_info("invalid nr: %d\n", nr);
        return;
    }

    mutex_lock(&hooked_entries_lock);

    // Record for later restoration
    int i;
    bool found = false;
    syscall_fn_t cur = READ_ONCE(ksu_syscall_table[nr]);
    syscall_fn_t orig = cur;
    for (i = 0; i < hooked_count; i++) {
        if (hooked_entries[i].nr == nr) {
            found = true;
            orig = hooked_entries[i].orig;
            break;
        }
    }
    if (old)
        *old = orig;

    if (found && cur == fn) {
        mutex_unlock(&hooked_entries_lock);
        return;
    }

    if (!found) {
        if (hooked_count < ARRAY_SIZE(hooked_entries)) {
            hooked_entries[hooked_count].nr = nr;
            hooked_entries[hooked_count].orig = orig;
            hooked_count++;
        } else {
            pr_warn("hooked_entries full, cannot track syscall %d for restoration\n", nr);
            mutex_unlock(&hooked_entries_lock);
            return;
        }
    }

    patch_syscall_table(nr, fn);

    mutex_unlock(&hooked_entries_lock);
}

// Restore syscall_table[nr] to its original value and remove from tracking list.
void ksu_syscall_table_unhook(int nr)
{
    int i;

    if (ksu_syscall_table == NULL)
        return;
    if (nr < 0 || nr >= __NR_syscalls)
        return;

    mutex_lock(&hooked_entries_lock);

    for (i = 0; i < hooked_count; i++) {
        if (hooked_entries[i].nr == nr) {
            if (patch_syscall_table(nr, hooked_entries[i].orig)) {
                mutex_unlock(&hooked_entries_lock);
                return;
            }
            // Remove entry by swapping with last
            hooked_entries[i] = hooked_entries[--hooked_count];
            mutex_unlock(&hooked_entries_lock);
            pr_info("unhooked syscall %d\n", nr);
            return;
        }
    }

    mutex_unlock(&hooked_entries_lock);
    pr_warn("syscall %d not found in hooked entries\n", nr);
}

static int __init ksu_find_ni_syscall_slots(int *out_slots, int max_slots)
{
    unsigned long ni_syscall;
    int i, count = 0;

    if (!ksu_syscall_table || max_slots <= 0)
        return 0;

    ni_syscall = (unsigned long)ksu_resolve_symbol_for_functable_hook("__riscv_sys_ni_syscall");

    pr_info("sys_ni_syscall: 0x%lx\n", ni_syscall);

    if (!ni_syscall)
        return 0;

    for (i = 0; i < __NR_syscalls && count < max_slots; i++) {
        if ((unsigned long)ksu_syscall_table[i] == ni_syscall) {
            out_slots[count++] = i;
            pr_info("ni_syscall %d: %d\n", count, i);
        }
    }

    return count;
}

/* The tracepoint saves the original NR in the return slot a0 and redirects
 * a7. Argument zero remains in orig_a0, just as for a normal RISC-V syscall.
 */
static long __nocfi ksu_dispatch_syscall(const struct pt_regs *regs)
{
    /* Restore the trap state before the real handler (and signal restart)
     * sees it. Do not use a user argument register as scratch storage.
     */
    int orig_nr = ksu_riscv_restore_syscall((struct pt_regs *)regs, ksu_dispatcher_nr, __NR_syscalls);
    if (orig_nr < 0)
        return orig_nr;

    if (likely(orig_nr >= 0 && orig_nr < __NR_syscalls)) {
        ksu_syscall_hook_fn fn = READ_ONCE(syscall_hooks[orig_nr]);
        if (likely(fn))
            return fn(orig_nr, regs);
    }

    /* A hook may have been removed after sys_enter selected this dispatcher. */
    return ksu_syscall_table[orig_nr](regs);
}

static long ksu_syscall_dispatcher(const struct pt_regs *regs)
{
    int idx = ksu_unload_callback_enter();
    long ret = ksu_dispatch_syscall(regs);

    ksu_unload_callback_exit(idx);
    return ret;
}

// Register a handler into the dispatcher's routing table.
// Does not modify the syscall table; the dispatcher slot is shared by all hooks.
int ksu_register_syscall_hook(int nr, ksu_syscall_hook_fn fn)
{
    if (nr < 0 || nr >= __NR_syscalls)
        return -EINVAL;
    if (READ_ONCE(syscall_hooks[nr])) {
        pr_warn("syscall hook for nr=%d already registered, skip\n", nr);
        return -EEXIST;
    }
    WRITE_ONCE(syscall_hooks[nr], fn);
    pr_info("registered syscall hook for nr=%d\n", nr);
    return 0;
}

// Remove a handler from the dispatcher's routing table.
// The syscall table is not touched — only the dispatcher stops routing this nr.
void ksu_unregister_syscall_hook(int nr)
{
    if (nr < 0 || nr >= __NR_syscalls)
        return;
    WRITE_ONCE(syscall_hooks[nr], NULL);
    pr_info("unregistered syscall hook for nr=%d\n", nr);
}

bool ksu_has_syscall_hook(int nr)
{
    if (nr < 0 || nr >= __NR_syscalls)
        return false;
    return READ_ONCE(syscall_hooks[nr]) != NULL;
}

void __init ksu_syscall_hook_init(void)
{
    int ni_slot;

    memset(syscall_hooks, 0, sizeof(syscall_hooks));

    ksu_syscall_table = (syscall_fn_t *)ksu_resolve_symbol_for_functable_hook("sys_call_table");
    pr_info("sys_call_table=0x%lx", (unsigned long)ksu_syscall_table);

    if (!ksu_syscall_table)
        return;

    // Find one ni_syscall slot for the dispatcher
    if (ksu_find_ni_syscall_slots(&ni_slot, 1) < 1) {
        pr_err("failed to find ni_syscall slot for dispatcher\n");
        return;
    }

    ksu_dispatcher_nr = ni_slot;
    ksu_syscall_table_hook(ksu_dispatcher_nr, ksu_syscall_dispatcher, NULL);
    pr_info("dispatcher installed at slot %d\n", ksu_dispatcher_nr);
}

int ksu_syscall_hook_quiesce(void)
{
    int ret = 0;
    int i;

    mutex_lock(&hooked_entries_lock);
    for (i = hooked_count - 1; i >= 0; i--) {
        struct syscall_hook_entry *entry = &hooked_entries[i];

        if (READ_ONCE(ksu_syscall_table[entry->nr]) != entry->orig &&
            patch_syscall_table(entry->nr, entry->orig))
            ret = -EIO;
        else
            *entry = hooked_entries[--hooked_count];
    }
    mutex_unlock(&hooked_entries_lock);
    return ret;
}

void __exit ksu_syscall_hook_exit(void)
{
    memset(syscall_hooks, 0, sizeof(syscall_hooks));
    ksu_dispatcher_nr = -1;

    pr_info("all syscall hooks restored\n");
}

// stub here
// because i think no usecase
// ndk even no risc32 target
#ifdef CONFIG_COMPAT
// --- Dispatcher-based hook API (register/unregister) ---
// Register a handler into the dispatcher's routing table for syscall @nr.
// When a marked process invokes syscall @nr, the sys_enter tracepoint redirects
// it to the unified dispatcher, which looks up @fn by @nr and calls it.
// Does NOT modify the syscall table itself — the dispatcher slot is shared.
// Returns 0 on success, -EEXIST if already registered, -EINVAL if nr invalid.
int ksu_register_compat_syscall_hook(int nr, ksu_syscall_hook_fn fn)
{
    return -EOPNOTSUPP;
}

// Remove a handler from the dispatcher's routing table for syscall @nr.
// The syscall table is not touched — only the dispatcher stops routing @nr.
void ksu_unregister_compat_syscall_hook(int nr)
{
    // do nothing
}

// Check if a handler is registered in the dispatcher for syscall @nr.
bool ksu_has_compat_syscall_hook(int nr)
{
    return false;
}

// --- Direct syscall table patching API (hook/unhook) ---
// Directly overwrite syscall_table[@nr] with @fn using fixmap + stop_machine.
// Saves the original handler to *@old (if non-NULL) and records the entry
// for restoration at module exit. Use this for boot-time hooks that replace
// a real syscall entry (e.g. ksud hooking __NR_execve/__NR_read/__NR_fstat).
void ksu_compat_syscall_table_hook(int nr, syscall_fn_t fn, syscall_fn_t *old)
{
    // do nothing
}

void ksu_compat_syscall_table_unhook(int nr)
{
    // do nothing
}
#endif

#endif /* __riscv */
