#ifdef __x86_64__

#include "../syscall_hook.h"

#include <linux/kallsyms.h>
#include <linux/module.h>
#include <linux/mutex.h>
#include <linux/nospec.h>
#include <asm/cacheflush.h>
#include "core/unload.h"
#include "infra/static_call.h"
#include "infra/symbol_resolver.h"
#include "../patch_memory.h"
#include "arch.h"
#include "klog.h" // IWYU pragma: keep

sys_call_ptr_t *ksu_syscall_table = NULL;
int ksu_dispatcher_nr = -1;

long ksu_call_syscall(int nr, const struct pt_regs *regs)
{
#ifdef CONFIG_COMPAT
    if (unlikely(in_compat_syscall())) {
        pr_err("compat but hooked! Please report this as a issue");
        return -EOPNOTSUPP;
    }
#endif

    return ksu_syscall_table[nr](regs);
}

#ifndef __NR_syscalls
#define __NR_syscalls (__NR_syscall_max + 1)
#endif

// Hook registration table — read with READ_ONCE from tracepoint/dispatcher
// context, written with WRITE_ONCE from init/exit context.
static ksu_syscall_hook_fn syscall_hooks[__NR_syscalls];

// Track all hooked syscall entries for restoration.
// Protected by hooked_entries_lock.
struct syscall_hook_entry {
    int nr;
    sys_call_ptr_t orig;
};

static DEFINE_MUTEX(hooked_entries_lock);
static struct syscall_hook_entry hooked_entries[16];
static int hooked_count = 0;

static int patch_syscall_table(int nr, sys_call_ptr_t fn)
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
void ksu_syscall_table_hook(int nr, sys_call_ptr_t fn, sys_call_ptr_t *old)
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
    sys_call_ptr_t cur = READ_ONCE(ksu_syscall_table[nr]);
    sys_call_ptr_t orig = cur;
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

static int ksu_find_ni_syscall_slots(int *out_slots, int max_slots)
{
    unsigned long ni_syscall;
    int i, count = 0;

    if (!ksu_syscall_table || max_slots <= 0)
        return 0;

    ni_syscall = (unsigned long)ksu_resolve_symbol_for_functable_hook("__x64_sys_ni_syscall");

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

// Unified dispatcher: reads original NR from orig_ax, dispatches to handler.
// Validates that orig_ax matches our dispatcher slot (i.e. we redirected it),
// otherwise it's a spurious call — return -ENOSYS.
static long __nocfi ksu_dispatch_syscall(const struct pt_regs *regs)
{
    if (regs->orig_ax != ksu_dispatcher_nr)
        return -ENOSYS;

    // On x86_64, orig_ax was overwritten by our tracepoint to route here.
    // The original syscall number passed by userspace is still sitting untouched in ax.
    int orig_nr = (int)regs->ax;

    if (regs->orig_ax == orig_nr)
        return -ENOSYS;

    // Restore registers to original state before dispatching
    ((struct pt_regs *)regs)->orig_ax = orig_nr;

    if (likely(orig_nr >= 0 && orig_nr < __NR_syscalls)) {
        ksu_syscall_hook_fn fn = READ_ONCE(syscall_hooks[orig_nr]);
        if (likely(fn))
            return fn(orig_nr, regs);
    }

    return -ENOSYS;
}

static long ksu_syscall_dispatcher(const struct pt_regs *regs)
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

// https://github.com/torvalds/linux/commit/1e3ad78334a69b36e107232e337f9d693dcc9df2
// harden syscall table was introduced in 6.9, but it was backported to almost
// all of GKI kernel except 5.10
#ifdef CONFIG_KSU_X86_PATCH_SYSCALL_DISPATCHER
static void *x64_sys_call_patch_addr;
static char x64_sys_call_patch_orig_insn[14];

extern long ksu_x86_sys_call(const struct pt_regs *regs, unsigned int nr);

// Kernels without x64_sys_call may also miss this commit (both landed in 6.9
// and were backported to GKI branches later), e.g. avd 13-5.15 and
// avd 14-6.1.23, so the syscall nr rewritten by the sys_enter tracepoint is
// never re-read:
// https://github.com/torvalds/linux/commit/fb13b11d53875e28e7fbf0c26b288e4ea676aa9f
// Patch the whole do_syscall_64 instead when x64_sys_call is not available.
// Limited to < 6.7: since 6.7 do_syscall_64 returns bool (SYSRET vs IRET),
// which this replacement does not implement.
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 7, 0) && !defined(CONFIG_X86_X32_ABI)
static void *do_syscall_64_patch_addr;
static char do_syscall_64_orig_insn[14];

