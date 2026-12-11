#include "feature/selinux_hide/selinux_hide.h"
#include <linux/rcupdate.h>
#include <linux/slab.h>
#include <linux/mm.h>
#include "core/unload.h"
#include <asm/current.h>
#include <linux/cred.h>
#include <linux/dcache.h>
#include <linux/err.h>
#include <linux/file.h>
#include <linux/fs.h>
#include <linux/version.h>
#include <linux/input.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0) && LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0)
#include <linux/sched/task.h>
#endif
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 4, 0)
#include <linux/input-event-codes.h>
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(3, 7, 0)
#include <uapi/linux/input.h>
#endif
#if LINUX_VERSION_CODE < KERNEL_VERSION(4, 1, 0)
#include <linux/aio.h>
#endif
#include <linux/kprobes.h>
#include <linux/printk.h>
#include <linux/types.h>
#include <linux/uaccess.h>
#include <linux/namei.h>
#include <linux/workqueue.h>
#include <linux/uio.h>
#include <linux/module.h>
#include <linux/mutex.h>
#include <linux/jump_label.h>
#include <linux/static_key.h>
#include <linux/vmalloc.h>
#include <linux/stat.h>

#include "compat/syscall_no.h"

#include "arch.h"
#include "klog.h" // IWYU pragma: keep
#include "ksu.h"
#include "ksud.h"
#include "ksud_boot.h"
#include "compat/kernel_compat.h"
#include "infra/android_ns.h"
#include "policy/feature.h"
#include "selinux/selinux.h"
#include "manager/throne_tracker.h"
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
#include "hook/syscall_hook.h"
#include "hook/syscall_event_bridge.h"
#endif
#include "preinit/preinit.h"

// clang-format off
static const char KERNEL_SU_RC[] = 
    "\n"

    "on post-fs-data\n"
    "	start logd\n"
    // We should wait for the post-fs-data finish
    "	exec u:r:" KERNEL_SU_DOMAIN ":s0 root -- " KSUD_PATH " post-fs-data\n"
    "\n"

    "on nonencrypted\n"
    "	exec u:r:" KERNEL_SU_DOMAIN ":s0 root -- " KSUD_PATH " services\n"
    "\n"

    "on property:vold.decrypt=trigger_restart_framework\n"
    "	exec u:r:" KERNEL_SU_DOMAIN ":s0 root -- " KSUD_PATH " services\n"
    "\n"

    "on property:sys.boot_completed=1\n"
    "	exec u:r:" KERNEL_SU_DOMAIN ":s0 root -- " KSUD_PATH " boot-completed\n"
    "\n"

    "\n";
// clang-format on

static DEFINE_MUTEX(init_rc_hook_lock);
static bool rc_hooked = false;
static bool module_rc_loaded = false;
static bool first_zygote = true;

static void stop_init_rc_hook_locked(void);
static void reset_init_rc_state_locked(void);

static long __nocfi notrace ksu_sys_read(const struct pt_regs *regs);
static long ksu_sys_fstat(const struct pt_regs *regs);

typedef long (*ksu_read_syscall_fn_t)(const struct pt_regs *regs);

static ksu_read_syscall_fn_t orig_sys_read;
static long (*orig_sys_fstat)(const struct pt_regs *regs);

#ifdef CONFIG_COMPAT
static ksu_read_syscall_fn_t orig_compat_sys_read;
// Android system use fstat64 for this usecase
static long (*orig_sys_fstat64)(const struct pt_regs *regs);
#endif

// clang-format off
#if defined(CONFIG_KSU_TRACEPOINT_HOOK)
    static struct work_struct stop_input_hook_work;
    static bool init_rc_hook_active;

    // tp hook will ask kernel unregister hook when we no need
    #define ksu_init_rc_hook_inactive() false
    #define ksu_input_hook_inactive() false

    static void stop_init_rc_hook_locked(void)
    {
        if (!init_rc_hook_active)
            return;
        init_rc_hook_active = false;
        ksu_syscall_table_unhook(__NR_read);
        ksu_syscall_table_unhook(__NR_fstat);
        #if defined(CONFIG_COMPAT) && defined(__aarch64__)
            ksu_compat_syscall_table_unhook(ksu_get_compat_syscall_no(read));
            ksu_compat_syscall_table_unhook(ksu_get_compat_syscall_no(fstat64));
        #endif
        pr_info("unregister init_rc syscall hook\n");
        pr_info("stop init_rc_hook!\n");
    }

    void ksu_start_init_rc_hook(void)
    {
        mutex_lock(&init_rc_hook_lock);
        reset_init_rc_state_locked();
        if (!init_rc_hook_active) {
            ksu_syscall_table_hook(__NR_read, ksu_sys_read, &orig_sys_read);
            ksu_syscall_table_hook(__NR_fstat, ksu_sys_fstat, &orig_sys_fstat);

#if defined(CONFIG_COMPAT) && defined(__aarch64__)
            ksu_compat_syscall_table_hook(ksu_get_compat_syscall_no(read), ksu_sys_read, &orig_compat_sys_read);
            ksu_compat_syscall_table_hook(ksu_get_compat_syscall_no(fstat64), ksu_sys_fstat, &orig_sys_fstat64);
#endif
            init_rc_hook_active = true;
            pr_info("register init_rc syscall hook\n");
        }
        mutex_unlock(&init_rc_hook_lock);
    }

    static inline void stop_input_hook(void)
    {
        bool ret = schedule_work(&stop_input_hook_work);
        pr_info("unregister input kprobe: %d!\n", ret);
    }
