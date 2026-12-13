#include <linux/cred.h>
#include <linux/pid.h>
#include <linux/rcupdate.h>
#include <linux/sched.h>
#include <linux/static_key.h>
#include <linux/types.h>

#include "feature/shell_su_adb_only.h"
#include "infra/ksu_state.h"
#include "policy/feature.h"
#include "selinux/selinux.h"

#include "klog.h" // IWYU pragma: keep

#if !defined(KSU_MAYBE_RUN_IN_NON_ANDROID) && defined(KSU_COMPAT_USE_STATIC_KEY)
static DEFINE_STATIC_KEY_FALSE(ksu_shell_su_adb_only);

static inline bool ksu_shell_su_adb_only_is_enabled(void)
{
    return static_branch_unlikely(&ksu_shell_su_adb_only);
}
#else
static inline bool ksu_shell_su_adb_only_is_enabled(void)
{
    struct kernelsu_state *state = ksu_current_state();

    return state && unlikely(READ_ONCE(state->shell_su_adb_only_enabled));
}
#endif

// Deny instead of walking an unbounded chain of ancestors
#define MAX_ANCESTOR_DEPTH 128

static bool has_trusted_ancestor(void)
{
    struct task_struct *t;
    int depth = 0;
    bool found = false;

    rcu_read_lock();
    // Stop at init: orphans reparented to it are not attached to a session any more
    for (t = current; task_pid_vnr(t) > 1 && depth < MAX_ANCESTOR_DEPTH; t = rcu_dereference(t->real_parent), depth++) {
        const struct cred *cred = __task_cred(t);
        if (ksu_is_trusted_shell_cred(cred)) {
            found = true;
            break;
        }
    }
    rcu_read_unlock();

    return found;
}

bool ksu_shell_su_allowed_for_current(void)
{
    if (!ksu_shell_su_adb_only_is_enabled()) {
        return true;
    }

    return has_trusted_ancestor();
}

static int shell_su_adb_only_feature_get(u64 *value)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return -EPERM;

    *value = READ_ONCE(state->shell_su_adb_only_enabled) ? 1 : 0;
    return 0;
}

static int shell_su_adb_only_feature_set(u64 value)
{
    struct kernelsu_state *state = ksu_current_state();
    bool enable = value != 0;

    if (!state)
        return -EPERM;

    WRITE_ONCE(state->shell_su_adb_only_enabled, enable);
#if !defined(KSU_MAYBE_RUN_IN_NON_ANDROID) && defined(KSU_COMPAT_USE_STATIC_KEY)
    if (enable) {
        static_branch_enable(&ksu_shell_su_adb_only);
    } else {
        static_branch_disable(&ksu_shell_su_adb_only);
    }
#endif
    pr_info("shell_su_adb_only: set to %d\n", enable);
    return 0;
}

static const struct ksu_feature_handler shell_su_adb_only_handler = {
    .feature_id = KSU_FEATURE_SHELL_SU_ADB_ONLY,
    .name = "shell_su_adb_only",
    .get_handler = shell_su_adb_only_feature_get,
    .set_handler = shell_su_adb_only_feature_set,
    .is_supported = ksu_sid_available,
};

void __init ksu_shell_su_adb_only_init(void)
{
    if (ksu_register_feature_handler(&shell_su_adb_only_handler)) {
        pr_err("Failed to register shell_su_adb_only feature handler\n");
    }
}

void __exit ksu_shell_su_adb_only_exit(void)
{
    ksu_unregister_feature_handler(KSU_FEATURE_SHELL_SU_ADB_ONLY);
}