KSU_DEFINE_STATIC_CALL(ksu_syscall_enter_from_user_mode, long, struct pt_regs *regs, long syscall);
void (*ksu_x86_finish_syscall)(struct pt_regs *regs);
extern void ksu_x86_do_syscall_64(void);

static __always_inline bool my_do_syscall_x64(struct pt_regs *regs, int nr)
{
    /*
	 * Convert negative numbers to very high and thus out of range
	 * numbers for comparisons.
	 */
    unsigned int unr = nr;

    if (likely(unr < NR_syscalls)) {
        unr = array_index_nospec(unr, NR_syscalls);
        regs->ax = ksu_syscall_table[unr](regs);
        return true;
    }
    return false;
}

struct pt_regs *__nocfi notrace ksu_x86_dispatch_legacy(struct pt_regs *regs, int nr)
{
    nr = ksu_static_call(ksu_syscall_enter_from_user_mode)(regs, nr);
    // Pick up the tracepoint's nr rewrite unless the syscall is skipped (-1, e.g. seccomp)
    if (nr != -1)
        nr = syscall_get_nr(current, regs);

    // AVD doesn't have x32 support after A13, we can ignore do_syscall_x32

    if (!my_do_syscall_x64(regs, nr) && nr != -1) {
        /* Invalid system call, but still a system call. */
        regs->ax = -ENOSYS;
    }

    return regs;
}
#endif
#endif

static void patch_abs_jump(const char *sym, void **patch_addr, void *target, char backup[14])
{
    *patch_addr = (void *)find_kernel_symbol_exact(sym);
    pr_info("%s=0x%lx\n", sym, (unsigned long)*patch_addr);
    if (*patch_addr) {
        pr_info("patching %s\n", sym);
        // skip endbr64
        static const char endbr64_insn[] = {
            // clang-format off
            0xf3, 0x0f, 0x1e, 0xfa
            // clang-format on
        };
        if (memcmp((void *)*patch_addr, endbr64_insn, sizeof(endbr64_insn)) == 0) {
            pr_info("%s: skip endbr64\n", sym);
            *patch_addr = (void *)((char *)(*patch_addr) + 4);
        }
        // clang-format off
        char buf[] = {
            // jmp *(%rip) = addr
            0xff, 0x25, 0x00, 0x00, 0x00, 0x00,
            // addr: .quad 0
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        };
        // clang-format on
        *((void **)(buf + 6)) = target;
        memcpy(backup, *patch_addr, sizeof(buf));
        int ret = ksu_patch_text(*patch_addr, buf, sizeof(buf), KSU_PATCH_TEXT_FLUSH_ICACHE);
        if (ret) {
            pr_err("patch %s err: %d\n", sym, ret);
            *patch_addr = NULL;
        }
    }
}