#elif defined(CONFIG_KSU_SUSFS)
    DEFINE_STATIC_KEY_TRUE(ksu_is_init_rc_hook_enabled);
    DEFINE_STATIC_KEY_TRUE(ksu_is_input_hook_enabled);

    // use define to avoid ifdef
    #define ksu_init_rc_hook_inactive() (!static_branch_likely(&ksu_is_init_rc_hook_enabled))
    #define ksu_input_hook_inactive() (!static_branch_likely(&ksu_is_input_hook_enabled))

    void ksu_start_init_rc_hook(void)
    {
        mutex_lock(&init_rc_hook_lock);
        reset_init_rc_state_locked();
        if (!static_key_enabled(&ksu_is_init_rc_hook_enabled))
            static_branch_enable(&ksu_is_init_rc_hook_enabled);
        pr_info("start init_rc_hook!\n");
        mutex_unlock(&init_rc_hook_lock);
    }

    static void stop_init_rc_hook_locked(void)
    {
        if (static_key_enabled(&ksu_is_init_rc_hook_enabled))
            static_branch_disable(&ksu_is_init_rc_hook_enabled);
        pr_info("stop init_rc_hook!\n");
    }

    static inline void stop_input_hook(void)
    {
        if (static_key_enabled(&ksu_is_input_hook_enabled))
            static_branch_disable(&ksu_is_input_hook_enabled);
    }

#elif defined(CONFIG_KSU_MANUAL_HOOK)
    #if defined(CONFIG_KSU_MANUAL_HOOK_AUTO_INITRC_HOOK) && defined(KSU_COMPAT_USE_STATIC_KEY)
        DEFINE_STATIC_KEY_TRUE(ksu_init_rc_hook);
        #define ksu_init_rc_hook_inactive() (!static_branch_likely(&ksu_init_rc_hook) || !ksu_is_current_android_ns())

        void ksu_start_init_rc_hook(void)
        {
            mutex_lock(&init_rc_hook_lock);
            reset_init_rc_state_locked();
            if (!static_key_enabled(&ksu_init_rc_hook))
                static_branch_enable(&ksu_init_rc_hook);
            pr_info("start init_rc_hook!\n");
            mutex_unlock(&init_rc_hook_lock);
        }

        static void stop_init_rc_hook_locked(void)
        {
            if (static_key_enabled(&ksu_init_rc_hook))
                static_branch_disable(&ksu_init_rc_hook);
            pr_info("stop init_rc_hook!\n");
        }
    #else
        bool ksu_init_rc_hook __read_mostly = true;
        #define ksu_init_rc_hook_inactive() (likely(!ksu_init_rc_hook || !ksu_is_current_android_ns()))

        void ksu_start_init_rc_hook(void)
        {
            mutex_lock(&init_rc_hook_lock);
            reset_init_rc_state_locked();
            ksu_init_rc_hook = true;
            pr_info("start init_rc_hook!\n");
            mutex_unlock(&init_rc_hook_lock);
        }

        static void stop_init_rc_hook_locked(void)
        {
            ksu_init_rc_hook = false;
            pr_info("stop init_rc_hook!\n");
        }
    #endif

    #if defined(CONFIG_KSU_MANUAL_HOOK_AUTO_INPUT_HOOK) && defined(KSU_COMPAT_USE_STATIC_KEY)
        DEFINE_STATIC_KEY_TRUE(ksu_input_hook);
        #define ksu_input_hook_inactive() (!static_branch_likely(!ksu_input_hook) || !ksu_is_current_android_ns())
        static void vol_detector_exit();

        static inline void stop_input_hook(void)
        {
            if (static_key_enabled(&ksu_input_hook))
                static_branch_disable(&ksu_input_hook);
            vol_detector_exit();
        }
    #else
        bool ksu_input_hook __read_mostly = true;
        #define ksu_input_hook_inactive() (likely(!ksu_input_hook || !ksu_is_current_android_ns()))

        #ifdef CONFIG_KSU_MANUAL_HOOK_AUTO_INPUT_HOOK
            static void vol_detector_exit();
            static inline void stop_input_hook(void)
            {
                ksu_input_hook = false;
                vol_detector_exit();
            }
        #else
            static inline void stop_input_hook(void)
            {
                ksu_input_hook = false;
            }
        #endif
    #endif

#else
    #error "Unsupported hook type"
#endif
// clang-format on

static bool check_argv(struct user_arg_ptr argv, int index, const char *expected, char *buf, size_t buf_len)
{
    const char __user *p;
    int argc;

    argc = ksu_count_user_args(argv, MAX_ARG_STRINGS);
    if (argc <= index)
        return false;

    p = get_user_arg_ptr(argv, index);
    if (!p || IS_ERR(p))
        goto fail;

    if (ksu_strncpy_from_user_nofault(buf, p, buf_len) <= 0)
        goto fail;

    buf[buf_len - 1] = '\0';
    return !strcmp(buf, expected);

fail:
    pr_err("check_argv failed\n");
    return false;
}

