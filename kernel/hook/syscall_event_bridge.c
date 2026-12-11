#include "linux/compiler.h"
#include "linux/cred.h"
#include "linux/jump_label.h"
#include "linux/printk.h"
#include "selinux/selinux.h"
#include <asm/syscall.h>
#ifdef CONFIG_COMPAT
#include <linux/compat.h>
#endif
#include <linux/fcntl.h>
#include <linux/ptrace.h>
#include <linux/static_key.h>
#if LINUX_VERSION_CODE < KERNEL_VERSION(4, 11, 0)
#include <linux/sched.h>
#endif
#include <linux/pid.h>
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
#include <linux/binfmts.h>
#include <linux/list.h>
#include <linux/pid_namespace.h>
#include <linux/rcupdate.h>
#include <linux/slab.h>
#include <linux/spinlock.h>
#endif

#include "arch.h"
#include "klog.h" // IWYU pragma: keep
#include "hook/tp_marker.h"
#include "runtime/ksud.h"
#include "feature/sucompat.h"
#include "hook/setuid_hook.h"
#include "policy/app_profile.h"
#include "sulog/event.h"
#include "hook/syscall_hook.h"
#include "hook/syscall_event_bridge.h"
#include "feature/adb_root.h"
#include "preinit/preinit.h"

#include "compat/kernel_compat.h"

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

