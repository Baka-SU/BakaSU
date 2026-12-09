#ifndef KSU_UNLOAD_H
#define KSU_UNLOAD_H

#include <linux/types.h>
#include <linux/version.h>

#if defined(CONFIG_MODULES) && defined(MODULE) && defined(CONFIG_MODULE_UNLOAD) &&                                     \
    defined(CONFIG_KSU_TRACEPOINT_HOOK) && defined(CONFIG_TASKS_RCU) && defined(CONFIG_TRACEPOINTS) &&                 \
    defined(CONFIG_HAVE_SYSCALL_TRACEPOINTS) && LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) &&                      \
    (defined(CONFIG_ARM64) || defined(CONFIG_X86_64) || (defined(CONFIG_RISCV) && defined(CONFIG_64BIT))) &&           \
    !defined(KSU_COMPAT_HAS_SUSFS_FEATURE_SELINUX_HIDE)
#define KSU_CAN_UNLOAD 1
#else
#define KSU_CAN_UNLOAD 0
#endif

extern bool ksu_unloadable;

void ksu_unload_init(void);
void ksu_unload_wait_for_tasks(void);

#if KSU_CAN_UNLOAD
int ksu_unload_callback_enter(void);
void ksu_unload_callback_exit(int idx);
void ksu_unload_drain_callbacks(void);
#else
static inline int ksu_unload_callback_enter(void)
{
    return -1;
}

static inline void ksu_unload_callback_exit(int idx)
{
}

static inline void ksu_unload_drain_callbacks(void)
{
}
#endif

#endif