// IMPORTANT NOTE: the call from execve_handler_pre WON'T provided correct value for envp and flags in GKI version
void ksu_handle_execveat_ksud(char *filename, struct user_arg_ptr *argv, struct user_arg_ptr *envp, int *flags)
{
    static const char app_process[] = "/system/bin/app_process";

    /* This applies to versions Android 10+ */
    static const char system_bin_init[] = "/system/bin/init";
    /* This applies to versions between Android 6 ~ 9  */
    static const char old_system_init[] = "/init";
    static bool init_second_stage_executed = false;

    // https://cs.android.com/android/platform/superproject/+/android-16.0.0_r2:system/core/init/main.cpp;l=77
    if (unlikely(!memcmp(filename, system_bin_init, sizeof(system_bin_init) - 1) && argv)) {
        // /system/bin/init executed
        char buf[16];
        if (!init_second_stage_executed && check_argv(*argv, 1, "second_stage", buf, sizeof(buf))) {
            pr_info("/system/bin/init second_stage executed via argv1 check\n");
            ksu_preinit_release();
            ksu_selinux_hide_handle_second_stage();
            apply_kernelsu_rules();
            cache_sid();
            setup_ksu_cred();
            // after apply_kernelsu_rules, so that selinux_hide has its sepolicy backup
            ksu_feature_apply_forced();
            init_second_stage_executed = true;
        }
    } else if (unlikely(!memcmp(filename, old_system_init, sizeof(old_system_init) - 1) && argv)) {
        // /init executed
        int argc = ksu_count_user_args(*argv, MAX_ARG_STRINGS);
        pr_info("/init argc: %d\n", argc);
        if (argc > 1 && !init_second_stage_executed) {
            /* This applies to versions between Android 6 ~ 7 */
            char buf[16];
            if (!init_second_stage_executed && check_argv(*argv, 1, "--second-stage", buf, sizeof(buf))) {
                pr_info("/init second_stage executed via argv1 check\n");

                // This detect only happen in Android 10 +
                // But still init it to avoid we should handle more case
                ksu_selinux_hide_handle_second_stage();

                apply_kernelsu_rules();
                cache_sid();
                setup_ksu_cred();
                init_second_stage_executed = true;
            }
        } else if (argc == 1 && !init_second_stage_executed && envp) {
            int envc = ksu_count_user_args(*envp, MAX_ARG_STRINGS);
            if (envc > 0) {
                int n;
                for (n = 1; n <= envc; n++) {
                    const char __user *p = get_user_arg_ptr(*envp, n);
                    if (!p || IS_ERR(p)) {
                        continue;
                    }
                    char env[256];
                    // Reading environment variable strings from user space
                    if (ksu_strncpy_from_user_nofault(env, p, sizeof(env)) < 0)
                        continue;
                    // Parsing environment variable names and values
                    char *env_name = env;
                    char *env_value = strchr(env, '=');
                    if (env_value == NULL)
                        continue;
                    // Replace equal sign with string terminator
                    *env_value = '\0';
                    env_value++;
                    // Check if the environment variable name and value are matching
                    if (!strcmp(env_name, "INIT_SECOND_STAGE") &&
                        (!strcmp(env_value, "1") || !strcmp(env_value, "true"))) {
                        pr_info("/init second_stage executed via envp check\n");

                        // This detect only happen in Android 10 +
                        // But still init it to avoid we should handle more case
                        ksu_selinux_hide_handle_second_stage();

                        apply_kernelsu_rules();
                        cache_sid();
                        setup_ksu_cred();
                        init_second_stage_executed = true;
                        break;
                    }
                }
            }
        }
    }

    if (unlikely(READ_ONCE(first_zygote) && !memcmp(filename, app_process, sizeof(app_process) - 1) && argv)) {
        char buf[16];
        if (check_argv(*argv, 1, "-Xzygote", buf, sizeof(buf))) {
            pr_info("exec zygote, /data prepared, second_stage: %d\n", init_second_stage_executed);
            ksu_preinit_release();
            on_post_fs_data();
            WRITE_ONCE(first_zygote, false);
            ksu_stop_ksud_execve_hook();
        }
    }
}

static ssize_t (*orig_read)(struct file *, char __user *, size_t, loff_t *);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 16, 0) || defined(KSU_HAS_FOP_READ_ITER)
static ssize_t (*orig_read_iter)(struct kiocb *, struct iov_iter *);
#endif
static struct file_operations fops_proxy;
#if KSU_CAN_UNLOAD
static const struct file_operations *fops_proxy_original;

static int ksu_init_rc_release(struct inode *inode, struct file *file)
{
    int ret = 0;

    if (fops_proxy_original->release)
        ret = fops_proxy_original->release(inode, file);
    fops_put(fops_proxy_original);
    return ret;
}
#endif
static ssize_t ksu_rc_pos = 0;
const size_t ksu_rc_len = sizeof(KERNEL_SU_RC) - 1;

// Prefer /metadata/vold, else /metadata/watchdog, else /metadata.
#define MODULE_RC_PATH_VOLD "/metadata/vold/ksu/modules.rc"
#define MODULE_RC_PATH_WATCHDOG "/metadata/watchdog/ksu/modules.rc"
#define MODULE_RC_PATH_DEFAULT "/metadata/ksu/modules.rc"
static char *module_rc_buf;
static size_t module_rc_len;
static ssize_t module_rc_pos;

static struct file *open_module_rc(const char **chosen_path)
{
    struct file *f = filp_open(MODULE_RC_PATH_VOLD, O_RDONLY, 0);
    if (!IS_ERR(f)) {
        *chosen_path = MODULE_RC_PATH_VOLD;
        return f;
    }
    f = filp_open(MODULE_RC_PATH_WATCHDOG, O_RDONLY, 0);
    if (!IS_ERR(f)) {
        *chosen_path = MODULE_RC_PATH_WATCHDOG;
        return f;
    }
    f = filp_open(MODULE_RC_PATH_DEFAULT, O_RDONLY, 0);
    if (!IS_ERR(f)) {
        *chosen_path = MODULE_RC_PATH_DEFAULT;
        return f;
    }
    *chosen_path = MODULE_RC_PATH_DEFAULT;
    return f;
}

