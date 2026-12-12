#include <linux/cache.h>
#ifdef CONFIG_MODULES
#include <linux/module.h>
#endif

#include "compat/kernel_compat.h"
#include "core/unload.h"
#include "klog.h"

#if KSU_CAN_UNLOAD
#include <linux/srcu.h>

#include "infra/static_call.h"
#include "infra/symbol_resolver.h"
#endif

bool ksu_unloadable __read_mostly;

#if defined(CONFIG_MODULES) && defined(MODULE)

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
static bool unloadable = true;
#else
static bool unloadable = false;
#endif

module_param(unloadable, bool, 0);
MODULE_PARM_DESC(unloadable, "Allow runtime unload of a supported KernelSU module");
#endif

#if KSU_CAN_UNLOAD
DEFINE_STATIC_SRCU(ksu_unload_srcu);
KSU_DEFINE_STATIC_CALL(ksu_synchronize_rcu_tasks, void, void);
#endif

void __init ksu_unload_init(void)
{
#if KSU_CAN_UNLOAD
    if (!unloadable)
        return;

#if defined(CONFIG_KSU_TRACEPOINT_HOOK) && !KSU_HAS_MUSTTAIL
    pr_warn("unload disabled: compiler cannot guarantee the read hook tail call\n");
    return;
#endif

    ksu_static_call_update(ksu_synchronize_rcu_tasks, ksu_resolve_symbol_for_functable_hook("synchronize_rcu_tasks"));
    if (!ksu_static_call_ready(ksu_synchronize_rcu_tasks))
        return;
#ifndef CONFIG_KSU_DISABLE_MANAGER
    if (!ksu_resolve_symbol_for_functable_hook("fsnotify_wait_marks_destroyed"))
        return;
#endif
    ksu_unloadable = true;
#endif
}

void __nocfi ksu_unload_wait_for_tasks(void)
{
#if KSU_CAN_UNLOAD
    if (ksu_unloadable)
        ksu_static_call_cond(ksu_synchronize_rcu_tasks);
#endif
}

#if KSU_CAN_UNLOAD
int ksu_unload_callback_enter(void)
{
    return ksu_unloadable ? srcu_read_lock(&ksu_unload_srcu) : -1;
}

void ksu_unload_callback_exit(int idx)
{
    if (idx >= 0)
        srcu_read_unlock(&ksu_unload_srcu, idx);
}

void ksu_unload_drain_callbacks(void)
{
    if (!ksu_unloadable)
        return;

    // Let CPUs that fetched a replaced callback reach its SRCU section.
    ksu_unload_wait_for_tasks();
    synchronize_srcu(&ksu_unload_srcu);
    // A callback still has a few instructions to execute after unlocking SRCU.
    ksu_unload_wait_for_tasks();
}
#endif
