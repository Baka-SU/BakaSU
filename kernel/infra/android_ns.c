#include <linux/binfmts.h>
#include <linux/capability.h>
#include <linux/moduleparam.h>
#include <linux/mutex.h>
#include <linux/pid.h>
#include <linux/pid_namespace.h>
#include <linux/rculist.h>
#include <linux/slab.h>
#include <linux/string.h>
#include <linux/version.h>
#include <linux/vmalloc.h>

#include "compat/kernel_compat.h"
#include "infra/android_ns.h"
#include "policy/app_profile.h"
#include "klog.h" // IWYU pragma: keep
#include "runtime/ksud.h"

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
struct ksu_android_pid_ns {
    struct list_head list;
    struct pid_namespace *ns;
    struct ksu_init_rc_state init_rc;
    unsigned long services_started;
    bool preinit_done;
};

static LIST_HEAD(android_pid_namespaces);
static DEFINE_MUTEX(android_pid_ns_lock);

static bool trusted_android_containers;
module_param(trusted_android_containers, bool, 0);
MODULE_PARM_DESC(trusted_android_containers, "Allow multiple trusted Android containers to share KernelSU policy");

static bool ksu_pid_ns_is_dead(struct pid_namespace *ns)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 15, 0)
    return READ_ONCE(ns->pid_allocated) == 0;
#else
    return READ_ONCE(ns->nr_hashed) == 0;
#endif
}

static bool ksu_is_android_init_exec(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
    // Android 10+ uses /system/bin/init
    static const char system_bin_init[] = "/system/bin/init";
    static const char old_system_init[] = "/init";

    if (strcmp(path, system_bin_init) == 0)
        return true;

    if (strcmp(path, old_system_init) != 0)
        return false;

    // We only support Android 8+, so no need consider android6 - android7
    // check second_stage is enough, because preinit feature is only support Android 10+
    // That's because in old system, selinux policy apply in init first stage instead of standalone stage
    if (argv && envp) {
        int argc = ksu_count_user_args(*argv, MAX_ARG_STRINGS);

        if (argc == 1) {
            int envc = ksu_count_user_args(*envp, MAX_ARG_STRINGS);
            int n;

            for (n = 0; n < envc; n++) {
                const char __user *p = get_user_arg_ptr(*envp, n);
                char env[256];
                char *env_name;
                char *env_value;

                if (!p || IS_ERR(p))
                    continue;

                if (ksu_strncpy_from_user_nofault(env, p, sizeof(env)) < 0)
                    continue;

                env[sizeof(env) - 1] = '\0';
                env_name = env;
                env_value = strchr(env, '=');
                if (!env_value)
                    continue;

                *env_value = '\0';
                env_value++;

                if (!strcmp(env_name, "INIT_SECOND_STAGE") && (!strcmp(env_value, "1") || !strcmp(env_value, "true")))
                    return true;
            }
        }
    }

    return false;
}

static struct ksu_android_pid_ns *ksu_find_android_ns(struct pid_namespace *ns)
{
    struct ksu_android_pid_ns *entry;

    list_for_each_entry_rcu (entry, &android_pid_namespaces, list) {
        if (entry->ns == ns)
            return entry;
    }
    return NULL;
}

bool ksu_is_android_ns(struct pid_namespace *ns)
{
    bool found;

    if (!ns)
        return false;

    rcu_read_lock();
    found = ksu_find_android_ns(ns) != NULL;
    rcu_read_unlock();

    return found;
}

bool ksu_is_task_android_ns(struct task_struct *task)
{
    struct pid_namespace *ns;
    bool found;

    if (!task)
        return false;

    rcu_read_lock();
    ns = task_active_pid_ns(task);
    found = ksu_is_android_ns(ns);
    rcu_read_unlock();

    return found;
}

bool ksu_is_current_android_ns(void)
{
    return ksu_is_android_ns(task_active_pid_ns(current));
}

static struct ksu_android_pid_ns *ksu_current_android_ns(void)
{
    struct ksu_android_pid_ns *entry;

    // Current keeps its namespace alive. Module exit drains callbacks before freeing entries.
    rcu_read_lock();
    entry = ksu_find_android_ns(task_active_pid_ns(current));
    rcu_read_unlock();
    return entry;
}

struct ksu_init_rc_state *ksu_current_init_rc_state(void)
{
    struct ksu_android_pid_ns *entry = ksu_current_android_ns();

    return entry ? &entry->init_rc : NULL;
}

unsigned long *ksu_current_android_services_state(void)
{
    struct ksu_android_pid_ns *entry = ksu_current_android_ns();

    return entry ? &entry->services_started : NULL;
}

bool ksu_android_ns_claim_preinit(void)
{
    struct ksu_android_pid_ns *entry = ksu_current_android_ns();

    return entry && !xchg(&entry->preinit_done, true);
}

bool ksu_android_ns_needs_init_rc(void)
{
    struct ksu_android_pid_ns *entry;
    bool pending = false;

    rcu_read_lock();
    list_for_each_entry_rcu (entry, &android_pid_namespaces, list) {
        if (!READ_ONCE(entry->init_rc.injected) && !ksu_pid_ns_is_dead(entry->ns)) {
            pending = true;
            break;
        }
    }
    rcu_read_unlock();
    return pending;
}

static void ksu_free_android_ns(struct ksu_android_pid_ns *entry)
{
    vfree(entry->init_rc.module_rc_buf);
    put_pid_ns(entry->ns);
    kfree(entry);
}

void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
    struct pid_namespace *ns;
    struct ksu_android_pid_ns *entry, *pos, *next;

    if (unlikely(!path) || ksu_is_current_android_ns())
        return;

    if (!ksu_is_android_init_exec(path, argv, envp))
        return;

    ns = task_active_pid_ns(current);
    if (!ns || !is_child_reaper(task_pid(current)))
        return;

    // Global UID and manager policy are shared. Admit only host-privileged
    // container inits when the host opts in to that trust model.
    if (trusted_android_containers && (!ns->level || !capable(CAP_SYS_ADMIN)))
        return;

    entry = kzalloc(sizeof(*entry), GFP_KERNEL);
    if (!entry)
        return;

    mutex_lock(&android_pid_ns_lock);
    list_for_each_entry_safe (pos, next, &android_pid_namespaces, list) {
        // In single-container mode retain the original registration so no
        // later namespace can inherit its policy.
        if (!trusted_android_containers || pos->ns == ns)
            goto out_unlock;
        if (ksu_pid_ns_is_dead(pos->ns)) {
            list_del_rcu(&pos->list);
            synchronize_rcu();
            ksu_free_android_ns(pos);
        }
    }

    entry->ns = get_pid_ns(ns);
    list_add_tail_rcu(&entry->list, &android_pid_namespaces);
    mutex_unlock(&android_pid_ns_lock);

#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 19, 0)
    pr_info("android started! pid_ns inum=%u\n", ns->ns.inum);
#else
    pr_info("android started! pid_ns inum=%u\n", ns->proc_inum);
#endif
    ksu_start_init_rc_hook();
    disable_seccomp();
    return;

out_unlock:
    mutex_unlock(&android_pid_ns_lock);
    kfree(entry);
}

void ksu_android_ns_exit(void)
{
    struct ksu_android_pid_ns *entry, *next;
    LIST_HEAD(retired);

    // Hook callbacks have stopped, so no new registration can race teardown.
    list_splice_init_rcu(&android_pid_namespaces, &retired, synchronize_rcu);
    list_for_each_entry_safe (entry, next, &retired, list) {
        list_del(&entry->list);
        ksu_free_android_ns(entry);
    }
}
#endif