static void load_module_rc_once_locked(void)
{
    struct file *f;
    const char *path = NULL;
    loff_t pos = 0;
    ssize_t r;
    size_t fsize;
    const struct cred *old_cred;

    if (module_rc_loaded)
        return;
    module_rc_loaded = true;
    if (ksu_no_custom_rc) {
        pr_info("custom rc is disabled\n");
        return;
    }

    old_cred = override_creds(ksu_cred);

    f = open_module_rc(&path);
    if (IS_ERR(f)) {
        pr_info("module rc: open %s failed: %ld\n", path, PTR_ERR(f));
        goto out_revert_creds;
    }

    if (!S_ISREG(file_inode(f)->i_mode)) {
        pr_warn("module rc: %s is not a regular file\n", path);
        goto out_close_file;
    }

    fsize = i_size_read(file_inode(f));
    if (fsize == 0) {
        pr_warn("module rc: skip empty module rc\n");
        goto out_close_file;
    }

    module_rc_buf = vmalloc(fsize);
    if (!module_rc_buf) {
        pr_err("module rc: alloc %zu failed\n", fsize);
        goto out_close_file;
    }

    r = ksu_kernel_read_compat(f, module_rc_buf, fsize, &pos);

    if (r <= 0) {
        pr_err("module rc: read failed: %zd\n", r);
        vfree(module_rc_buf);
        module_rc_buf = NULL;
        goto out_close_file;
    }

    module_rc_len = r;
    pr_info("module rc: loaded %zu bytes from %s\n", module_rc_len, path);

out_close_file:
    filp_close(f, NULL);

out_revert_creds:
    revert_creds(old_cred);
}

static void load_module_rc_once(void)
{
    mutex_lock(&init_rc_hook_lock);
    load_module_rc_once_locked();
    mutex_unlock(&init_rc_hook_lock);
}

static void free_module_rc(void)
{
    vfree(module_rc_buf);
    module_rc_buf = NULL;
    module_rc_len = 0;
}

static void reset_init_rc_state_locked(void)
{
    rc_hooked = false;
    ksu_rc_pos = 0;
    module_rc_pos = 0;
    module_rc_loaded = false;
    free_module_rc();
}

// https://cs.android.com/android/platform/superproject/main/+/main:system/core/init/parser.cpp;l=144;drc=61197364367c9e404c7da6900658f1b16c42d0da
// https://cs.android.com/android/platform/superproject/main/+/main:system/libbase/file.cpp;l=241-243;drc=61197364367c9e404c7da6900658f1b16c42d0da
// The system will read init.rc file until EOF, whenever read() returns 0,
// so we begin append ksu rc when we meet EOF.

static ssize_t read_proxy(struct file *file, char __user *buf, size_t count, loff_t *pos)
{
    ssize_t ret = 0;
    size_t append_count;
    if (ksu_rc_pos && ksu_rc_pos < ksu_rc_len)
        goto append_ksu_rc;
    if (ksu_rc_pos >= ksu_rc_len && module_rc_pos < module_rc_len)
        goto append_module_rc;

    ret = orig_read(file, buf, count, pos);
    if (ret != 0) {
        return ret;
    }
    if (ksu_rc_pos >= ksu_rc_len && module_rc_pos >= module_rc_len) {
        return ret;
    }
    pr_info("read_proxy: orig read finished, start append rc\n");

append_ksu_rc:
    if (ksu_rc_pos < ksu_rc_len) {
        append_count = ksu_rc_len - ksu_rc_pos;
        if (append_count > count - ret)
            append_count = count - ret;
        // copy_to_user returns the number of bytes that could not be copied
        if (copy_to_user(buf + ret, KERNEL_SU_RC + ksu_rc_pos, append_count)) {
            pr_info("read_proxy: append error, totally appended %zd\n", ksu_rc_pos);
            return ret;
        }
        pr_info("read_proxy: append static %zu\n", append_count);
        ksu_rc_pos += append_count;
        ret += append_count;
        if (ksu_rc_pos == ksu_rc_len)
            pr_info("read_proxy: static append done\n");
    }

append_module_rc:
    if (module_rc_buf && module_rc_pos < module_rc_len && (size_t)ret < count) {
        append_count = module_rc_len - module_rc_pos;
        if (append_count > count - ret)
            append_count = count - ret;
        if (copy_to_user(buf + ret, module_rc_buf + module_rc_pos, append_count)) {
            pr_info("read_proxy: module append error, totally appended %zd\n", module_rc_pos);
            return ret;
        }
        pr_info("read_proxy: append module %zu\n", append_count);
        module_rc_pos += append_count;
        ret += append_count;
        if (module_rc_pos == (ssize_t)module_rc_len) {
            pr_info("read_proxy: module append done\n");
            free_module_rc();
        }
    }

    return ret;
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 16, 0) || defined(KSU_HAS_FOP_READ_ITER)
static ssize_t read_iter_proxy(struct kiocb *iocb, struct iov_iter *to)
{
    ssize_t ret = 0;
    size_t append_count;
    if (ksu_rc_pos && ksu_rc_pos < ksu_rc_len)
        goto append_ksu_rc;
    if (ksu_rc_pos >= ksu_rc_len && module_rc_pos < module_rc_len)
        goto append_module_rc;

    ret = orig_read_iter(iocb, to);
    if (ret != 0) {
        return ret;
    }
    if (ksu_rc_pos >= ksu_rc_len && module_rc_pos >= module_rc_len) {
        return ret;
    }
    pr_info("read_iter_proxy: orig read finished, start append rc\n");

append_ksu_rc:
    if (ksu_rc_pos < ksu_rc_len) {
        // copy_to_iter returns the number of bytes successfully copied
        append_count = copy_to_iter((void *)KERNEL_SU_RC + ksu_rc_pos, ksu_rc_len - ksu_rc_pos, to);
        if (!append_count) {
            pr_info("read_iter_proxy: append error, totally appended %zd\n", ksu_rc_pos);
            return ret;
        }
        pr_info("read_iter_proxy: append static %zu\n", append_count);
        ksu_rc_pos += append_count;
        ret += append_count;
        if (ksu_rc_pos == ksu_rc_len) {
            pr_info("read_iter_proxy: static append done\n");
        }
    }

append_module_rc:
    if (module_rc_buf && module_rc_pos < module_rc_len) {
        append_count = copy_to_iter((void *)module_rc_buf + module_rc_pos, module_rc_len - module_rc_pos, to);
        if (!append_count) {
            pr_info("read_iter_proxy: module append error, appended %zd\n", module_rc_pos);
            return ret;
        }
        pr_info("read_iter_proxy: append module %zu\n", append_count);
        module_rc_pos += append_count;
        ret += append_count;
        if (module_rc_pos == (ssize_t)module_rc_len) {
            pr_info("read_iter_proxy: module append done\n");
            free_module_rc();
        }
    }
    return ret;
}
#endif

