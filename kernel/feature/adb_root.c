#include <asm/ptrace.h>
#include <linux/namei.h>
#include <linux/path.h>
#include <linux/printk.h>
#include <linux/types.h>
#include <linux/string.h>
#include <linux/uaccess.h>
#include <linux/ptrace.h>
#include <linux/static_key.h>
#include <linux/slab.h>
#include <linux/version.h>

// https://github.com/torvalds/linux/commit/68db0cf10678630d286f4bbbbdfa102951a35faa
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0)
#include <linux/sched/task_stack.h>
#endif

#include "adb_root.h"
#include "arch.h"
#include "infra/ksu_state.h"
#include "policy/feature.h"
#include "selinux/selinux.h"
#ifndef CONFIG_KSU_TRACEPOINT_HOOK
#include "runtime/ksud.h" // for user_arg_ptr
#endif
#include "compat/kernel_compat.h"

#include "klog.h" // IWYU pragma: keep

#if !defined(KSU_MAYBE_RUN_IN_NON_ANDROID) && defined(KSU_COMPAT_USE_STATIC_KEY)
DEFINE_STATIC_KEY_FALSE(ksu_adb_root);

static inline bool ksu_adb_root_is_enabled(void)
{
    return static_branch_unlikely(&ksu_adb_root);
}
#else
static inline bool ksu_adb_root_is_enabled(void)
{
    struct kernelsu_state *state = ksu_current_state();

    return state && unlikely(READ_ONCE(state->adb_root_enabled));
}
#endif

static const char kAdbd[] = "/adbd";
static const size_t kAdbdLen = sizeof(kAdbd) - 1;

static inline long is_exec_adbd(const char *filename)
{
    size_t len = strlen(filename);

    if (len < kAdbdLen || memcmp(filename + len - kAdbdLen, kAdbd, kAdbdLen) != 0) {
        return 0;
    }

    return 1;
}

#ifdef CONFIG_KSU_TRACEPOINT_HOOK
static long is_exec_adbd_tracepoint(const char __user *filename_user)
{
    // should be bigger than `/apex/com.android.adbd/bin/adbd`
    char buf[40];
    char __user *fn;
    long ret;
    fn = (char __user *)untagged_addr((unsigned long)filename_user);
    memset(buf, 0, sizeof(buf));

    ret = strncpy_from_user(buf, fn, sizeof(buf));
    if (ret < 0) {
        pr_warn("Access filename when adb_root_handle_execve failed: %ld\n", ret);
        return ret;
    }
    // strncpy_from_user may copy `sizeof(buf)` bytes
    if (ret < kAdbdLen || ret >= sizeof(buf))
        return 0;

    return is_exec_adbd(buf);
}
#endif

static long is_libadbroot_ok()
{
    static const char kLibAdbRoot[] = "/data/adb/ksu/lib/libadbroot.so";
    struct path path;
    long ret = kern_path(kLibAdbRoot, 0, &path);
    if (ret < 0) {
        if (ret == -ENOENT) {
            pr_err("libadbroot.so not exists, skip adb root. Please run `ksud install`\n");
            ret = 0;
        } else {
            pr_err("access libadbroot.so failed: %ld, skip adb root\n", ret);
        }
        return ret;
    } else {
        ret = 1;
    }
    path_put(&path);
    return ret;
}

// NOTE: envp is (void ***), void * const char __user * const char __user *
static long setup_ld_preload(void ***envp_arg)
{
    static const char kLdPreload[] = "LD_PRELOAD=/data/adb/ksu/lib/libadbroot.so";
    static const char kLdLibraryPath[] = "LD_LIBRARY_PATH=/data/adb/ksu/lib";
    static const size_t kReadEnvBatch = 16;
    static const size_t kPtrSize = sizeof(unsigned long);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 8, 0) || defined(current_user_stack_pointer)
    unsigned long stackp = current_user_stack_pointer();
#else
    volatile unsigned long stackp = current->mm->start_stack; // its just a stack smash in the end, it'll work.
