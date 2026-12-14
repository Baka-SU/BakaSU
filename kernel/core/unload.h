#ifndef KSU_UNLOAD_H
#define KSU_UNLOAD_H

#include "compat/kernel_compat.h"
#include <linux/types.h>
#include <linux/version.h>

#if defined(MODULE) && LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
#define KSU_CAN_UNLOAD 1
#else
#define KSU_CAN_UNLOAD 0
#endif

#if __has_attribute(musttail)
#define KSU_HAS_MUSTTAIL 1
#define KSU_MUSTTAIL __attribute__((musttail))
#endif

#ifndef KSU_HAS_MUSTTAIL
#define KSU_HAS_MUSTTAIL 0
#define KSU_MUSTTAIL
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