static bool is_init_rc(struct file *fp)
{
    if (strcmp(current->comm, "init")) {
        // we are only interested in the `init` process.
        return false;
    }

    if (!S_ISREG(fp->f_path.dentry->d_inode->i_mode)) {
        return false;
    }

    // Bind mounts retain the source dentry name, so match the mounted path.
    char path[256];
    char *dpath = d_path(&fp->f_path, path, sizeof(path));

    if (IS_ERR(dpath)) {
        return false;
    }

    if (!!strcmp(dpath, "/init.rc") && !!strcmp(dpath, "/system/etc/init/hw/init.rc")) {
        return false;
    }

    return true;
}

#ifdef CONFIG_KSU_MANUAL_HOOK

// NOTE: https://github.com/tiann/KernelSU/commit/df640917d11dd0eff1b34ea53ec3c0dc49667002
// - added 260110, seems needed for A16 QPR 3

typedef enum {
    STAT_NATIVE, // struct stat
    STAT_COMPAT, // struct compat_stat
    STAT_STAT64 // struct stat64 // 32-bit uses this
} stat_type_t;

static __always_inline void ksu_common_newfstat_ret(unsigned long fd_long, void **statbuf_ptr, const int type)
{
    if (ksu_init_rc_hook_inactive())
        return;

    if (task_pid_vnr(current) != 1)
        return;

    if (!ksu_is_current_android_ns())
        return;

    if (!is_init(current_cred()))
        return;

    struct file *file = fget(fd_long);
    if (!file)
        return;

    if (!is_init_rc(file)) {
        fput(file);
        return;
    }
    fput(file);

    pr_info("%s: stat init.rc \n", __func__);
    load_module_rc_once();

    uintptr_t statbuf_ptr_local = (uintptr_t)*(void **)statbuf_ptr;
    void __user *statbuf = (void __user *)statbuf_ptr_local;
    if (!statbuf)
        return;

    void __user *st_size_ptr;
    long size, new_size;
    size_t extra = ksu_rc_len + module_rc_len;
    size_t len;

    st_size_ptr = statbuf + offsetof(struct stat, st_size);
    len = sizeof(long);

#if defined(__ARCH_WANT_STAT64) || defined(__ARCH_WANT_COMPAT_STAT64)
    if (type) {
        st_size_ptr = statbuf + offsetof(struct stat64, st_size);
        len = sizeof(long long);
    }
#endif

    if (copy_from_user(&size, st_size_ptr, len)) {
        pr_info("%s: read statbuf 0x%lx failed \n", __func__, (unsigned long)st_size_ptr);
        return;
    }

    new_size = size + extra;
    pr_info("%s: adding rc len: %ld -> %ld (static=%zu module=%zu)\n", __func__, size, new_size, ksu_rc_len,
            module_rc_len);

    if (!copy_to_user(st_size_ptr, &new_size, len))
        pr_info("%s: added rc len \n", __func__);
    else
        pr_info("%s: add rc len failed: statbuf 0x%lx \n", __func__, (unsigned long)st_size_ptr);

    return;
}

void ksu_handle_newfstat_ret(unsigned int *fd, struct stat __user **statbuf_ptr)
{
    unsigned long fd_long = (unsigned long)*fd;

    // native
    ksu_common_newfstat_ret(fd_long, (void **)statbuf_ptr, STAT_NATIVE);
}

#if defined(__ARCH_WANT_STAT64) || defined(__ARCH_WANT_COMPAT_STAT64)
void ksu_handle_fstat64_ret(unsigned long *fd, struct stat64 __user **statbuf_ptr)
{
    unsigned long fd_long = (unsigned long)*fd;

    // 32-bit call uses this!
    ksu_common_newfstat_ret(fd_long, (void **)statbuf_ptr, STAT_STAT64);
}
#endif

