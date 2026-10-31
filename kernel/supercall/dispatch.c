#include <linux/capability.h>
#include <linux/cred.h>
#include <linux/kallsyms.h>
#include <linux/mm.h>
#include <linux/ratelimit.h>
#include <linux/string.h>
#include <linux/slab.h>
#include <linux/kprobes.h>
#include <linux/syscalls.h>
#include <linux/uaccess.h>
#include <linux/version.h>
#ifdef CONFIG_KSU_SUSFS
#include <linux/susfs.h>
#include <linux/susfs_def.h>
#endif

#include <linux/vmalloc.h>
#include <linux/thread_info.h>
#include "uapi/supercall.h"
#include "supercall/internal.h"
#include "arch.h"
#include "policy/allowlist.h"
#include "policy/feature.h"
#include "klog.h" // IWYU pragma: keep
#include "runtime/ksud.h"
#include "feature/kernel_umount.h"
#include "compat/kernel_compat.h"
#include "manager/manager_identity.h"
#include "selinux/selinux.h"
#include "infra/file_wrapper.h"
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
#include "hook/tp_marker.h"
#endif
#include "feature/dynamic_manager.h"
#include "policy/app_profile.h"

#ifdef CONFIG_KSU_TOOLKIT_SUPPORT
#include <linux/utsname.h> // utsname() and uts_sem
#include "manager/manager_identity.h" // for change_manager_appid
#endif

#ifdef CONFIG_ARM64
#include "compat/apatch_conflict.h"
#endif

#include "sulog/event.h"
#include "sulog/fd.h"
#include "supercall/supercall.h"
#include "infra/symbol_resolver.h"
#include "preinit/preinit.h"

static int do_grant_root(void __user *arg)
{
    int ret;
    // we already checked the uid above in allowed_for_su().
    __u32 audit_uid = ksu_get_uid_t(current_uid());
    __u32 audit_euid = ksu_get_uid_t(current_euid());

    pr_info("allow root for: %d\n", audit_uid);
    ret = escape_with_root_profile();
    ksu_sulog_emit_grant_root(ret, audit_uid, audit_euid, GFP_KERNEL);

    return ret;
}

#ifdef CONFIG_KSU_TOOLKIT_SUPPORT
static uint32_t ksuver_override = 0;
static uint32_t ksuflags_override = 0;
#endif

static int do_get_info(void __user *arg)
{
    struct ksu_get_info_cmd cmd = { .version = KERNEL_SU_VERSION, .flags = 0 };

#ifdef MODULE
    cmd.flags |= KSU_GET_INFO_FLAG_LKM;
    if (ksu_bundled) {
        cmd.flags |= KSU_GET_INFO_FLAG_BUNDLED;
    }
#endif
#ifdef EXPECTED_PR_BUILD_SIZE
    cmd.flags |= KSU_GET_INFO_FLAG_PR_BUILD;
#endif
    if (is_manager()) {
        cmd.flags |= KSU_GET_INFO_FLAG_MANAGER;
    }
    if (ksu_late_loaded) {
        cmd.flags |= KSU_GET_INFO_FLAG_LATE_LOAD;
    }
    // preinit can not execute in late_load mode
    else if (ksu_preinit_enabled_param()) {
        cmd.flags |= KSU_GET_INFO_FLAG_PREINIT;
    }
    cmd.features = KSU_FEATURE_MAX;
    cmd.uapi_version = KERNEL_SU_UAPI_VERSION;

#ifdef CONFIG_KSU_TOOLKIT_SUPPORT
    if (ksuver_override)
        cmd.version = ksuver_override;

    if (ksuflags_override)
        cmd.flags = ksuflags_override;
#endif

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_version: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_get_info_legacy(void __user *arg)
{
    struct ksu_get_info_legacy_cmd cmd = { .version = KERNEL_SU_VERSION, .flags = 0 };

#ifdef MODULE
    cmd.flags |= KSU_GET_INFO_FLAG_LKM;
    if (ksu_bundled) {
        cmd.flags |= KSU_GET_INFO_FLAG_BUNDLED;
    }
#endif

    if (is_manager()) {
        cmd.flags |= KSU_GET_INFO_FLAG_MANAGER;
    }
    if (ksu_late_loaded) {
        cmd.flags |= KSU_GET_INFO_FLAG_LATE_LOAD;
    }
#ifdef EXPECTED_PR_BUILD_SIZE
    cmd.flags |= KSU_GET_INFO_FLAG_PR_BUILD;
#endif
    cmd.features = KSU_FEATURE_MAX;

#ifdef CONFIG_KSU_TOOLKIT_SUPPORT
    if (ksuver_override)
        cmd.version = ksuver_override;

    if (ksuflags_override)
        cmd.flags = ksuflags_override;
#endif

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_version: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_report_event(void __user *arg)
{
    static bool services_started = false;
    struct ksu_report_event_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        return -EFAULT;
    }

    switch (cmd.event) {
    case EVENT_POST_FS_DATA: {
        static bool post_fs_data_lock = false;

        // Reset for emulated soft reboot
        services_started = false;
        if (!post_fs_data_lock) {
            post_fs_data_lock = true;
            if (ksu_late_loaded) {
                pr_info("post-fs-data skipped (late load)\n");
            } else {
                pr_info("post-fs-data triggered\n");
                on_post_fs_data();
            }
        }
        break;
    }
    case EVENT_BOOT_COMPLETED: {
        static bool boot_complete_lock = false;
        if (!boot_complete_lock) {
            boot_complete_lock = true;
            if (ksu_late_loaded) {
                pr_info("boot_complete skipped (late load)\n");
            } else {
                pr_info("boot_complete triggered\n");
                on_boot_completed();
#ifdef CONFIG_KSU_SUSFS
                susfs_start_sdcard_monitor_fn();
#endif
            }
        }
        break;
    }
    case EVENT_MODULE_MOUNTED: {
        pr_info("module mounted!\n");
        on_module_mounted();
        break;
    }
    case EVENT_SERVICES: {
        if (services_started) {
            pr_info("services already started, skipping\n");
            return 0;
        }
        services_started = true;
        pr_info("services triggered\n");
        return 1;
    }
    default:
        break;
    }

    return 0;
}

static int do_set_sepolicy(void __user *arg)
{
    struct ksu_set_sepolicy_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        return -EFAULT;
    }

    return handle_sepolicy((void __user *)cmd.data, cmd.data_len);
}

