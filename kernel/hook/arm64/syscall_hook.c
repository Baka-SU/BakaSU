#ifdef __aarch64__

#include "../syscall_hook.h"

#include <linux/kallsyms.h>
#include <linux/mutex.h>
#include <linux/version.h>
#include <linux/compat.h>
#include <asm/cacheflush.h>
#include "infra/symbol_resolver.h"
#include "core/unload.h"
#include "../patch_memory.h"
#include "arch.h"
#include "klog.h" // IWYU pragma: keep

// https://github.com/torvalds/linux/commit/7fe33e9f662c0a2f5110be4afff0a24e0c123540
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 11, 0) || defined(KSU_COMPAT_HAS_NR_COMPAT32_SYSCALLS)
#include <asm/unistd_compat_32.h>
#define __NR_compat_syscalls __NR_compat32_syscalls
#else
#include <asm/unistd.h>
#endif

syscall_fn_t *ksu_syscall_table = NULL;
int ksu_dispatcher_nr = -1;
#ifdef CONFIG_COMPAT
syscall_fn_t *ksu_compat_syscall_table = NULL;
int ksu_compat_dispatcher_nr = -1;
#endif

long __nocfi ksu_call_syscall(int nr, const struct pt_regs *regs)
{
#ifdef CONFIG_COMPAT
    if (is_compat_task())
        return ksu_compat_syscall_table[nr](regs);
#endif
    return ksu_syscall_table[nr](regs);
}

// Hook registration table — read with READ_ONCE from tracepoint/dispatcher
// context, written with WRITE_ONCE from init/exit context.
static ksu_syscall_hook_fn syscall_hooks[__NR_syscalls];

#ifdef CONFIG_COMPAT
static ksu_syscall_hook_fn compat_syscall_hooks[__NR_compat_syscalls];
#endif

// Track all hooked syscall entries for restoration.
// Protected by hooked_entries_lock.
struct syscall_hook_entry {
    int nr;
    syscall_fn_t orig;
};

static DEFINE_MUTEX(hooked_entries_lock);
static struct syscall_hook_entry hooked_entries[16];
static int hooked_count = 0;
#ifdef CONFIG_COMPAT
static struct syscall_hook_entry hooked_compat_entries[16];
static int compat_hooked_count = 0;
#endif

static int patch_syscall_table(int nr, syscall_fn_t fn)
{
    if (ksu_syscall_table == NULL)
        return -ENOENT;
    if (nr < 0 || nr >= __NR_syscalls)
        return -EINVAL;

    pr_info("patch syscall %d, 0x%lx -> 0x%lx\n", nr, (unsigned long)READ_ONCE(ksu_syscall_table[nr]),
            (unsigned long)fn);

    if (ksu_patch_text(&ksu_syscall_table[nr], &fn, sizeof(fn), KSU_PATCH_TEXT_FLUSH_DCACHE)) {
        pr_err("patch syscall %d failed\n", nr);
        return -EIO;
    }

    return 0;
}

#ifdef CONFIG_COMPAT
static int patch_compat_syscall_table(int nr, syscall_fn_t fn)
{
    if (ksu_compat_syscall_table == NULL)
        return -ENOENT;
    if (nr < 0 || nr >= __NR_compat_syscalls)
        return -EINVAL;

    pr_info("patch syscall %d, 0x%lx -> 0x%lx\n", nr, (unsigned long)READ_ONCE(ksu_compat_syscall_table[nr]),
            (unsigned long)fn);

    if (ksu_patch_text(&ksu_compat_syscall_table[nr], &fn, sizeof(fn), KSU_PATCH_TEXT_FLUSH_DCACHE)) {
        pr_err("patch syscall %d failed\n", nr);
        return -EIO;
    }

    return 0;
}
#endif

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
        }
    }

    patch_syscall_table(nr, fn);

    mutex_unlock(&hooked_entries_lock);
}