static bool ksu_is_android_init_exec(const char *path, const char __user *const __user *argv_user,
                                     const char __user *const __user *envp_user)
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
    if (argv_user && envp_user) {
        struct user_arg_ptr argv = ksu_take_user_argv(argv_user);
        int argc = ksu_count_user_args(argv, MAX_ARG_STRINGS);

        if (argc == 1) {
            struct user_arg_ptr envp = ksu_take_user_argv(envp_user);
            int envc = ksu_count_user_args(envp, MAX_ARG_STRINGS);
            int n;

            for (n = 0; n < envc; n++) {
                const char __user *p = get_user_arg_ptr(envp, n);
                char env[256];
                char *env_name;
                char *env_value;

                if (!p || IS_ERR(p))
                    continue;

                if (strncpy_from_user(env, p, sizeof(env)) < 0)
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

static bool ksu_is_android_ns(struct pid_namespace *ns)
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

bool ksu_is_current_android_ns(void)
{
    return ksu_is_android_ns(task_active_pid_ns(current));
}

static void ksu_try_mark_android_ns(const char __user **filename_user, const char __user *const __user *argv_user,
                                    const char __user *const __user *envp_user)
{
    char path[32];
    unsigned long addr;
    const char __user *fn;
    long ret;
    struct pid_namespace *ns;
    struct ksu_android_pid_ns *entry, *pos, *tmp;
    bool already_marked = false;

    if (unlikely(!filename_user))
        return;

    addr = untagged_addr((unsigned long)ksu_task_user_ptr((unsigned long)*filename_user));
    fn = (const char __user *)addr;
    ret = strncpy_from_user(path, fn, sizeof(path));
    if (ret < 0)
        return;

    path[sizeof(path) - 1] = '\0';

    if (!ksu_is_android_init_exec(path, argv_user, envp_user))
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

    pr_info("android started! pid_ns inum=%u\n", ns->ns.inum);
    ksu_start_ksud_execve_hook();
}

void ksu_syscall_event_bridge_exit(void)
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

static int ksu_handle_init_mark_tracker(const char __user **filename_user)
{
    char path[64];
    unsigned long addr;
    const char __user *fn;
    long ret;

    if (unlikely(!filename_user))
        return 0;

    addr = untagged_addr((unsigned long)ksu_task_user_ptr((unsigned long)*filename_user));
    fn = (const char __user *)addr;
    ret = strncpy_from_user(path, fn, sizeof(path));
    if (ret < 0)
        return 0;

    path[sizeof(path) - 1] = '\0';
    if (unlikely(strcmp(path, KSUD_PATH) == 0)) {
        escape_to_root_for_init();
    } else if (likely(strstr(path, "/app_process") == NULL && strstr(path, "/adbd") == NULL &&
                      strstr(path, "/stub_zygote") == NULL)) {
        ksu_clear_task_tracepoint_flag_if_needed(current);
    }

    return 0;
}

long __nocfi ksu_hook_newfstatat(int orig_nr, const struct pt_regs *regs)
{
    if (!static_branch_unlikely(&ksu_su_compat_enabled))
        return ksu_call_syscall(orig_nr, regs);

    return ksu_handle_stat_sucompat_internal(orig_nr, (struct pt_regs *)regs);
}

long __nocfi ksu_hook_faccessat(int orig_nr, const struct pt_regs *regs)
{
    if (!static_branch_unlikely(&ksu_su_compat_enabled))
        return ksu_call_syscall(orig_nr, regs);

    return ksu_handle_faccessat_sucompat_internal(orig_nr, (struct pt_regs *)regs);
}

// there are for tracepoint syscall redirect hook
// It are only support for GKI2 kernel
// I think we no need ifdef 4.3- kernel compatible in there?
extern struct static_key_true ksud_execve_key;

static long __nocfi ksu_hook_execve_common(int orig_nr, const struct pt_regs *regs, bool execveat)
{
    const char __user **filename_user = execveat ? (const char __user **)&PT_REGS_NATIVE_PARM2(regs) :
                                                   (const char __user **)PT_REGS_SYSCALL_PARM1_PTR(regs);
    const char __user *filename = execveat ? (const char __user *)PT_REGS_USER_PTR(regs, 2) :
                                             (const char __user *)PT_REGS_SYSCALL_PARM1_USER_PTR(regs);
    const char __user *const __user *argv_user = execveat ?
                                                     (const char __user *const __user *)PT_REGS_USER_PTR(regs, 3) :
                                                     (const char __user *const __user *)PT_REGS_USER_PTR(regs, 2);
    struct ksu_sulog_pending_event *pending_root_execve = NULL;
    long ret;

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
    if (unlikely(task_pid_vnr(current) == 1) && (!execveat || !(PT_REGS_NATIVE_PARM5(regs) & AT_EMPTY_PATH))) {
        const char __user *const __user *envp_user =
            execveat ? (const char __user *const __user *)ksu_task_user_ptr(PT_REGS_SYSCALL_PARM4(regs)) :
                       (const char __user *const __user *)PT_REGS_USER_PTR(regs, 3);
        ksu_try_mark_android_ns(filename_user, argv_user, envp_user);
    }

    // don't do more work in non android
    if (!ksu_is_current_android_ns()) {
        return ksu_call_syscall(orig_nr, regs);
    }
#endif

    if (static_branch_unlikely(&ksud_execve_key)) {
        if (execveat) {
            ksu_execveat_hook_ksud(regs);
        } else {
            ksu_execve_hook_ksud(regs);
        }
    }

    if (unlikely(task_pid_vnr(current) == 1) && (!execveat || !(PT_REGS_NATIVE_PARM5(regs) & AT_EMPTY_PATH)) &&
        ksu_preinit_handle_execve_tracepoint(filename_user, argv_user, orig_nr, (struct pt_regs *)regs, &ret))
        return ret;

    if (ksu_get_uid_t(current_euid()) == 0)
        pending_root_execve = ksu_sulog_capture_root_execve_tracepoint(filename, argv_user, GFP_KERNEL);

    if (task_pid_vnr(current) != 1 && ksu_get_uid_t(current_uid()) == 0 && is_init(current_cred())) {
        ksu_handle_init_mark_tracker(filename_user);
        ret = execveat ? ksu_adb_root_handle_execveat_tracepoint((struct pt_regs *)regs) :
                         ksu_adb_root_handle_execve_tracepoint((struct pt_regs *)regs);
        if (ret) {
            pr_err("adb root failed: %ld\n", ret);
        }
    } else if (static_branch_likely(&ksu_su_compat_enabled)) {
        ret = execveat ? ksu_handle_execveat_sucompat_internal(filename_user, orig_nr, (struct pt_regs *)regs) :
                         ksu_handle_execve_sucompat_internal(filename_user, orig_nr, (struct pt_regs *)regs);
        ksu_sulog_emit_pending(pending_root_execve, ret, GFP_KERNEL);
        return ret;
    }

    ret = ksu_call_syscall(orig_nr, regs);
    ksu_sulog_emit_pending(pending_root_execve, ret, GFP_KERNEL);
    return ret;
}

long __nocfi ksu_hook_execve(int orig_nr, const struct pt_regs *regs)
{
    return ksu_hook_execve_common(orig_nr, regs, false);
}

long __nocfi ksu_hook_execveat(int orig_nr, const struct pt_regs *regs)
{
    return ksu_hook_execve_common(orig_nr, regs, true);
}

long __nocfi ksu_hook_setresuid(int orig_nr, const struct pt_regs *regs)
{
    uid_t old_uid = ksu_get_uid_t(current_uid());
    long ret = ksu_call_syscall(orig_nr, regs);

    if (ret < 0)
        return ret;

    pr_info("ksu_hook_setresuid: old_uid=%d, new_uid=%d\n", old_uid, ksu_get_uid_t(current_uid()));
    ksu_handle_setuid(ksu_get_uid_t(current_uid()), old_uid);
    return ret;
}
