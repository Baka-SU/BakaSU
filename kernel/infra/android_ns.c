#include <linux/binfmts.h>
#include <linux/list.h>
#include <linux/pid.h>
#include <linux/pid_namespace.h>
#include <linux/rcupdate.h>
#include <linux/slab.h>
#include <linux/spinlock.h>
#include <linux/string.h>
#include <linux/version.h>

#include "compat/kernel_compat.h"
#include "infra/android_ns.h"
#include "policy/app_profile.h"
#include "klog.h" // IWYU pragma: keep
#include "runtime/ksud.h"

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
// users may open more than 1 android container in same time
struct ksu_android_pid_ns {
    struct list_head list;
    struct rcu_head rcu;
    struct pid_namespace *ns;
};

static LIST_HEAD(android_pid_ns_list);
static DEFINE_SPINLOCK(android_pid_ns_lock);

static void ksu_android_pid_ns_free_rcu(struct rcu_head *rcu)
{
    struct ksu_android_pid_ns *entry = container_of(rcu, struct ksu_android_pid_ns, rcu);

    put_pid_ns(entry->ns);
    kfree(entry);
}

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

bool ksu_is_android_ns(struct pid_namespace *ns)
{
    struct ksu_android_pid_ns *entry;
    bool found = false;

    if (!ns)
        return false;

    rcu_read_lock();
    list_for_each_entry_rcu (entry, &android_pid_ns_list, list) {
        if (entry->ns == ns) {
            found = true;
            break;
        }
    }
    rcu_read_unlock();

    return found;
}

bool ksu_is_task_android_ns(struct task_struct *task)
{
    struct pid_namespace *ns;
    bool found = false;

    if (!task)
        return false;

    rcu_read_lock();
    ns = task_active_pid_ns(task);
    if (ns) {
        struct ksu_android_pid_ns *entry;

        list_for_each_entry_rcu (entry, &android_pid_ns_list, list) {
            if (entry->ns == ns) {
                found = true;
                break;
            }
        }
    }
    rcu_read_unlock();

    return found;
}

bool ksu_is_current_android_ns(void)
{
    return ksu_is_android_ns(task_active_pid_ns(current));
}

void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
    struct pid_namespace *ns;
    struct ksu_android_pid_ns *entry, *pos, *tmp;
    bool already_marked = false;

    if (unlikely(!path))
        return;

    if (!ksu_is_android_init_exec(path, argv, envp))
        return;

    ns = task_active_pid_ns(current);
    if (!ns || ksu_is_android_ns(ns))
        return;

    entry = kmalloc(sizeof(*entry), GFP_KERNEL);
    if (!entry)
        return;

    spin_lock(&android_pid_ns_lock);
    list_for_each_entry_safe (pos, tmp, &android_pid_ns_list, list) {
        if (pos->ns == ns) {
            already_marked = true;
        } else if (ksu_pid_ns_is_dead(pos->ns)) {
            list_del_rcu(&pos->list);
            call_rcu(&pos->rcu, ksu_android_pid_ns_free_rcu);
        }
    }

    if (!already_marked) {
        entry->ns = get_pid_ns(ns);
        list_add_rcu(&entry->list, &android_pid_ns_list);
        entry = NULL;
    }
    spin_unlock(&android_pid_ns_lock);

    if (entry) {
        kfree(entry);
        return;
    }

#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 19, 0)
    pr_info("android started! pid_ns inum=%u\n", ns->ns.inum);
#else
    pr_info("android started! pid_ns inum=%u\n", ns->proc_inum);
#endif
    ksu_start_ksud_execve_hook();
    ksu_start_init_rc_hook();
    disable_seccomp();
}

void ksu_android_ns_exit(void)
{
    LIST_HEAD(to_free);
    struct ksu_android_pid_ns *pos, *tmp;

    spin_lock(&android_pid_ns_lock);
    list_splice_init(&android_pid_ns_list, &to_free);
    spin_unlock(&android_pid_ns_lock);

    synchronize_rcu();
    rcu_barrier();

    list_for_each_entry_safe (pos, tmp, &to_free, list) {
        list_del(&pos->list);
        put_pid_ns(pos->ns);
        kfree(pos);
    }
}
#endif