static int do_check_safemode(void __user *arg)
{
    struct ksu_check_safemode_cmd cmd;

    cmd.in_safe_mode = ksu_is_safe_mode();

    if (cmd.in_safe_mode) {
        pr_warn("safemode enabled!\n");
    }

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("check_safemode: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_new_get_allow_list_common(void __user *arg, bool allow)
{
    struct ksu_new_get_allow_list_cmd cmd;
    int *arr = NULL;
    int err = 0;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        return -EFAULT;
    }

    if (cmd.count) {
        arr = kmalloc(sizeof(int) * cmd.count, GFP_KERNEL);
        if (!arr) {
            return -ENOMEM;
        }
    }

    bool success = ksu_get_allow_list(arr, cmd.count, &cmd.count, &cmd.total_count, allow);

    if (!success) {
        err = -EFAULT;
        goto out;
    }

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("new_get_allow_list: copy_to_user count failed\n");
        err = -EFAULT;
        goto out;
    }

    if (cmd.count && copy_to_user(&((struct ksu_new_get_allow_list_cmd *)arg)->uids, arr, sizeof(int) * cmd.count)) {
        pr_err("new_get_allow_list: copy_to_user uids failed\n");
        err = -EFAULT;
    }

out:
    if (arr) {
        kfree(arr);
    }
    return err;
}

static int do_new_get_deny_list(void __user *arg)
{
    return do_new_get_allow_list_common(arg, false);
}

static int do_new_get_allow_list(void __user *arg)
{
    return do_new_get_allow_list_common(arg, true);
}

static int do_get_allow_list_common(void __user *arg, bool allow)
{
    int *arr = NULL;
    int err = 0;
    u16 count;
    u32 out_count;
    static const u16 kSize = 128;

    arr = kmalloc(sizeof(int) * kSize, GFP_KERNEL);
    if (!arr) {
        return -ENOMEM;
    }

    bool success = ksu_get_allow_list(arr, kSize, &count, NULL, allow);

    if (!success) {
        err = -EFAULT;
        goto out;
    }

    out_count = count;

    if (copy_to_user(arg + offsetof(struct ksu_get_allow_list_cmd, count), &out_count, sizeof(u32))) {
        pr_err("get_allow_list: copy_to_user count failed\n");
        err = -EFAULT;
        goto out;
    }

    if (copy_to_user(arg, arr, sizeof(u32) * count)) {
        pr_err("get_allow_list: copy_to_user uids failed\n");
        err = -EFAULT;
    }

out:
    if (arr) {
        kfree(arr);
    }
    return err;
}

static int do_get_deny_list(void __user *arg)
{
    return do_get_allow_list_common(arg, false);
}

static int do_get_allow_list(void __user *arg)
{
    return do_get_allow_list_common(arg, true);
}

static int do_uid_granted_root(void __user *arg)
{
    struct ksu_uid_granted_root_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        return -EFAULT;
    }

    cmd.granted = ksu_is_uid_granted_root(cmd.uid);

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("uid_granted_root: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_uid_should_umount(void __user *arg)
{
    struct ksu_uid_should_umount_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        return -EFAULT;
    }

    cmd.should_umount = ksu_uid_should_umount(cmd.uid);

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("uid_should_umount: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

// this api is mainly used to tell the zygisk implementation which app is the root manager.
// we return the last used manager's uid so it can inject ZYGISK_ENABLED=1.
// if the user has not opened any manager yet, we return the first registered manager.
// if no manager is registered, return -1 (KSU_INVALID_APPID).
static int do_get_manager_appid(void __user *arg)
{
    struct ksu_get_manager_appid_cmd cmd;

#ifndef CONFIG_KSU_DISABLE_MANAGER
    cmd.appid = ksu_last_manager_appid;
#else
    cmd.appid = 0;
#endif

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_manager_appid: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_get_app_profile(void __user *arg)
{
#ifdef CONFIG_KSU_DISABLE_POLICY
    return -EOPNOTSUPP;
#endif
    uid_t uid;
    struct app_profile *profile;
    int ret = 0;

    if (copy_from_user(&uid, (char __user *)arg + offsetof(struct ksu_get_app_profile_cmd, profile.curr_uid),
                       sizeof(uid_t))) {
        pr_err("get_app_profile: copy_from_user failed\n");
        return -EFAULT;
    }

    rcu_read_lock();
    profile = ksu_get_app_profile(uid);
    rcu_read_unlock();
    if (!profile) {
        ret = -ENOENT;
    } else {
        if (copy_to_user((char __user *)arg + offsetof(struct ksu_get_app_profile_cmd, profile), profile,
                         sizeof(struct app_profile))) {
            pr_err("get_app_profile: copy_to_user failed\n");
            ret = -EFAULT;
        }
        ksu_put_app_profile(profile);
    }
    return ret;
}

static int do_set_app_profile(void __user *arg)
{
#ifdef CONFIG_KSU_DISABLE_POLICY
    return -EOPNOTSUPP;
#endif

    struct ksu_set_app_profile_cmd cmd;
    int ret;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("set_app_profile: copy_from_user failed\n");
        return -EFAULT;
    }

    ret = ksu_set_app_profile(&cmd.profile);
    if (!ret) {
        ksu_persistent_allow_list();
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
        ksu_mark_running_process();
#endif
    }

    return ret;
}

static int do_get_feature(void __user *arg)
{
    struct ksu_get_feature_cmd cmd;
    bool supported = false;
    int ret;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("get_feature: copy_from_user failed\n");
        return -EFAULT;
    }

    ret = ksu_get_feature(cmd.feature_id, &cmd.value, &supported);
    cmd.supported = 0;
    if (supported) {
        cmd.supported |= KSU_FEATURE_FLAG_SUPPORTED;
        if (ksu_feature_is_forced(cmd.feature_id)) {
            cmd.supported |= KSU_FEATURE_FLAG_FORCED;
        }
    }

    if (ret && supported) {
        pr_err("get_feature: failed for feature %u: %d\n", cmd.feature_id, ret);
        return ret;
    }

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_feature: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_set_feature(void __user *arg)
{
    struct ksu_set_feature_cmd cmd;
    int ret;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("set_feature: copy_from_user failed\n");
        return -EFAULT;
    }

    ret = ksu_set_feature(cmd.feature_id, cmd.value);
    if (ret) {
        pr_err("set_feature: failed for feature %u: %d\n", cmd.feature_id, ret);
        return ret;
    }

    return 0;
}

// kcompat for older kernel
// https://github.com/torvalds/linux/commit/4f0b9194bc119a9850a99e5e824808e2f468c348
// 6.8
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 8, 0) || defined(KSU_HAS_ANON_INODE_CREATE_FD)
#define getfd_secure anon_inode_create_getfd
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0) || defined(KSU_HAS_GETFD_SECURE)
#define getfd_secure anon_inode_getfd_secure
#else
// technically not a secure inode, but, this is the only way so.
#define getfd_secure(name, ops, data, flags, __unused) anon_inode_getfd(name, ops, data, flags)
#endif