#endif

#ifdef CONFIG_KSU_SUSFS
void ksu_handle_vfs_fstat(int fd, loff_t *kstat_size_ptr)
{
    if (ksu_init_rc_hook_inactive())
        return;

    if (task_pid_vnr(current) != 1 || !ksu_is_current_android_ns())
        return;

    struct file *file = fget(fd);

    if (!file)
        return;

    if (is_init_rc(file)) {
        size_t extra;
        loff_t new_size;
        pr_info("stat init.rc");
        load_module_rc_once();

        extra = ksu_rc_len + module_rc_len;
        new_size = *kstat_size_ptr + extra;

        pr_info("adding rc len: %lld -> %lld", *kstat_size_ptr, new_size);
        *kstat_size_ptr = new_size;
    }
    fput(file);
}
#endif // #ifdef CONFIG_KSU_SUSFS

void ksu_handle_initrc(struct file *file)
{
    if (!file) {
        return;
    }

    if (ksu_init_rc_hook_inactive())
        return;

    if (task_pid_vnr(current) != 1)
        return;

    if (!ksu_is_current_android_ns())
        return;

    if (!is_init(current_cred()))
        return;

    if (!is_init_rc(file)) {
        return;
    }

    // we only process the first read
    mutex_lock(&init_rc_hook_lock);
    if (rc_hooked) {
        // we don't need these hooks, unregister it!
        mutex_unlock(&init_rc_hook_lock);
        return;
    }
    rc_hooked = true;
    stop_init_rc_hook_locked();

    // now we can sure that the init process is reading
    // `/init.rc` or `/system/etc/init/init.rc`

    load_module_rc_once_locked();
    ksu_rc_pos = 0;
    module_rc_pos = 0;

    pr_info("read init.rc, comm: %s, rc_count: %zu, module_rc: %zu\n", current->comm, ksu_rc_len, module_rc_len);

    // Now we need to proxy the read and modify the result!
    // But, we can not modify the file_operations directly, because it's in read-only memory.
    // We just replace the whole file_operations with a proxy one.
    memcpy(&fops_proxy, file->f_op, sizeof(struct file_operations));
    orig_read = file->f_op->read;
    if (orig_read) {
        fops_proxy.read = read_proxy;
    }
#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 16, 0) || defined(KSU_HAS_FOP_READ_ITER)
    orig_read_iter = file->f_op->read_iter;
    if (orig_read_iter) {
        fops_proxy.read_iter = read_iter_proxy;
    }
#endif
#if KSU_CAN_UNLOAD
    if (ksu_unloadable) {
        // The original file already holds its owner's reference. Keep it
        // until .release, and let the VFS release our pin after .release.
        __module_get(THIS_MODULE);
        fops_proxy_original = file->f_op;
        fops_proxy.owner = THIS_MODULE;
        fops_proxy.release = ksu_init_rc_release;
    }
#endif
    file->f_op = &fops_proxy;
    mutex_unlock(&init_rc_hook_lock);
}

#ifndef CONFIG_KSU_MANUAL_HOOK_AUTO_INITRC_HOOK
static void ksu_handle_sys_read_fd(unsigned int fd)
{
    if (ksu_init_rc_hook_inactive())
        return;

    if (task_pid_vnr(current) != 1 || !ksu_is_current_android_ns())
        return;

    struct file *file = fget(fd);
    if (!file) {
        return;
    }

    ksu_handle_initrc(file);

    fput(file);
}
#endif

int ksu_handle_sys_read(unsigned int fd, char __user **buf_ptr, size_t *count_ptr)
{
#ifdef CONFIG_KSU_MANUAL_HOOK_AUTO_INITRC_HOOK
    return 0; // dummy hook here
#else

    ksu_handle_sys_read_fd(fd);

    return 0;
#endif
}

static unsigned int volumedown_pressed_count = 0;

static bool is_volumedown_enough(unsigned int count)
{
    return count >= 3;
}

int ksu_handle_input_handle_event(unsigned int *type, unsigned int *code, int *value)
{
#ifdef CONFIG_KSU_MANUAL_HOOK_AUTO_INPUT_HOOK
    return 0; // dummy manual hook
#else
    if (ksu_input_hook_inactive())
        return 0;

    if (*type == EV_KEY && *code == KEY_VOLUMEDOWN) {
        int val = *value;
        if (val) {
            // key pressed, count it
            volumedown_pressed_count += 1;
            // don't stop hook, or sleep in atomic context
            // keep for on_post_fs_data do that
            // check https://github.com/Baka-SU/BakaSU/issues/363
            // if (is_volumedown_enough(volumedown_pressed_count)) {
            //     ksu_stop_input_hook_runtime();
            // }
        }
    }

    return 0;
#endif
}

#ifdef CONFIG_KSU_MANUAL_HOOK_AUTO_INPUT_HOOK
static void vol_detector_event(struct input_handle *handle, unsigned int type, unsigned int code, int value)
{
    if (!value)
        return;

    if (type != EV_KEY)
        return;

    if (code != KEY_VOLUMEDOWN)
        return;

    pr_info("KEY_VOLUMEDOWN press detected!\n");

    volumedown_pressed_count += 1;
    pr_info("volumedown_pressed_count: %d\n", volumedown_pressed_count);

    // yeah this fucks up, seems unreg in the same context is an issue
    // but then again, tehres no need to unreg here, just let on_post_fs_data do it
    //if (volume_pressed_count >= 3) {
    //	pr_info("KEY_VOLUMEDOWN pressed max times, safe mode detected!\n");
    //	ksu_stop_input_hook_runtime();
    //}
}

