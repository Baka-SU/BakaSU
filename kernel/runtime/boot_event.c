#include "feature/selinux_hide/selinux_hide.h"
#include <linux/err.h>
#include <linux/fs.h>
#include <linux/mutex.h>
#include <linux/namei.h>
#include <linux/printk.h>
#include <linux/version.h>

#include "infra/android_ns.h"
#include "policy/allowlist.h"
#include "policy/feature.h"
#include "klog.h" // IWYU pragma: keep
#include "runtime/ksud_boot.h"
#include "runtime/ksud.h"
#include "manager/manager_observer.h"
#include "manager/throne_tracker.h"

void on_post_fs_data(void)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return;

    mutex_lock(&state->post_fs_data_lock);
    if (state->post_fs_data_done) {
        pr_info("on_post_fs_data already done\n");
        goto out_unlock;
    }
    state->post_fs_data_done = true;
    pr_info("on_post_fs_data!\n");

    ksu_load_allow_list();
    ksu_observer_init();
    if (!ksu_in_android_container()) {
        ksu_stop_input_hook_runtime();
        ksu_selinux_hide_handle_post_fs_data();
    }

    // retry forced features which failed at second stage
    ksu_feature_apply_forced();

    // scan manager
    pr_info("post-fs-data triggered, scanning manager...");
    track_throne(0);

out_unlock:
    mutex_unlock(&state->post_fs_data_lock);
}

#if defined(CONFIG_EXT4_FS) && (LINUX_VERSION_CODE >= KERNEL_VERSION(4, 4, 0) || defined(KSU_HAS_MODERN_EXT4))
extern void ext4_unregister_sysfs(struct super_block *sb);
int nuke_ext4_sysfs(const char *mnt)
{
    struct path path;
    struct super_block *sb = NULL;
    const char *name = NULL;
    int err;

    err = kern_path(mnt, 0, &path);
    if (err) {
        pr_err("nuke path err: %d\n", err);
        return err;
    }

    sb = path.dentry->d_inode->i_sb;
    name = sb->s_type->name;
    if (strcmp(name, "ext4") != 0) {
        pr_info("nuke but module aren't mounted\n");
        path_put(&path);
        return -EINVAL;
    }

    ext4_unregister_sysfs(sb);
    path_put(&path);

    return 0;
}
#else
int nuke_ext4_sysfs(const char *mnt)
{
    pr_info("%s: feature not implemented!\n", __func__);
    return 0;
}
#endif

void on_module_mounted(void)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return;

    pr_info("on_module_mounted!\n");
    WRITE_ONCE(state->module_mounted, true);
}

void on_boot_completed(void)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return;

    WRITE_ONCE(state->boot_completed, true);
    pr_info("on_boot_completed!\n");
    track_throne(TRACK_THRONE_PRUNE_ONLY);
    if (!ksu_in_android_container())
        ksu_selinux_hide_drop_backup_if_unused();
}
