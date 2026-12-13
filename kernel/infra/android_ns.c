#include <linux/binfmts.h>
#include <linux/kref.h>
#include <linux/mutex.h>
#include <linux/pid.h>
#include <linux/pid_namespace.h>
#include <linux/rculist.h>
#include <linux/slab.h>
#include <linux/string.h>
#include <linux/version.h>
#include <linux/workqueue.h>

#include "compat/kernel_compat.h"
#include "infra/android_ns.h"
#include "infra/ksu_state.h"
#include "policy/app_profile.h"
#include "klog.h" // IWYU pragma: keep
#include "runtime/ksud.h"

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
struct ksu_android_pid_ns {
    struct list_head list;
    struct list_head retired;
    struct pid_namespace *ns;
    struct kref ref;
    struct kernelsu_state state;
};

static LIST_HEAD(android_pid_namespaces);
static DEFINE_MUTEX(android_pid_ns_lock);

static bool ksu_pid_ns_is_dead(struct pid_namespace *ns)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 15, 0)
    return READ_ONCE(ns->pid_allocated) == 0;
#else
    return READ_ONCE(ns->nr_hashed) == 0;
#endif
}

static void ksu_android_ns_release(struct kref *ref)
{
    struct ksu_android_pid_ns *entry = container_of(ref, struct ksu_android_pid_ns, ref);

    put_pid_ns(entry->ns);
    kfree(entry);
}

