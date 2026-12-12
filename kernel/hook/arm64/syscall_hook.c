#ifdef __aarch64__

#include "../syscall_hook.h"

#include <linux/kallsyms.h>
#include <linux/mm.h>
#include <linux/mutex.h>
#include <linux/version.h>
#include <linux/compat.h>
#include <linux/uaccess.h>
#include <linux/vmalloc.h>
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
    syscall_fn_t *writable;
};

static DEFINE_MUTEX(hooked_entries_lock);
static struct syscall_hook_entry hooked_entries[16];
static int hooked_count = 0;
#ifdef CONFIG_COMPAT
static struct syscall_hook_entry hooked_compat_entries[16];
static int compat_hooked_count = 0;
#endif

static void unmap_syscall_slot(syscall_fn_t *slot)
{
    vunmap((void *)((unsigned long)slot & PAGE_MASK));
}

#if KSU_CAN_UNLOAD
static syscall_fn_t *map_syscall_slot(syscall_fn_t *slot, syscall_fn_t orig)
{
    phys_addr_t phys;
    unsigned long pfn;
    struct page *page;
    void *base;
    syscall_fn_t *writable;
    int ret;

    phys = phys_from_virt((unsigned long)slot, &ret);
    if (ret)
        return NULL;
    pfn = PHYS_PFN(phys);
    if (!pfn_valid(pfn))
        return NULL;

    page = pfn_to_page(pfn);
    base = vmap(&page, 1, VM_MAP, PAGE_KERNEL);
    if (!base)
        return NULL;

    writable = base + offset_in_page(phys);
    if (copy_to_kernel_nofault(writable, &orig, sizeof(orig))) {
        vunmap(base);
        return NULL;
    }

    return writable;
}
#endif

static int patch_syscall_slot(syscall_fn_t *slot, syscall_fn_t fn)
{
    if (ksu_patch_text(slot, &fn, sizeof(fn), KSU_PATCH_TEXT_FLUSH_DCACHE) || READ_ONCE(*slot) != fn)
        return -EIO;

    return 0;
}

// Caller holds hooked_entries_lock.
static void hook_syscall_slot(syscall_fn_t *table, struct syscall_hook_entry *entries, int *count, int capacity,
                              int nr, syscall_fn_t fn, syscall_fn_t *old)
{
    struct syscall_hook_entry *entry;
    syscall_fn_t *slot = &table[nr];
    bool new_entry;
    int i;

    for (i = 0; i < *count; i++) {
        if (entries[i].nr == nr)
            break;
    }
    if (i == capacity) {
        pr_warn("cannot track syscall %d for restoration\n", nr);
        return;
    }

    entry = &entries[i];
    new_entry = i == *count;
    if (new_entry) {
        entry->nr = nr;
        entry->orig = READ_ONCE(*slot);
        entry->writable = NULL;
#if KSU_CAN_UNLOAD
        if (ksu_unloadable) {
            // Module exit cannot veto rmmod. Acquire the restore mapping before
            // any syscall entry can point at module code.
            entry->writable = map_syscall_slot(slot, entry->orig);
            if (!entry->writable) {
                pr_err("cannot prepare syscall %d for unload-safe restoration\n", nr);
                return;
            }
        }
#endif
        ++*count;
    }

    if (old)
        WRITE_ONCE(*old, entry->orig);
    if (READ_ONCE(*slot) != fn && patch_syscall_slot(slot, fn)) {
        pr_err("patch syscall %d failed\n", nr);
        if (new_entry && READ_ONCE(*slot) == entry->orig) {
            if (entry->writable)
                unmap_syscall_slot(entry->writable);
            --*count;
        }
    }
}

// Caller holds hooked_entries_lock. Keep failed entries available for a later retry.
static int restore_syscall_slot(syscall_fn_t *table, struct syscall_hook_entry *entries, int *count, int i)
{
    struct syscall_hook_entry *entry = &entries[i];
    syscall_fn_t *slot = &table[entry->nr];

    if (entry->writable) {
        // The alias stays live until detachment. Restoring the aligned pointer
        // requires no allocation, address lookup or text patching.
        WRITE_ONCE(*entry->writable, entry->orig);
        smp_mb();
        unmap_syscall_slot(entry->writable);
    } else if (READ_ONCE(*slot) != entry->orig && patch_syscall_slot(slot, entry->orig)) {
        pr_err("restore syscall %d failed\n", entry->nr);
        return -EIO;
    }
    *entry = entries[--*count];
    return 0;
}

