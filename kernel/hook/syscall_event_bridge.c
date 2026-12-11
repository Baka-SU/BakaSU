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

#include "arch.h"
#include "klog.h" // IWYU pragma: keep
#include "infra/android_ns.h"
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
static void ksu_try_mark_android_ns_user(const char __user **filename_user, const char __user *const __user *argv_user,
                                         const char __user *const __user *envp_user)
{
    char path[32];
    unsigned long addr;
    const char __user *fn;
    long ret;
    struct user_arg_ptr argv, envp;

    if (unlikely(!filename_user))
        return;

    addr = untagged_addr((unsigned long)ksu_task_user_ptr((unsigned long)*filename_user));
    fn = (const char __user *)addr;
    ret = strncpy_from_user(path, fn, sizeof(path));
    if (ret < 0)
        return;

    path[sizeof(path) - 1] = '\0';
    if (argv_user && envp_user) {
        argv = ksu_take_user_argv(argv_user);
        envp = ksu_take_user_argv(envp_user);
        ksu_try_mark_android_ns(path, &argv, &envp);
    } else {
        ksu_try_mark_android_ns(path, NULL, NULL);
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
        ksu_try_mark_android_ns_user(filename_user, argv_user, envp_user);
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