#ifdef CONFIG_COMPAT
// Direct syscall table patching: overwrite compat_syscall_table[nr] with fn,
// save original to *old, and record for restoration at module exit.
void ksu_compat_syscall_table_hook(int nr, syscall_fn_t fn, syscall_fn_t *old)
{
    if (ksu_compat_syscall_table == NULL)
        return;
    if (nr < 0 || nr >= __NR_compat_syscalls) {
        pr_info("invalid nr: %d\n", nr);
        return;
    }

    mutex_lock(&hooked_entries_lock);

    // Record for later restoration
    int i;
    bool found = false;
    syscall_fn_t cur = READ_ONCE(ksu_compat_syscall_table[nr]);
    syscall_fn_t orig = cur;
    for (i = 0; i < compat_hooked_count; i++) {
        if (hooked_compat_entries[i].nr == nr) {
            found = true;
            orig = hooked_compat_entries[i].orig;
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
        if (compat_hooked_count < ARRAY_SIZE(hooked_compat_entries)) {
            hooked_compat_entries[compat_hooked_count].nr = nr;
            hooked_compat_entries[compat_hooked_count].orig = orig;
            compat_hooked_count++;
        } else {
            pr_warn("hooked_compat_entries full, cannot track syscall %d for restoration\n", nr);
        }
    }

    patch_compat_syscall_table(nr, fn);

    mutex_unlock(&hooked_entries_lock);
}
#endif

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

#ifdef CONFIG_COMPAT
// Restore compat_syscall_table[nr] to its original value and remove from tracking list.
void ksu_compat_syscall_table_unhook(int nr)
{
    int i;
    if (ksu_compat_syscall_table == NULL)
        return;
    if (nr < 0 || nr >= __NR_compat_syscalls) {
        pr_info("invalid nr: %d\n", nr);
        return;
    }

    mutex_lock(&hooked_entries_lock);

    for (i = 0; i < compat_hooked_count; i++) {
        if (hooked_compat_entries[i].nr == nr) {
            if (patch_compat_syscall_table(nr, hooked_compat_entries[i].orig)) {
                mutex_unlock(&hooked_entries_lock);
                return;
            }
            // Remove entry by swapping with last
            hooked_compat_entries[i] = hooked_compat_entries[--compat_hooked_count];
            mutex_unlock(&hooked_entries_lock);
            pr_info("unhooked syscall %d\n", nr);
            return;
        }
    }

    mutex_unlock(&hooked_entries_lock);
    pr_warn("syscall %d not found in hooked entries\n", nr);
}
#endif

static int __init ksu_find_ni_syscall_slots(int *out_slots, int max_slots)
{
    unsigned long ni_syscall;
    int i, count = 0;

    if (!ksu_syscall_table || max_slots <= 0)
        return 0;

    ni_syscall = (unsigned long)ksu_resolve_symbol_for_functable_hook("__arm64_sys_ni_syscall");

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

#ifdef CONFIG_COMPAT
static int __init ksu_compat_find_ni_syscall_slots(int *out_slots, int max_slots)
{
    unsigned long ni_syscall;
    int i, count = 0;

    if (!ksu_compat_syscall_table || max_slots <= 0)
        return 0;

    ni_syscall = (unsigned long)ksu_resolve_symbol_for_functable_hook("__arm64_sys_ni_syscall");

    pr_info("compat_sys_ni_syscall: 0x%lx\n", ni_syscall);

    if (!ni_syscall)
        return 0;

    for (i = 0; i < __NR_compat_syscalls && count < max_slots; i++) {
        if ((unsigned long)ksu_compat_syscall_table[i] == ni_syscall) {
            out_slots[count++] = i;
            pr_info("compat_sys_ni_syscall %d: %d\n", count, i);
        }
    }

    return count;
}
#endif

// Unified dispatcher: native calls read the original NR from x8; compat calls
// read it from arm32 r7 (pt_regs.regs[7]).
// Validates that syscallno matches our dispatcher slot (i.e. we redirected it),
// otherwise it's a spurious call — return -ENOSYS.
static long __nocfi ksu_dispatch_syscall(const struct pt_regs *regs)
{
    int orig_nr;

#ifdef CONFIG_COMPAT
    if (is_compat_task())
        goto compat;
#endif

    if (regs->syscallno != ksu_dispatcher_nr)
        return -ENOSYS;

    orig_nr = (int)PT_REGS_ORIG_SYSCALL(regs);

    if (regs->syscallno == orig_nr)
        return -ENOSYS;

    // Restore registers to original state before dispatching
    ((struct pt_regs *)regs)->syscallno = orig_nr;
    PT_REGS_ORIG_SYSCALL((struct pt_regs *)regs) = orig_nr;

    if (likely(orig_nr >= 0 && orig_nr < __NR_syscalls)) {
        ksu_syscall_hook_fn fn = READ_ONCE(syscall_hooks[orig_nr]);
        if (likely(fn))
            return fn(orig_nr, regs);
    }

    return -ENOSYS;
compat:
#ifdef CONFIG_COMPAT
    if (regs->syscallno != ksu_compat_dispatcher_nr)
        return -ENOSYS;

    /* arm32 uses r7 for the syscall number; x8 is an ordinary argument. */
    orig_nr = (int)(u32)PT_REGS_ORIG_SYSCALL(regs);

    if (regs->syscallno == orig_nr)
        return -ENOSYS;

    // Restore registers to original state before dispatching
    ((struct pt_regs *)regs)->syscallno = orig_nr;

    if (likely(orig_nr >= 0 && orig_nr < __NR_compat_syscalls)) {
        ksu_syscall_hook_fn fn = READ_ONCE(compat_syscall_hooks[orig_nr]);
        if (likely(fn))
            return fn(orig_nr, regs);
    }

    return -ENOSYS;
#else
    return -ENOSYS;
#endif
}

static long __nocfi ksu_syscall_dispatcher(const struct pt_regs *regs)
{
    int idx = ksu_unload_callback_enter();
    long ret = ksu_dispatch_syscall(regs);

    ksu_unload_callback_exit(idx);
    return ret;
}

// Register a handler into the dispatcher's routing table.
// Does not modify the syscall table — the dispatcher slot is shared by all hooks.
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

#ifdef CONFIG_COMPAT
// Register a handler into the dispatcher's routing table.
// Does not modify the compat syscall table — the dispatcher slot is shared by all hooks.
int ksu_register_compat_syscall_hook(int nr, ksu_syscall_hook_fn fn)
{
    if (nr < 0 || nr >= __NR_compat_syscalls)
        return -EINVAL;
    if (READ_ONCE(compat_syscall_hooks[nr])) {
        pr_warn("compat syscall hook for nr=%d already registered, skip\n", nr);
        return -EEXIST;
    }
    WRITE_ONCE(compat_syscall_hooks[nr], fn);
    pr_info("registered compat syscall hook for nr=%d\n", nr);
    return 0;
}
#endif

// Remove a handler from the dispatcher's routing table.
// The syscall table is not touched — only the dispatcher stops routing this nr.
void ksu_unregister_syscall_hook(int nr)
{
    if (nr < 0 || nr >= __NR_syscalls)
        return;
    WRITE_ONCE(syscall_hooks[nr], NULL);
    pr_info("unregistered syscall hook for nr=%d\n", nr);
}

#ifdef CONFIG_COMPAT
// Remove a handler from the dispatcher's routing table.
// The syscall table is not touched — only the dispatcher stops routing this nr.
void ksu_unregister_compat_syscall_hook(int nr)
{
    if (nr < 0 || nr >= __NR_compat_syscalls)
        return;
    WRITE_ONCE(compat_syscall_hooks[nr], NULL);
    pr_info("unregistered compat syscall hook for nr=%d\n", nr);
}
#endif

bool ksu_has_syscall_hook(int nr)
{
    if (nr < 0 || nr >= __NR_syscalls)
        return false;
    return READ_ONCE(syscall_hooks[nr]) != NULL;
}

#ifdef CONFIG_COMPAT
bool ksu_has_compat_syscall_hook(int nr)
{
    if (nr < 0 || nr >= __NR_compat_syscalls)
        return false;
    return READ_ONCE(compat_syscall_hooks[nr]) != NULL;
}
#endif

void __init ksu_syscall_hook_init(void)
{
    int ni_slot;

    memset(syscall_hooks, 0, sizeof(syscall_hooks));

    ksu_syscall_table = (syscall_fn_t *)ksu_resolve_symbol_for_functable_hook("sys_call_table");
    pr_info("sys_call_table=0x%lx", (unsigned long)ksu_syscall_table);

    if (!ksu_syscall_table) {
#ifdef CONFIG_COMPAT
        goto init_compat_dispatcher;
#else
        return;
#endif
    }

    // Find one ni_syscall slot for the dispatcher
    if (ksu_find_ni_syscall_slots(&ni_slot, 1) < 1) {
        pr_err("failed to find ni_syscall slot for dispatcher\n");
#ifdef CONFIG_COMPAT
        goto init_compat_dispatcher;
#else
        return;
#endif
    }

    ksu_dispatcher_nr = ni_slot;
    ksu_syscall_table_hook(ksu_dispatcher_nr, (syscall_fn_t)ksu_syscall_dispatcher, NULL);
    pr_info("dispatcher installed at slot %d\n", ksu_dispatcher_nr);
#ifdef CONFIG_COMPAT
init_compat_dispatcher:
    memset(compat_syscall_hooks, 0, sizeof(compat_syscall_hooks));

    ksu_compat_syscall_table = (syscall_fn_t *)ksu_resolve_symbol_for_functable_hook("compat_sys_call_table");
    pr_info("compat_sys_call_table=0x%lx", (unsigned long)ksu_compat_syscall_table);

    if (!ksu_compat_syscall_table)
        return;

    // Find one ni_syscall slot for the dispatcher
    if (ksu_compat_find_ni_syscall_slots(&ni_slot, 1) < 1) {
        pr_err("failed to find ni_syscall slot for compat dispatcher\n");
        return;
    }

    ksu_compat_dispatcher_nr = ni_slot;
    ksu_compat_syscall_table_hook(ksu_compat_dispatcher_nr, (syscall_fn_t)ksu_syscall_dispatcher, NULL);
    pr_info("compat dispatcher installed at slot %d\n", ksu_compat_dispatcher_nr);
#endif
}

int ksu_syscall_hook_quiesce(void)
{
    int ret = 0;
    int i;

    mutex_lock(&hooked_entries_lock);
    for (i = hooked_count - 1; i >= 0; i--) {
        struct syscall_hook_entry *entry = &hooked_entries[i];

        if (patch_syscall_table(entry->nr, entry->orig))
            ret = -EIO;
        else
            *entry = hooked_entries[--hooked_count];
    }
#ifdef CONFIG_COMPAT
    for (i = compat_hooked_count - 1; i >= 0; i--) {
        struct syscall_hook_entry *entry = &hooked_compat_entries[i];

        if (patch_compat_syscall_table(entry->nr, entry->orig))
            ret = -EIO;
        else
            *entry = hooked_compat_entries[--compat_hooked_count];
    }
#endif
    mutex_unlock(&hooked_entries_lock);

    return ret;
}

void __exit ksu_syscall_hook_exit(void)
{
    ksu_syscall_hook_quiesce();

    // Now that the syscall table is restored, clear internal state.
    // At this point the tracepoint is already unregistered and synchronized
    // (done by ksu_syscall_hook_manager_exit before calling us), so no new
    // dispatches will occur.
    memset(syscall_hooks, 0, sizeof(syscall_hooks));
    ksu_dispatcher_nr = -1;
#ifdef CONFIG_COMPAT
    ksu_compat_dispatcher_nr = -1;
#endif

    pr_info("all syscall hooks restored\n");
}

#endif /* __aarch64__ */