static int do_get_wrapper_fd(void __user *arg)
{
    if (!ksu_file_sid) {
        return -EINVAL;
    }

    struct ksu_get_wrapper_fd_cmd cmd;
    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("get_wrapper_fd: copy_from_user failed\n");
        return -EFAULT;
    }

    return ksu_install_file_wrapper(cmd.fd);
}

static int do_manage_mark(void __user *arg)
{
    struct ksu_manage_mark_cmd cmd;
    int ret = 0;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("manage_mark: copy_from_user failed\n");
        return -EFAULT;
    }

    switch (cmd.operation) {
    case KSU_MARK_GET: {
#if defined(CONFIG_KSU_TRACEPOINT_HOOK)
        // Get task mark status
        ret = ksu_get_task_mark(cmd.pid);
        if (ret < 0) {
            pr_err("manage_mark: get failed for pid %d: %d\n", cmd.pid, ret);
            return ret;
        }
        cmd.result = (u32)ret;
#elif defined(CONFIG_KSU_SUSFS)
        if (susfs_is_current_proc_umounted()) {
            ret = 0; // SYSCALL_TRACEPOINT is NOT flagged
        } else {
            ret = 1; // SYSCALL_TRACEPOINT is flagged
        }
        pr_info("manage_mark: ret for pid %d: %d\n", cmd.pid, ret);
        cmd.result = (u32)ret;
#else
        cmd.result = 0;
#endif
        break;
    }
    case KSU_MARK_MARK: {
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
        if (cmd.pid == 0) {
            ksu_mark_all_process();
        } else {
            ret = ksu_set_task_mark(cmd.pid, true);
            if (ret < 0) {
                pr_err("manage_mark: set_mark failed for pid %d: %d\n", cmd.pid, ret);
                return ret;
            }
        }
#else
        if (cmd.pid != 0) {
            return 0;
        }
#endif
        break;
    }
    case KSU_MARK_UNMARK: {
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
        if (cmd.pid == 0) {
            ksu_unmark_all_process();
        } else {
            ret = ksu_set_task_mark(cmd.pid, false);
            if (ret < 0) {
                pr_err("manage_mark: set_unmark failed for pid %d: %d\n", cmd.pid, ret);
                return ret;
            }
        }
#else
        if (cmd.pid != 0) {
            return 0;
        }
#endif
        break;
    }
    case KSU_MARK_REFRESH: {
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
        ksu_mark_running_process();
        pr_info("manage_mark: refreshed running processes\n");
#else
        pr_info("manual_hook: cmd: KSU_MARK_REFRESH: do nothing\n");
#endif
        break;
    }
    default: {
        pr_err("manage_mark: invalid operation %u\n", cmd.operation);
        return -EINVAL;
    }
    }
    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("manage_mark: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_nuke_ext4_sysfs(void __user *arg)
{
    struct ksu_nuke_ext4_sysfs_cmd cmd;
    char mnt[256];
    long ret;

    if (copy_from_user(&cmd, arg, sizeof(cmd)))
        return -EFAULT;

    if (!cmd.arg)
        return -EINVAL;

    memset(mnt, 0, sizeof(mnt));

    const char __user *mnt_user = (const char __user *)(unsigned long)cmd.arg;

    ret = strncpy_from_user(mnt, mnt_user, sizeof(mnt));
    if (ret < 0) {
        pr_err("nuke ext4 copy mnt failed: %ld\n", ret);
        return -EFAULT;
    }

    if (ret == sizeof(mnt)) {
        pr_err("nuke ext4 mnt path too long\n");
        return -ENAMETOOLONG;
    }

    pr_info("do_nuke_ext4_sysfs: %s\n", mnt);

    return nuke_ext4_sysfs(mnt);
}

struct list_head mount_list = LIST_HEAD_INIT(mount_list);
DECLARE_RWSEM(mount_list_lock);

static int ksu_umount_list_getsize(struct ksu_manage_try_umount_cmd *cmd, bool legacy)
{
    // check for pointer first
    if (!cmd->arg)
        return -EFAULT;

    struct mount_entry *entry;
    size_t total_size = 0; // size of list in bytes

    down_read(&mount_list_lock);
    list_for_each_entry (entry, &mount_list, list) {
        total_size = total_size + strlen(entry->umountable) + 1; // + 1 for \0

        if (!legacy) {
            // not legacy, append the size of flags
            total_size += sizeof(unsigned int);
        }
    }
    up_read(&mount_list_lock);

    // debug
    pr_info("cmd_manage_try_umount: total_size: %zu\n", total_size);

    if (copy_to_user((size_t __user *)cmd->arg, &total_size, sizeof(total_size)))
        return -EFAULT;

    return 0;
}

static int ksu_umount_list_getlist(struct ksu_manage_try_umount_cmd *cmd, bool legacy)
{
    if (!cmd->arg)
        return -EFAULT;

    struct mount_entry *entry;
    char __user *user_buf = (char __user *)cmd->arg;
    size_t len;

    down_read(&mount_list_lock);

    list_for_each_entry (entry, &mount_list, list) {
        len = strlen(entry->umountable) + 1; // +1 for \0

        if (copy_to_user(user_buf, entry->umountable, len)) {
            up_read(&mount_list_lock);
            return -EFAULT;
        }
        user_buf += len;

        if (!legacy) {
            // non-legacy mode, includes flags too.
            // userspace can use a struct to receive data because the memory layout is fully consistent.
            if (copy_to_user(user_buf, &entry->flags, sizeof(entry->flags))) {
                up_read(&mount_list_lock);
                return -EFAULT;
            }
            user_buf += sizeof(entry->flags);
        }
    }

    up_read(&mount_list_lock);
    return 0;
}

static int manage_try_umount(void __user *arg)
{
    struct mount_entry *new_entry, *entry, *tmp;
    struct ksu_manage_try_umount_cmd cmd;
    char buf[256] = { 0 };

    if (copy_from_user(&cmd, arg, sizeof cmd))
        return -EFAULT;

    switch (cmd.mode) {
    case KSU_UMOUNT_WIPE: {
        struct mount_entry *entry, *tmp;
        down_write(&mount_list_lock);
        list_for_each_entry_safe (entry, tmp, &mount_list, list) {
            pr_info("wipe_umount_list: removing entry: %s\n", entry->umountable);
            list_del(&entry->list);
            kfree(entry->umountable);
            kfree(entry);
        }
        up_write(&mount_list_lock);

        return 0;
    }

    case KSU_UMOUNT_ADD: {
        long len = strncpy_from_user(buf, (const char __user *)cmd.arg, 256);
        if (len <= 0)
            return -EFAULT;

        buf[sizeof(buf) - 1] = '\0';

        new_entry = kzalloc(sizeof(*new_entry), GFP_KERNEL);
        if (!new_entry)
            return -ENOMEM;

        new_entry->umountable = kstrdup(buf, GFP_KERNEL);
        if (!new_entry->umountable) {
            kfree(new_entry);
            return -ENOMEM;
        }

        down_write(&mount_list_lock);

        // disallow dupes
        // if this gets too many, we can consider moving this whole task to a kthread
        list_for_each_entry (entry, &mount_list, list) {
            if (!strcmp(entry->umountable, buf)) {
                pr_info("cmd_manage_try_umount: %s is already here!\n", buf);
                up_write(&mount_list_lock);
                kfree(new_entry->umountable);
                kfree(new_entry);
                return -EEXIST;
            }
        }

        // now check flags and add
        // this also serves as a null check
        if (cmd.flags)
            new_entry->flags = cmd.flags;
        else
            new_entry->flags = 0;

        // debug
        list_add(&new_entry->list, &mount_list);
        up_write(&mount_list_lock);
        pr_info("cmd_manage_try_umount: %s added!\n", buf);

        return 0;
    }

    // this is just strcmp'd wipe anyway
    case KSU_UMOUNT_DEL: {
        long len = strncpy_from_user(buf, (const char __user *)cmd.arg, sizeof(buf) - 1);
        if (len <= 0)
            return -EFAULT;

        buf[sizeof(buf) - 1] = '\0';

        down_write(&mount_list_lock);
        list_for_each_entry_safe (entry, tmp, &mount_list, list) {
            if (!strcmp(entry->umountable, buf)) {
                pr_info("cmd_manage_try_umount: entry removed: %s\n", entry->umountable);
                list_del(&entry->list);
                kfree(entry->umountable);
                kfree(entry);
            }
        }
        up_write(&mount_list_lock);

        return 0;
    }
    // this way userspace can deduce the memory it has to prepare.
    case KSU_UMOUNT_GETSIZE_LEGACY: {
        return ksu_umount_list_getsize(&cmd, true);
    }

    case KSU_UMOUNT_GETSIZE_NEW: {
        return ksu_umount_list_getsize(&cmd, false);
    }

    // WARNING! this is straight up pointerwalking.
    // this way we don't need to redefine the ioctl defs.
    // this also avoids us needing to kmalloc
    // userspace has to send pointer to memory or pointer to a VLA.
    // userspace also has to process the flat blob itself and zero init properly.
    case KSU_UMOUNT_GETLIST_LEGACY: {
        return ksu_umount_list_getlist(&cmd, true);
    }

    case KSU_UMOUNT_GETLIST_NEW: {
        return ksu_umount_list_getlist(&cmd, false);
    }
    default: {
        pr_err("cmd_manage_try_umount: invalid operation %u\n", cmd.mode);
        return -EINVAL;
    }

    } // switch(cmd.mode)

    return 0;
}

static int do_set_init_pgrp(void __user *arg)
{
    int err;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 15, 0)
    struct pid *pids[PIDTYPE_MAX] = { 0 };
#endif

    write_lock_irq(&tasklist_lock);
    struct task_struct *p = current->group_leader;
    struct pid *init_group = task_pgrp(&init_task);

    err = -EPERM;
    if (task_session(p) != task_session(&init_task))
        goto out;

    err = 0;
    if (task_pgrp(p) != init_group) {
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 15, 0)
        change_pid(pids, p, PIDTYPE_PGID, init_group);
#else
        change_pid(p, PIDTYPE_PGID, init_group);
#endif
    }