#endif
    unsigned long envp, ld_preload_p, ld_library_path_p;

    unsigned long *envp_p = (unsigned long *)envp_arg;
    unsigned long *tmp_env_p = NULL, *tmp_env_p2 = NULL;
    size_t env_count = 0, total_size;
    long ret;

    envp = (unsigned long)untagged_addr((unsigned long)*envp_p);

    ld_preload_p = stackp = ALIGN_DOWN(stackp - sizeof(kLdPreload), 8);

    ret = copy_to_user((void __user *)ld_preload_p, kLdPreload, sizeof(kLdPreload));
    if (ret != 0) {
        pr_warn("write ld_preload when adb_root_handle_execve failed: %ld\n", ret);
        return -EFAULT;
    }

    ld_library_path_p = stackp = ALIGN_DOWN(stackp - sizeof(kLdLibraryPath), 8);

    ret = copy_to_user((void __user *)ld_library_path_p, kLdLibraryPath, sizeof(kLdLibraryPath));
    if (ret != 0) {
        pr_warn("write ld_library_path when adb_root_handle_execve failed: %ld\n", ret);
        return -EFAULT;
    }

    for (;;) {
        tmp_env_p2 = krealloc(tmp_env_p, (env_count + kReadEnvBatch + 2) * kPtrSize, GFP_KERNEL);
        if (tmp_env_p2 == NULL) {
            pr_err("alloc tmp env failed\n");
            ret = -ENOMEM;
            goto out_release_env_p;
        }
        tmp_env_p = tmp_env_p2;

        ret = copy_from_user(&tmp_env_p[env_count], (const void __user *)(envp + env_count * kPtrSize),
                             kReadEnvBatch * kPtrSize);
        if (ret < 0) {
            pr_warn("Access envp when adb_root_handle_execve failed: %ld\n", ret);
            ret = -EFAULT;
            goto out_release_env_p;
        }
        size_t read_count = kReadEnvBatch * kPtrSize - ret;
        size_t max_new_env_count = read_count / kPtrSize, new_env_count = 0;
        bool meet_zero = false;
        for (; new_env_count < max_new_env_count; new_env_count++) {
            if (!tmp_env_p[new_env_count + env_count]) {
                meet_zero = true;
                break;
            }
        }
        if (!meet_zero) {
            if (read_count % kPtrSize != 0) {
                pr_err("unaligned envp array!\n");
                ret = -EFAULT;
                goto out_release_env_p;
            } else if (ret != 0) {
                pr_err("truncated envp array!\n");
                ret = -EFAULT;
                goto out_release_env_p;
            }
        }
        env_count += new_env_count;
        if (meet_zero)
            break;
    }

    // We should have allocated enough memory
    // TODO: handle existing LD_PRELOAD
    tmp_env_p[env_count++] = ld_preload_p;
    tmp_env_p[env_count++] = ld_library_path_p;
    tmp_env_p[env_count++] = 0;
    total_size = env_count * kPtrSize;

    stackp -= total_size;

    ret = copy_to_user((void __user *)stackp, tmp_env_p, total_size);
    if (ret != 0) {
        pr_err("copy new env failed: %ld\n", ret);
        ret = -EFAULT;
        goto out_release_env_p;
    }

    *envp_p = stackp;
    ret = 0;

out_release_env_p:
    if (tmp_env_p) {
        kfree(tmp_env_p);
    }

    return ret;
}

#ifdef CONFIG_KSU_TRACEPOINT_HOOK
static long do_ksu_adb_root_handle_execve(const char __user *filename_user, struct pt_regs *regs, unsigned long *envp_p)
{
    if (likely(is_exec_adbd_tracepoint(filename_user) != 1)) {
        return 0;
    }

    if (unlikely(is_libadbroot_ok() != 1)) {
        return 0;
    }

    long ret = setup_ld_preload((void ***)envp_p);
    if (ret) {
        return ret;
    }

    pr_info("escape to root for adb\n");
    escape_to_root_for_adb_root();
    return 0;
}

long ksu_adb_root_handle_execve_tracepoint(struct pt_regs *regs)
{
    if (ksu_adb_root_is_enabled()) {
        return do_ksu_adb_root_handle_execve((const char __user *)PT_REGS_SYSCALL_PARM1_USER_PTR(regs), regs,
                                             (unsigned long *)&PT_REGS_NATIVE_PARM3(regs));
    }
    return 0;
}

long ksu_adb_root_handle_execveat_tracepoint(struct pt_regs *regs)
{
    if (ksu_adb_root_is_enabled()) {
        return do_ksu_adb_root_handle_execve((const char __user *)PT_REGS_USER_PTR(regs, 2), regs,
                                             (unsigned long *)&PT_REGS_NATIVE_SYSCALL_PARM4(regs));
    }
    return 0;
}
#else
static long do_ksu_adb_root_handle_execve(const char *filename, struct user_arg_ptr *envp)
{
    if (likely(is_exec_adbd(filename) != 1)) {
        return 0;
    }

    if (unlikely(is_libadbroot_ok() != 1)) {
        return 0;
    }

    long ret = setup_ld_preload((void ***)&(envp->ptr.native));
    if (ret) {
        return ret;
    }

    pr_info("escape to root for adb\n");
    escape_to_root_for_adb_root();
    return 0;
}

long ksu_adb_root_handle_execve_manual(const char *filename, struct user_arg_ptr *envp)
{
    if (ksu_adb_root_is_enabled()) {
        return do_ksu_adb_root_handle_execve(filename, envp);
    }
    return 0;
}
#endif

static int kernel_adb_root_feature_get(u64 *value)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return -EPERM;

    *value = READ_ONCE(state->adb_root_enabled) ? 1 : 0;
    return 0;
}

static int kernel_adb_root_feature_set(u64 value)
{
    struct kernelsu_state *state = ksu_current_state();
    bool enable = value != 0;

    if (!state)
        return -EPERM;

    WRITE_ONCE(state->adb_root_enabled, enable);
#if !defined(KSU_MAYBE_RUN_IN_NON_ANDROID) && defined(KSU_COMPAT_USE_STATIC_KEY)
    if (enable) {
        static_key_enable(&ksu_adb_root.key);
    } else {
        static_key_disable(&ksu_adb_root.key);
    }
#endif
    pr_info("adb_root: set to %d\n", enable);
    return 0;
}

static const struct ksu_feature_handler ksu_adb_root_handler = {
    .feature_id = KSU_FEATURE_ADB_ROOT,
    .name = "adb_root",
    .get_handler = kernel_adb_root_feature_get,
    .set_handler = kernel_adb_root_feature_set,
};

void __init ksu_adb_root_init(void)
{
    if (ksu_register_feature_handler(&ksu_adb_root_handler)) {
        pr_err("Failed to register adb_root feature handler\n");
    }
}

void __exit ksu_adb_root_exit(void)
{
    ksu_unregister_feature_handler(KSU_FEATURE_ADB_ROOT);
}