static void unhook_syscall_slot(syscall_fn_t *table, struct syscall_hook_entry *entries, int *count, int nr)
{
    int i;

    for (i = 0; i < *count; i++) {
        if (entries[i].nr == nr) {
            restore_syscall_slot(table, entries, count, i);
            break;
        }
    }
}

void ksu_syscall_table_hook(int nr, syscall_fn_t fn, syscall_fn_t *old)
{
    if (!ksu_syscall_table || nr < 0 || nr >= __NR_syscalls)
        return;

    mutex_lock(&hooked_entries_lock);
    hook_syscall_slot(ksu_syscall_table, hooked_entries, &hooked_count, ARRAY_SIZE(hooked_entries), nr, fn, old);
    mutex_unlock(&hooked_entries_lock);
}

void ksu_syscall_table_unhook(int nr)
{
    mutex_lock(&hooked_entries_lock);
    unhook_syscall_slot(ksu_syscall_table, hooked_entries, &hooked_count, nr);
    mutex_unlock(&hooked_entries_lock);
}

#ifdef CONFIG_COMPAT
void ksu_compat_syscall_table_hook(int nr, syscall_fn_t fn, syscall_fn_t *old)
{
    if (!ksu_compat_syscall_table || nr < 0 || nr >= __NR_compat_syscalls)
        return;

    mutex_lock(&hooked_entries_lock);
    hook_syscall_slot(ksu_compat_syscall_table, hooked_compat_entries, &compat_hooked_count,
                      ARRAY_SIZE(hooked_compat_entries), nr, fn, old);
    mutex_unlock(&hooked_entries_lock);
}

void ksu_compat_syscall_table_unhook(int nr)
{
    mutex_lock(&hooked_entries_lock);
    unhook_syscall_slot(ksu_compat_syscall_table, hooked_compat_entries, &compat_hooked_count, nr);
    mutex_unlock(&hooked_entries_lock);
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

    ksu_syscall_table_hook(ni_slot, ksu_syscall_dispatcher, NULL);
    if (READ_ONCE(ksu_syscall_table[ni_slot]) == ksu_syscall_dispatcher) {
        ksu_dispatcher_nr = ni_slot;
        pr_info("dispatcher installed at slot %d\n", ksu_dispatcher_nr);
    }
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

    ksu_compat_syscall_table_hook(ni_slot, ksu_syscall_dispatcher, NULL);
    if (READ_ONCE(ksu_compat_syscall_table[ni_slot]) == ksu_syscall_dispatcher) {
        ksu_compat_dispatcher_nr = ni_slot;
        pr_info("compat dispatcher installed at slot %d\n", ksu_compat_dispatcher_nr);
    }
#endif
}

int ksu_syscall_hook_quiesce(void)
{
    int ret = 0;
    int i;

    mutex_lock(&hooked_entries_lock);
    for (i = hooked_count - 1; i >= 0; i--) {
        if (restore_syscall_slot(ksu_syscall_table, hooked_entries, &hooked_count, i))
            ret = -EIO;
    }
#ifdef CONFIG_COMPAT
    for (i = compat_hooked_count - 1; i >= 0; i--) {
        if (restore_syscall_slot(ksu_compat_syscall_table, hooked_compat_entries, &compat_hooked_count, i))
            ret = -EIO;
    }
#endif
    mutex_unlock(&hooked_entries_lock);

    return ret;
}

void __exit ksu_syscall_hook_exit(void)
{
    memset(syscall_hooks, 0, sizeof(syscall_hooks));
    ksu_dispatcher_nr = -1;
#ifdef CONFIG_COMPAT
    ksu_compat_dispatcher_nr = -1;
#endif

    pr_info("all syscall hooks restored\n");
}

#endif /* __aarch64__ */