out:
    write_unlock_irq(&tasklist_lock);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 15, 0)
    free_pids(pids);
#endif

    return err;
}

static int do_get_sulog_fd(void __user *arg)
{
    struct ksu_get_sulog_fd_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("get_sulog_fd: copy_from_user failed\n");
        return -EFAULT;
    }

    if (cmd.flags) {
        pr_err("get_sulog_fd: unsupported flags 0x%x\n", cmd.flags);
        return -EINVAL;
    }

    return ksu_install_sulog_fd();
}

static int do_disable_escape_to_root(void __user *arg)
{
    set_thread_flag(TIF_KSU_DISABLE_ESCAPE_WITH_ROOT);
    return 0;
}

/*
 * Resolve symbols of the running kernel image, exported or not, matching
 * them like ksuinit's /proc/kallsyms walk. Userspace uses this to bind a
 * module's undefined symbols before init_module, so the kernel never parses
 * the module ELF itself.
 */
static int do_lookup_symbols(void __user *arg)
{
    struct ksu_lookup_symbols_cmd cmd;
    const u64 __user *unames;
    u64 __user *uaddrs;
    char **names;
    unsigned long *addrs;
    int ret = 0;
    u32 i;

    if (copy_from_user(&cmd, arg, sizeof(cmd)))
        return -EFAULT;

    if (cmd.flags) {
        pr_err("lookup_symbols: unsupported flags 0x%x\n", cmd.flags);
        return -EINVAL;
    }
    if (!cmd.count || cmd.count > KSU_LOOKUP_SYMBOLS_MAX)
        return -EINVAL;

    // TODO overflow check backport
    names = vzalloc(cmd.count * sizeof(*names));
    if (!names) {
        return -ENOMEM;
    }

    addrs = vzalloc(cmd.count * sizeof(*addrs));
    if (!addrs) {
        vfree(names);
        return -ENOMEM;
    }

    unames = (const u64 __user *)(uintptr_t)cmd.names;
    uaddrs = (u64 __user *)(uintptr_t)cmd.addrs;
    for (i = 0; i < cmd.count; i++) {
        u64 uname;
        char *name;

        if (get_user(uname, unames + i)) {
            ret = -EFAULT;
            goto out;
        }
        name = strndup_user((const char __user *)(uintptr_t)uname, KSYM_NAME_LEN);
        if (IS_ERR(name)) {
            // An overlong name cannot be a kernel symbol: report it missing.
            if (PTR_ERR(name) == -EINVAL)
                continue;
            ret = PTR_ERR(name);
            goto out;
        }
        if (!*name) {
            kfree(name);
            continue;
        }
        names[i] = name;
    }

    ret = ksu_lookup_kernel_symbols((const char *const *)names, addrs, cmd.count);
    if (ret < 0)
        goto out;

    for (i = 0; i < cmd.count; i++) {
        if (put_user((u64)addrs[i], uaddrs + i)) {
            ret = -EFAULT;
            goto out;
        }
    }

out:
    if (names) {
        for (i = 0; i < cmd.count; i++)
            kfree(names[i]);
    }
    vfree(names);
    vfree(addrs);
    return ret;
}