void __init __nocfi ksu_syscall_hook_init(void)
{
    int ni_slot;

    memset(syscall_hooks, 0, sizeof(syscall_hooks));

    ksu_syscall_table = (sys_call_ptr_t *)ksu_resolve_symbol_for_functable_hook("sys_call_table");
    pr_info("sys_call_table=0x%lx\n", (unsigned long)ksu_syscall_table);

    if (!ksu_syscall_table)
        return;

#ifdef CONFIG_KSU_X86_PATCH_SYSCALL_DISPATCHER
    patch_abs_jump("x64_sys_call", &x64_sys_call_patch_addr, ksu_x86_sys_call, x64_sys_call_patch_orig_insn);
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 7, 0) && !defined(CONFIG_X86_X32_ABI)
    // Before 5.16 always patch do_syscall_64 as well: such a kernel may have
    // x64_sys_call backported without fb13b11d.
    if (LINUX_VERSION_CODE < KERNEL_VERSION(5, 16, 0) || !x64_sys_call_patch_addr) {
        ksu_static_call_update(ksu_syscall_enter_from_user_mode,
                               find_kernel_symbol_exact("syscall_enter_from_user_mode"));
        ksu_x86_finish_syscall =
            (typeof(ksu_x86_finish_syscall))ksu_resolve_symbol_for_functable_hook("syscall_exit_to_user_mode");
        pr_info("syscall_enter_from_user_mode: 0x%lx, syscall_exit_to_user_mode: 0x%lx\n",
                (unsigned long)ksu_static_call_query(ksu_syscall_enter_from_user_mode),
                (unsigned long)ksu_x86_finish_syscall);
        if (ksu_static_call_ready(ksu_syscall_enter_from_user_mode) && ksu_x86_finish_syscall) {
            patch_abs_jump("do_syscall_64", &do_syscall_64_patch_addr, ksu_x86_do_syscall_64, do_syscall_64_orig_insn);
#if defined(CONFIG_MODULES) && defined(MODULE) && defined(CONFIG_MODULE_UNLOAD)
            if (do_syscall_64_patch_addr && ksu_unloadable) {
                pr_warn("x86_64 legacy do_syscall_64 patch does not support direct rmmod; pinning module\n");
                __module_get(THIS_MODULE);
            }
#endif
        }
    }
#endif
#endif

    // Find one ni_syscall slot for the dispatcher
    if (ksu_find_ni_syscall_slots(&ni_slot, 1) < 1) {
        pr_err("failed to find ni_syscall slot for dispatcher\n");
        return;
    }

    ksu_dispatcher_nr = ni_slot;
    ksu_syscall_table_hook(ksu_dispatcher_nr, (sys_call_ptr_t)ksu_syscall_dispatcher, NULL);
    pr_info("dispatcher installed at slot %d\n", ksu_dispatcher_nr);
}

#ifdef CONFIG_KSU_X86_PATCH_SYSCALL_DISPATCHER
static int restore_dispatcher_text(void **addr, char *original, size_t len)
{
    int ret;

    if (!*addr)
        return 0;
    ret = ksu_patch_text(*addr, original, len, KSU_PATCH_TEXT_FLUSH_ICACHE);
    if (ret)
        return ret;
    if (memcmp(*addr, original, len))
        return -EIO;

    *addr = NULL;
    return 0;
}
#endif

int ksu_syscall_hook_quiesce(void)
{
    int ret = 0;
    int i;

#ifdef CONFIG_KSU_X86_PATCH_SYSCALL_DISPATCHER
    ret = restore_dispatcher_text(&x64_sys_call_patch_addr, x64_sys_call_patch_orig_insn,
                                  sizeof(x64_sys_call_patch_orig_insn));
    if (ret)
        return ret;

#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 7, 0) && !defined(CONFIG_X86_X32_ABI)
    if (do_syscall_64_patch_addr) {
        ret = restore_dispatcher_text(&do_syscall_64_patch_addr, do_syscall_64_orig_insn,
                                      sizeof(do_syscall_64_orig_insn));
        if (ret)
            return ret;
        ksu_unload_wait_for_tasks();
    }
#endif
#endif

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
// (no device with x64 kernel and x32 userspace)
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

#endif /* __x86_64__ */
