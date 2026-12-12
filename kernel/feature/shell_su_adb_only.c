#include <linux/cred.h>
#include <linux/pid.h>
#include <linux/rcupdate.h>
#include <linux/sched.h>
#include <linux/static_key.h>
#include <linux/types.h>

#include "feature/shell_su_adb_only.h"
#include "policy/feature.h"
#include "selinux/selinux.h"

#include "klog.h" // IWYU pragma: keep

#ifdef KSU_COMPAT_USE_STATIC_KEY
static DEFINE_STATIC_KEY_FALSE(ksu_shell_su_adb_only);
#else
bool ksu_shell_su_adb_only __read_mostly = false;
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
#ifdef KSU_COMPAT_USE_STATIC_KEY
    if (!static_branch_unlikely(&ksu_shell_su_adb_only)) {
        return true;
    }
#else
    if (!ksu_shell_su_adb_only) {
        return true;
    }
#endif

    return has_trusted_ancestor();
}

static int shell_su_adb_only_feature_get(u64 *value)
{
#ifdef KSU_COMPAT_USE_STATIC_KEY
    *value = static_key_enabled(&ksu_shell_su_adb_only) ? 1 : 0;
#else
    *value = ksu_shell_su_adb_only ? 1 : 0;
#endif
    return 0;
}

static int shell_su_adb_only_feature_set(u64 value)
{
    bool enable = value != 0;
#ifdef KSU_COMPAT_USE_STATIC_KEY
    if (enable) {
        static_branch_enable(&ksu_shell_su_adb_only);
    } else {
        static_branch_disable(&ksu_shell_su_adb_only);
    }
#else
    ksu_shell_su_adb_only = value;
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