// 100. GET_FULL_VERSION - Get full version string
static int do_get_full_version(void __user *arg)
{
    struct ksu_get_full_version_cmd cmd = { 0 };

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 13, 0)
    strscpy(cmd.version_full, KSU_VERSION_FULL, sizeof(cmd.version_full));
#else
    strlcpy(cmd.version_full, KSU_VERSION_FULL, sizeof(cmd.version_full));
#endif

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_full_version: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

// 101. HOOK_TYPE - Get hook type
static int do_get_hook_type(void __user *arg)
{
    struct ksu_hook_type_cmd cmd = { 0 };
#if defined(CONFIG_KSU_TRACEPOINT_HOOK)
    const char *type = "Tracepoint Syscall Redirect";
#elif defined(CONFIG_KSU_MANUAL_HOOK)
    const char *type = "Manual";
#elif defined(CONFIG_KSU_SUSFS)
    const char *type = "Inline";
#else
#error "Unsupported hook type"
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 13, 0)
    strscpy(cmd.hook_type, type, sizeof(cmd.hook_type));
#else
    strlcpy(cmd.hook_type, type, sizeof(cmd.hook_type));
#endif

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_hook_type: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

static int do_dynamic_manager(void __user *arg)
{
#ifdef CONFIG_KSU_DISABLE_MANAGER
    return -EOPNOTSUPP;
#else
    struct ksu_dynamic_manager_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(cmd))) {
        pr_err("dynamic_manager: copy_from_user failed\n");
        return -EFAULT;
    }

    int ret = ksu_handle_dynamic_manager(&cmd);
    if (ret)
        return ret;

    if (cmd.operation == DYNAMIC_MANAGER_OP_GET && copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("dynamic_manager: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
#endif
}

#ifndef CONFIG_KSU_DISABLE_MANAGER
extern int ksu_handle_get_managers_cmd(struct ksu_get_managers_cmd __user *arg, struct ksu_get_managers_cmd *cmd);
#endif

static int do_get_managers(void __user *arg)
{
    struct ksu_get_managers_cmd cmd;

    if (copy_from_user(&cmd, arg, sizeof(struct ksu_get_managers_cmd))) {
        return -EFAULT;
    }

#ifndef CONFIG_KSU_DISABLE_MANAGER
    int ret = ksu_handle_get_managers_cmd(arg, &cmd);
    if (ret) {
        return ret;
    }
#else
    cmd.count = 0;
    cmd.total_count = 0;
#endif

    if (copy_to_user(arg, &cmd, sizeof(struct ksu_get_managers_cmd))) {
        return -EFAULT;
    }

    return 0;
}

static int do_get_kernel_patch_implement(void __user *arg)
{
    struct ksu_get_kernel_patch_implement cmd = { 0 };
#ifdef CONFIG_ARM64
    cmd.type = kernel_patch_type;
#else
    // Kernel Patch are only support aarch64 ABI
    cmd.type = KERNEL_PATCH_NOT_FOUND;
#endif

    if (copy_to_user(arg, &cmd, sizeof(cmd))) {
        pr_err("get_kernel_patch_implement: copy_to_user failed\n");
        return -EFAULT;
    }

    return 0;
}

#ifdef CONFIG_KSU_SUSFS
int ksu_handle_susfs_cmd(unsigned int cmd, void __user **arg)
{
    switch (cmd) {
#ifdef CONFIG_KSU_SUSFS_SUS_PATH
    case CMD_SUSFS_ADD_SUS_PATH: {
        susfs_add_sus_path(arg);
        return 0;
    }
    case CMD_SUSFS_ADD_SUS_PATH_LOOP: {
        susfs_add_sus_path_loop(arg);
        return 0;
    }
    case CMD_SUSFS_SET_SUS_PATH_UID_FILTER: {
        susfs_set_sus_path_uid_filter(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_SUS_PATH
#ifdef CONFIG_KSU_SUSFS_SUS_MOUNT
    case CMD_SUSFS_HIDE_SUS_MNTS_FOR_NON_SU_PROCS: {
        susfs_set_hide_sus_mnts_for_non_su_procs(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_SUS_MOUNT
#ifdef CONFIG_KSU_SUSFS_SUS_KSTAT
    case CMD_SUSFS_ADD_SUS_KSTAT: {
        susfs_add_sus_kstat(arg);
        return 0;
    }
    case CMD_SUSFS_UPDATE_SUS_KSTAT: {
        susfs_update_sus_kstat(arg);
        return 0;
    }
    case CMD_SUSFS_ADD_SUS_KSTAT_STATICALLY: {
        susfs_add_sus_kstat(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_SUS_KSTAT
#ifdef CONFIG_KSU_SUSFS_SPOOF_UNAME
    case CMD_SUSFS_SET_UNAME: {
        susfs_set_uname(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_SPOOF_UNAME
#ifdef CONFIG_KSU_SUSFS_ENABLE_LOG
    case CMD_SUSFS_ENABLE_LOG: {
        susfs_enable_log(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_ENABLE_LOG
#ifdef CONFIG_KSU_SUSFS_SPOOF_CMDLINE_OR_BOOTCONFIG
    case CMD_SUSFS_SET_CMDLINE_OR_BOOTCONFIG: {
        susfs_set_cmdline_or_bootconfig(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_SPOOF_CMDLINE_OR_BOOTCONFIG
#ifdef CONFIG_KSU_SUSFS_OPEN_REDIRECT
    case CMD_SUSFS_ADD_OPEN_REDIRECT: {
        susfs_add_open_redirect(arg);
        return 0;
    }
#endif //#ifdef CONFIG_KSU_SUSFS_OPEN_REDIRECT
#ifdef CONFIG_KSU_SUSFS_SUS_MAP
    case CMD_SUSFS_ADD_SUS_MAP: {
        susfs_add_sus_map(arg);
        return 0;
    }
#endif // #ifdef CONFIG_KSU_SUSFS_SUS_MAP
#ifdef CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER
    case CMD_SUSFS_SET_PRIORITY_UID_FILTER: {
        susfs_set_priority_uid_filter(arg);
        return 0;
    }
#endif // CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER
    case CMD_SUSFS_ENABLE_AVC_LOG_SPOOFING: {
        susfs_set_avc_log_spoofing(arg);
        return 0;
    }
    case CMD_SUSFS_SHOW_ENABLED_FEATURES: {
        susfs_get_enabled_features(arg);
        return 0;
    }
    case CMD_SUSFS_SHOW_VARIANT: {
        susfs_show_variant(arg);
        return 0;
    }
    case CMD_SUSFS_SHOW_VERSION: {
        susfs_show_version(arg);
        return 0;
    }
    }
    return 0;
}
#endif

#ifdef CONFIG_KSU_TOOLKIT_SUPPORT
int ksu_try_handle_toolkit_cmd(int magic2, unsigned int cmd, void __user **arg)
{
    u64 reply = (u64)*arg;

    if (magic2 == CHANGE_MANAGER_UID) {
        pr_info("handle_toolkit_cmd: ksu_set_manager_appid to: %d\n", cmd);
        ksu_unregister_manager_by_signature_index(KSU_SIGNATURE_INDEX_KSU_TOOLKIT);
        ksu_register_manager(cmd, KSU_SIGNATURE_INDEX_KSU_TOOLKIT);

        if (copy_to_user((void __user *)*arg, &reply, sizeof(reply)))
            pr_err("handle_toolkit_cmd: reply fail\n");

        return 1;
    }

    if (magic2 == CHANGE_KSUVER) {
        pr_info("handle_toolkit_cmd: ksu_change_ksuver to: %d\n", cmd);
        ksuver_override = cmd;

        if (copy_to_user((void __user *)*arg, &reply, sizeof(reply)))
            pr_err("handle_toolkit_cmd: reply fail\n");

        return 1;
    }

    // WARNING!!! triple ptr zone! ***
    // https://wiki.c2.com/?ThreeStarProgrammer
    if (magic2 == CHANGE_SPOOF_UNAME) {
        char release_buf[65];
        char version_buf[65];
        static char original_release_buf[65] = { 0 };
        static char original_version_buf[65] = { 0 };

        // basically void * void __user * void __user *arg
        void ***ppptr = (void ***)(uintptr_t)arg;

        // user pointer storage
        // init this as zero so this works on 32-on-64 compat (LE)
        uint64_t u_pptr = 0;
        uint64_t u_ptr = 0;

        pr_info("handle_toolkit_cmd: ppptr: 0x%lx \n", (uintptr_t)ppptr);

        // arg here is ***, dereference to pull out **
        if (copy_from_user(&u_pptr, (void __user *)*ppptr, sizeof(u_pptr))) {
            pr_err("handle_toolkit_cmd: copy_from_user fail\n");
            return 1;
        }

        pr_info("handle_toolkit_cmd: u_pptr: 0x%lx \n", (uintptr_t)u_pptr);

        // now we got the __user **
        // we cannot dereference this as this is __user
        // we just do another copy_from_user to get it
        if (copy_from_user(&u_ptr, (void __user *)u_pptr, sizeof(u_ptr))) {
            pr_err("handle_toolkit_cmd: copy_from_user fail\n");
            return 1;
        }

        // for release
        if (strncpy_from_user(release_buf, (char __user *)u_ptr, sizeof(release_buf)) < 0) {
            pr_err("handle_toolkit_cmd: strncpy_from_user fail\n");
            return 1;
        }
        release_buf[sizeof(release_buf) - 1] = '\0';

        // for version
        if (strncpy_from_user(version_buf, (char __user *)(u_ptr + strlen(release_buf) + 1), sizeof(version_buf)) < 0) {
            pr_err("handle_toolkit_cmd: strncpy_from_user fail\n");
            return 1;
        }
        version_buf[sizeof(version_buf) - 1] = '\0';

        if (original_release_buf[0] == '\0') {
            struct new_utsname *u_curr = utsname();
            // we save current version as the original before modifying
            strscpy(original_release_buf, u_curr->release, sizeof(original_release_buf));
            strscpy(original_version_buf, u_curr->version, sizeof(original_version_buf));
            pr_info("handle_toolkit_cmd: original uname saved: %s %s\n", original_release_buf, original_version_buf);
        }

        // so user can reset
        if (!strcmp(release_buf, "default")) {
            memcpy(release_buf, original_release_buf, sizeof(release_buf));
        }
        if (!strcmp(version_buf, "default")) {
            memcpy(version_buf, original_version_buf, sizeof(version_buf));
        }

        pr_info("handle_toolkit_cmd: spoofing kernel to: %s - %s\n", release_buf, version_buf);

        struct new_utsname *u = utsname();

        down_write(&uts_sem);
        strscpy_pad(u->release, release_buf, sizeof(u->release));
        strscpy_pad(u->version, version_buf, sizeof(u->version));
        up_write(&uts_sem);

        // we write our confirmation on **
        if (copy_to_user((void __user *)*arg, &reply, sizeof(reply)))
            pr_err("handle_toolkit_cmd: reply fail\n");

        return 1;
    }

    if (magic2 == CHANGE_KSUFLAGS) {
        pr_info("handle_toolkit_cmd: ksu_change_ksuflags to: %d\n", cmd);
        ksuflags_override = cmd;

        if (copy_to_user((void __user *)*arg, &reply, sizeof(reply)))
            pr_err("handle_toolkit_cmd: reply fail\n");

        return 1;
    }
    return 0;
}
#endif

// IOCTL handlers mapping table
// clang-format off
static const struct ksu_ioctl_cmd_map ksu_ioctl_handlers[] = {
    { 
        .cmd = KSU_IOCTL_GRANT_ROOT, 
        .name = "GRANT_ROOT", 
        .handler = do_grant_root, 
        .perm_check = allowed_for_su 
    },
    { 
        .cmd = KSU_IOCTL_GET_INFO, 
        .name = "GET_INFO", 
        .handler = do_get_info, 
        .perm_check = always_allow 
    },
    {
        .cmd = KSU_IOCTL_GET_INFO_LEGACY,
        .name = "GET_INFO_LEGACY",
        .handler = do_get_info_legacy,
        .perm_check = always_allow
    },
    { 
        .cmd = KSU_IOCTL_REPORT_EVENT, 
        .name = "REPORT_EVENT", 
        .handler = do_report_event, 
        .perm_check = only_root 
    },
    { 
        .cmd = KSU_IOCTL_SET_SEPOLICY, 
        .name = "SET_SEPOLICY", 
        .handler = do_set_sepolicy, 
        .perm_check = only_root 
    },
    { 
        .cmd = KSU_IOCTL_CHECK_SAFEMODE,
        .name = "CHECK_SAFEMODE",
        .handler = do_check_safemode,
        .perm_check = always_allow 
    },
    { 
        .cmd = KSU_IOCTL_GET_ALLOW_LIST,
        .name = "GET_ALLOW_LIST",
        .handler = do_get_allow_list,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_GET_DENY_LIST,
        .name = "GET_DENY_LIST",
        .handler = do_get_deny_list,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_NEW_GET_ALLOW_LIST,
        .name = "NEW_GET_ALLOW_LIST",
        .handler = do_new_get_allow_list,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_NEW_GET_DENY_LIST,
        .name = "NEW_GET_DENY_LIST",
        .handler = do_new_get_deny_list,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_UID_GRANTED_ROOT,
        .name = "UID_GRANTED_ROOT",
        .handler = do_uid_granted_root,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_UID_SHOULD_UMOUNT,
        .name = "UID_SHOULD_UMOUNT",
        .handler = do_uid_should_umount,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_GET_MANAGER_APPID,
        .name = "GET_MANAGER_APPID",
        .handler = do_get_manager_appid,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_GET_APP_PROFILE,
        .name = "GET_APP_PROFILE",
        .handler = do_get_app_profile,
        .perm_check = only_manager 
    },
    { 
        .cmd = KSU_IOCTL_SET_APP_PROFILE,
        .name = "SET_APP_PROFILE",
        .handler = do_set_app_profile,
        .perm_check = only_manager 
    },
    { 
        .cmd = KSU_IOCTL_GET_FEATURE, 
        .name = "GET_FEATURE", 
        .handler = do_get_feature, 
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_SET_FEATURE, 
        .name = "SET_FEATURE", 
        .handler = do_set_feature, 
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_GET_WRAPPER_FD,
        .name = "GET_WRAPPER_FD",
        .handler = do_get_wrapper_fd,
        .perm_check = manager_or_root,
        .allow_su_session = true
    },
    { 
        .cmd = KSU_IOCTL_MANAGE_MARK, 
        .name = "MANAGE_MARK", 
        .handler = do_manage_mark, 
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_NUKE_EXT4_SYSFS,
        .name = "NUKE_EXT4_SYSFS",
        .handler = do_nuke_ext4_sysfs,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_MANAGE_TRY_UMOUNT,
        .name = "MANAGE_TRY_UMOUNT",
        .handler = manage_try_umount,
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_SET_INIT_PGRP, 
        .name = "SET_INIT_PGRP", 
        .handler = do_set_init_pgrp, 
        .perm_check = only_root 
    },
    {
        .cmd = KSU_IOCTL_GET_SULOG_FD,
        .name = "GET_SULOG_FD",
        .handler = do_get_sulog_fd,
        .perm_check = only_root
    },
    {
        .cmd = KSU_IOCTL_DISABLE_ESCAPE_TO_ROOT,
        .name = "DISABLE_ESCAPE_TO_ROOT",
        .handler = do_disable_escape_to_root,
        .perm_check = only_root,
        .allow_su_session = true
    },
    {
        .cmd = KSU_IOCTL_LOOKUP_SYMBOLS,
        .name = "LOOKUP_SYMBOLS",
        .handler = do_lookup_symbols,
        .perm_check = only_root
    },
    // downstream begin
    { 
        .cmd = KSU_IOCTL_GET_FULL_VERSION,
        .name = "GET_FULL_VERSION",
        .handler = do_get_full_version,
        .perm_check = always_allow 
    },
    { 
        .cmd = KSU_IOCTL_HOOK_TYPE, 
        .name = "GET_HOOK_TYPE", 
        .handler = do_get_hook_type, 
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_DYNAMIC_MANAGER,
        .name = "SET_DYNAMIC_MANAGER",
        .handler = do_dynamic_manager,
        .perm_check = only_root 
    },
    { 
        .cmd = KSU_IOCTL_GET_MANAGERS, 
        .name = "GET_MANAGERS", 
        .handler = do_get_managers, 
        .perm_check = manager_or_root 
    },
    { 
        .cmd = KSU_IOCTL_GET_KERNEL_PATCH_IMPLEMENT, 
        .name = "GET_KERNEL_PATCH_IMPLEMENT", 
        .handler = do_get_kernel_patch_implement, 
        .perm_check = manager_or_root 
    },
    { 
        .cmd = 0, 
        .name = NULL, 
        .handler = NULL, 
        .perm_check = NULL 
    } // Sentine
};
// clang-format on

long ksu_supercall_handle_ioctl(const struct file *filp, unsigned int cmd, void __user *argp)
{
    int i;

#ifdef CONFIG_KSU_DEBUG
    pr_info("ksu ioctl: cmd=0x%x from uid=%d\n", cmd, ksu_get_uid_t(current_uid()));
#endif

    for (i = 0; ksu_ioctl_handlers[i].handler; i++) {
        if (cmd == ksu_ioctl_handlers[i].cmd) {
            // Check permission first
            if (ksu_ioctl_handlers[i].perm_check && !ksu_ioctl_handlers[i].perm_check() &&
                !(ksu_ioctl_handlers[i].allow_su_session && ksu_is_su_session_fd(filp))) {
                pr_warn("ksu ioctl: permission denied for cmd=0x%x uid=%d\n", cmd, ksu_get_uid_t(current_uid()));
                return -EPERM;
            }
            // Execute handler
            int ret = ksu_ioctl_handlers[i].handler(argp);
            return ret;
        }
    }

    pr_warn_ratelimited("ksu ioctl: unsupported command 0x%x\n", cmd);
    return -ENOTTY;
}

void __init ksu_supercall_dump_commands(void)
{
    int i;

    pr_info("KernelSU IOCTL Commands:\n");
    for (i = 0; ksu_ioctl_handlers[i].handler; i++) {
        pr_info("  %-18s = 0x%08x\n", ksu_ioctl_handlers[i].name, ksu_ioctl_handlers[i].cmd);
    }
}

void ksu_supercall_cleanup_state(void)
{
    struct mount_entry *entry, *tmp;

    down_write(&mount_list_lock);
    list_for_each_entry_safe (entry, tmp, &mount_list, list) {
        list_del(&entry->list);
        kfree(entry->umountable);
        kfree(entry);
    }
    up_write(&mount_list_lock);
}