static int vol_detector_connect(struct input_handler *handler, struct input_dev *dev, const struct input_device_id *id)
{
    struct input_handle *handle;
    int error;

    handle = kzalloc(sizeof(struct input_handle), GFP_KERNEL);
    if (!handle)
        return -ENOMEM;

    handle->dev = dev;
    handle->handler = handler;
    handle->name = "ksu_handle_input";

    error = input_register_handle(handle);
    if (error)
        goto err_free_handle;

    error = input_open_device(handle);
    if (error)
        goto err_unregister_handle;

    return 0;

err_unregister_handle:
    input_unregister_handle(handle);
err_free_handle:
    kfree(handle);
    return error;
}

static const struct input_device_id vol_detector_ids[] = {
    {
        .flags = INPUT_DEVICE_ID_MATCH_EVBIT | INPUT_DEVICE_ID_MATCH_KEYBIT,
        .evbit = { BIT_MASK(EV_KEY) },
        .keybit = { [BIT_WORD(KEY_VOLUMEDOWN)] = BIT_MASK(KEY_VOLUMEDOWN) },
    },
    {}
};

static void vol_detector_disconnect(struct input_handle *handle)
{
    input_close_device(handle);
    input_unregister_handle(handle);
    kfree(handle);
}

MODULE_DEVICE_TABLE(input, vol_detector_ids);

static struct input_handler vol_detector_handler = {
    .event = vol_detector_event,
    .connect = vol_detector_connect,
    .disconnect = vol_detector_disconnect,
    .name = "ksu",
    .id_table = vol_detector_ids,
};

static int vol_detector_init()
{
    pr_info("vol_detector: init\n");
    return input_register_handler(&vol_detector_handler);
}

static void vol_detector_exit()
{
    pr_info("vol_detector: exit\n");
    input_unregister_handler(&vol_detector_handler);
}
#endif

#ifdef KSU_COMPAT_USE_STATIC_KEY
DEFINE_STATIC_KEY_TRUE(ksud_execve_key);

void ksu_stop_ksud_execve_hook(void)
{
    if (static_key_enabled(&ksud_execve_key))
        static_branch_disable(&ksud_execve_key);
}

void ksu_start_ksud_execve_hook(void)
{
    WRITE_ONCE(first_zygote, true);
    if (!static_key_enabled(&ksud_execve_key))
        static_branch_enable(&ksud_execve_key);
}
#else
bool ksud_execve_key __read_mostly = true;

void ksu_stop_ksud_execve_hook(void)
{
    ksud_execve_key = false;
}

void ksu_start_ksud_execve_hook(void)
{
    WRITE_ONCE(first_zygote, true);
    ksud_execve_key = true;
}
#endif

bool ksu_is_safe_mode()
{
    static bool safe_mode = false;
    if (safe_mode) {
        // don't need to check again, userspace may call multiple times
        return true;
    }

    if (ksu_late_loaded) {
        return false;
    }

    // stop hook first!
    ksu_stop_input_hook_runtime();

    pr_info("volumedown_pressed_count: %d\n", volumedown_pressed_count);
    if (is_volumedown_enough(volumedown_pressed_count)) {
        // pressed over 3 times
        pr_info("KEY_VOLUMEDOWN pressed max times, safe mode detected!\n");
        safe_mode = true;
        return true;
    }

    return false;
}

#ifdef CONFIG_KSU_TRACEPOINT_HOOK
static void ksu_execve_hook_ksud_common(const char __user *filename_user, struct user_arg_ptr argv)
{
    char path[32];
    long ret;
    unsigned long addr;
    const char __user *fn;

    if (!filename_user)
        return;

    addr = untagged_addr((unsigned long)filename_user);
    fn = (const char __user *)addr;

    memset(path, 0, sizeof(path));
    ret = strncpy_from_user(path, fn, 32);
    if (ret < 0) {
        pr_err("Access filename failed for execve_handler_pre\n");
        return;
    }

    ksu_handle_execveat_ksud(path, &argv, NULL, NULL);
}

void ksu_execve_hook_ksud(const struct pt_regs *regs)
{
    const char __user *filename_user = (const char __user *)PT_REGS_SYSCALL_PARM1_USER_PTR(regs);
    struct user_arg_ptr argv;

#ifdef CONFIG_COMPAT
    argv.is_compat = ksu_is_compat_task();
    if (argv.is_compat)
        argv.ptr.compat = (const compat_uptr_t __user *)PT_REGS_USER_PTR(regs, 2);
    else
#endif
        argv.ptr.native = (const char __user *const __user *)PT_REGS_USER_PTR(regs, 2);

    ksu_execve_hook_ksud_common(filename_user, argv);
}

void ksu_execveat_hook_ksud(const struct pt_regs *regs)
{
    const char __user *filename_user = (const char __user *)PT_REGS_USER_PTR(regs, 2);
    struct user_arg_ptr argv;

#ifdef CONFIG_COMPAT
    argv.is_compat = ksu_is_compat_task();
    if (argv.is_compat)
        argv.ptr.compat = (const compat_uptr_t __user *)PT_REGS_USER_PTR(regs, 3);
    else
#endif
        argv.ptr.native = (const char __user *const __user *)PT_REGS_USER_PTR(regs, 3);

    ksu_execve_hook_ksud_common(filename_user, argv);
}