static bool ksu_is_android_init_exec(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
    // Android 10+ uses /system/bin/init
    static const char system_bin_init[] = "/system/bin/init";
    static const char old_system_init[] = "/init";

    if (strcmp(path, system_bin_init) == 0)
        return true;

    if (argv) {
        int argc = ksu_count_user_args(*argv, MAX_ARG_STRINGS);

        // PID 1 may start the second stage from a different executable path.
        if (argc > 1) {
            static const char second_stage[] = "second_stage";
            const char __user *p = get_user_arg_ptr(*argv, 1);
            char arg[16];

            if (IS_ERR_OR_NULL(p) || ksu_strncpy_from_user_nofault(arg, p, sizeof(arg)) <= 0)
                return false;

            arg[sizeof(arg) - 1] = '\0';
            return !strcmp(arg, second_stage) || (!strcmp(path, old_system_init) && !strcmp(arg, "--second-stage"));
        }

        if (argc == 1 && envp && !strcmp(path, old_system_init)) {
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

bool ksu_is_current_android_ns(void)
{
    return ksu_current_state() != NULL;
}

bool ksu_in_android_container(void)
{
    return task_active_pid_ns(current)->level != 0;
}

struct kernelsu_state *ksu_task_state_rcu(const struct task_struct *task)
{
    struct ksu_android_pid_ns *entry;
    struct pid_namespace *ns;

    if (!task)
        return NULL;

    ns = task_active_pid_ns((struct task_struct *)task);
    entry = ns ? ksu_find_android_ns(ns) : NULL;
    return entry ? &entry->state : NULL;
}

struct kernelsu_state *ksu_current_state(void)
{
    struct kernelsu_state *state;

    /* Current keeps pid_allocated nonzero. Unload drains hook callbacks first. */
    rcu_read_lock();
    state = ksu_task_state_rcu(current);
    rcu_read_unlock();
    return state;
}

void ksu_state_get(struct kernelsu_state *state)
{
    if (state) {
        struct ksu_android_pid_ns *entry = container_of(state, struct ksu_android_pid_ns, state);
        kref_get(&entry->ref);
    }
}

void ksu_state_put(struct kernelsu_state *state)
{
    if (state) {
        struct ksu_android_pid_ns *entry = container_of(state, struct ksu_android_pid_ns, state);
        kref_put(&entry->ref, ksu_android_ns_release);
    }
}

void ksu_state_for_each(void (*fn)(struct kernelsu_state *state))
{
    struct ksu_android_pid_ns *entry;

    mutex_lock(&android_pid_ns_lock);
    list_for_each_entry (entry, &android_pid_namespaces, list) {
        fn(&entry->state);
    }
    mutex_unlock(&android_pid_ns_lock);
}

bool ksu_android_ns_claim_preinit(void)
{
    struct kernelsu_state *state = ksu_current_state();

    return state && !xchg(&state->preinit_done, true);
}

bool ksu_android_ns_needs_init_rc(void)
{
    struct ksu_android_pid_ns *entry;
    bool pending = false;

    rcu_read_lock();
    list_for_each_entry_rcu (entry, &android_pid_namespaces, list) {
        if (!READ_ONCE(entry->state.init_rc.injected) && !ksu_pid_ns_is_dead(entry->ns)) {
            pending = true;
            break;
        }
    }
    rcu_read_unlock();
    return pending;
}

/* An fd passed out of a container can outlive its last task. It keeps the
 * state allocation (including the poll wait queue) alive, but must not keep
 * watches, pipes or queued work running once the namespace has been retired.
 */
static void ksu_retire_android_ns(struct ksu_android_pid_ns *entry)
{
    ksu_state_destroy(&entry->state);
    ksu_state_put(&entry->state);
}

#define KSU_NS_GC_INTERVAL (5 * HZ)
static void ksu_android_ns_gc(struct work_struct *work);
static DECLARE_DELAYED_WORK(android_ns_gc_work, ksu_android_ns_gc);

static void ksu_android_ns_gc(struct work_struct *work)
{
    struct ksu_android_pid_ns *entry, *next;
    bool containers = false;
    LIST_HEAD(dead);

    mutex_lock(&android_pid_ns_lock);
    list_for_each_entry_safe (entry, next, &android_pid_namespaces, list) {
        if (ksu_pid_ns_is_dead(entry->ns)) {
            /* RCU readers still follow list.next until the grace period ends. */
            list_del_rcu(&entry->list);
            list_add_tail(&entry->retired, &dead);
        } else if (entry->ns->level) {
            containers = true;
        }
    }
    mutex_unlock(&android_pid_ns_lock);

    if (!list_empty(&dead)) {
        synchronize_rcu();
        list_for_each_entry_safe (entry, next, &dead, retired) {
            list_del(&entry->retired);
            ksu_retire_android_ns(entry);
        }
    }
    if (containers)
        schedule_delayed_work(&android_ns_gc_work, KSU_NS_GC_INTERVAL);
}

void ksu_android_ns_stop_gc(void)
{
    cancel_delayed_work_sync(&android_ns_gc_work);
}

void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
    struct pid_namespace *ns;
    struct ksu_android_pid_ns *entry, *pos;

    if (unlikely(!path) || ksu_is_current_android_ns())
        return;

    if (!ksu_is_android_init_exec(path, argv, envp))
        return;

    ns = task_active_pid_ns(current);
    if (!ns || !is_child_reaper(task_pid(current)))
        return;

    entry = kzalloc(sizeof(*entry), GFP_KERNEL);
    if (!entry)
        return;

    ksu_state_init(&entry->state);
    kref_init(&entry->ref);

    mutex_lock(&android_pid_ns_lock);
    list_for_each_entry (pos, &android_pid_namespaces, list) {
        if (pos->ns == ns) {
            mutex_unlock(&android_pid_ns_lock);
            ksu_state_destroy(&entry->state);
            kfree(entry);
            return;
        }
    }

    entry->ns = get_pid_ns(ns);
    list_add_tail_rcu(&entry->list, &android_pid_namespaces);
    mutex_unlock(&android_pid_ns_lock);

    if (ns->level)
        schedule_delayed_work(&android_ns_gc_work, KSU_NS_GC_INTERVAL);

#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 19, 0)
    pr_info("Android %s started, pid_ns inum=%u\n", ns->level ? "container" : "host", ns->ns.inum);
#else
    pr_info("Android %s started, pid_ns inum=%u\n", ns->level ? "container" : "host", ns->proc_inum);
#endif
    ksu_start_init_rc_hook();
    // We no need care about seccomp if this is host
    if (ns->level)
        disable_seccomp();
}

void ksu_android_ns_exit(void)
{
    struct ksu_android_pid_ns *entry, *next;
    LIST_HEAD(retired);

    // Hook callbacks have stopped, so no new registration can race teardown.
    list_splice_init_rcu(&android_pid_namespaces, &retired, synchronize_rcu);
    list_for_each_entry_safe (entry, next, &retired, list) {
        list_del(&entry->list);
        ksu_retire_android_ns(entry);
    }
}
#endif