#if defined(__has_attribute) && __has_attribute(musttail)
#define KSU_MUSTTAIL __attribute__((musttail))
#else
#define KSU_MUSTTAIL
#endif

static noinline ksu_read_syscall_fn_t ksu_sys_read_pre(const struct pt_regs *regs)
{
    unsigned int fd = PT_REGS_SYSCALL_PARM1(regs);
    char __user *buf = (char __user *)PT_REGS_USER_PTR(regs, 2);
    size_t count = PT_REGS_PARM3(regs);
    int idx = ksu_unload_callback_enter();

    ksu_handle_sys_read(fd, &buf, &count);
    ksu_unload_callback_exit(idx);

#if defined(__aarch64__) && defined(CONFIG_COMPAT)
    if (ksu_is_compat_task())
        return orig_compat_sys_read;
#endif
    return orig_sys_read;
}

static long __nocfi notrace ksu_sys_read(const struct pt_regs *regs)
{
    ksu_read_syscall_fn_t orig = ksu_sys_read_pre(regs);

    // Tail-call orig_sys_read so sleeping read() does not keep a module
    // refcount, SRCU lock, or return address in kernelsu.ko.
    KSU_MUSTTAIL return orig(regs);
}

static long ksu_sys_fstat(const struct pt_regs *regs)
{
    unsigned int fd = PT_REGS_SYSCALL_PARM1(regs);
    void __user *statbuf = PT_REGS_USER_PTR(regs, 2);
    int idx = ksu_unload_callback_enter();
    bool is_rc = false;
    long ret;
    if (task_pid_vnr(current) == 1 && ksu_is_current_android_ns() && is_init(current_cred())) {
        struct file *file = fget(fd);
        if (file) {
            if (is_init_rc(file)) {
                pr_info("stat init.rc");
                is_rc = true;
                load_module_rc_once();
            }
            fput(file);
        }
    }

#if defined(__aarch64__) && defined(CONFIG_COMPAT)
    if (ksu_is_compat_task()) {
        ret = orig_sys_fstat64(regs);
    } else {
        ret = orig_sys_fstat(regs);
    }
#else
    ret = orig_sys_fstat(regs);
#endif

    if (is_rc) {
        void __user *st_size_ptr;
        long long size, new_size;
        size_t st_size_size;
        size_t extra = ksu_rc_len + module_rc_len;
#if defined(__aarch64__) && defined(CONFIG_COMPAT)
        if (ksu_is_compat_task()) {
            st_size_ptr = statbuf + offsetof(struct stat64, st_size);
            st_size_size = sizeof_field(struct stat64, st_size);
        } else
#endif
        {
            st_size_ptr = statbuf + offsetof(struct stat, st_size);
            st_size_size = sizeof_field(struct stat, st_size);
        }
        if (!copy_from_user_nofault(&size, st_size_ptr, st_size_size)) {
            new_size = size + extra;
            pr_info("adding rc len: %lld -> %lld", size, new_size);
            if (!copy_to_user_nofault(st_size_ptr, &new_size, sizeof(size))) {
                pr_info("added rc len");
            } else {
                pr_err("add rc len failed: statbuf 0x%lx", (unsigned long)st_size_ptr);
            }
        } else {
            pr_err("read statbuf 0x%lx failed", (unsigned long)st_size_ptr);
        }
    }

    ksu_unload_callback_exit(idx);
    return ret;
}

static int input_handle_event_handler_pre(struct kprobe *p, struct pt_regs *regs)
{
    unsigned int *type = (unsigned int *)&PT_REGS_NATIVE_PARM2(regs);
    unsigned int *code = (unsigned int *)&PT_REGS_NATIVE_PARM3(regs);
    int *value = (int *)&PT_REGS_CCALL_PARM4(regs);
    return ksu_handle_input_handle_event(type, code, value);
}

static struct kprobe input_event_kp = {
    .symbol_name = "input_event",
    .pre_handler = input_handle_event_handler_pre,
};

static bool input_probe_registered;

static void do_stop_input_hook(struct work_struct *work)
{
    if (xchg(&input_probe_registered, false))
        unregister_kprobe(&input_event_kp);
}
#endif

void ksu_stop_input_hook_runtime(void)
{
    static bool input_hook_stopped = false;
    if (input_hook_stopped) {
        return;
    }
    input_hook_stopped = true;
    stop_input_hook();
}

// ksud: module support
void __init ksu_ksud_init(void)
{
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
    int ret;

#ifndef KSU_MAYBE_RUN_IN_NON_ANDROID
    ksu_start_init_rc_hook();
#endif

    INIT_WORK(&stop_input_hook_work, do_stop_input_hook);
    ret = register_kprobe(&input_event_kp);
    input_probe_registered = ret == 0;
    pr_info("ksud: input_event_kp: %d\n", ret);
#endif
#ifdef CONFIG_KSU_MANUAL_HOOK_AUTO_INPUT_HOOK
    vol_detector_init();
#endif
}

void __exit ksu_ksud_exit(void)
{
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
    do_stop_input_hook(NULL);
    cancel_work_sync(&stop_input_hook_work);
#endif

#ifdef CONFIG_KSU_MANUAL_HOOK_AUTO_INPUT_HOOK
    vol_detector_exit();
#endif
    volumedown_pressed_count = 0;
    vfree(module_rc_buf);
    module_rc_buf = NULL;
}
