// SPDX-License-Identifier: GPL-2.0
#include <linux/completion.h>
#include <linux/module.h>
#include <linux/fs.h>
#include <linux/namei.h>
#include <linux/fsnotify_backend.h>
#include <linux/sched.h>
#include <linux/slab.h>
#include <linux/mutex.h>
#include <linux/rculist.h>
#include <linux/task_work.h>
#include <linux/version.h>
#include "compat/kernel_compat.h"
#include "core/unload.h"
#include "infra/ksu_state.h"
#include "klog.h" // IWYU pragma: keep
#include "manager/manager_observer.h"
#include "manager/throne_tracker.h"

static DEFINE_MUTEX(observer_lock);

static void ksu_free_observer(struct fsnotify_group *group)
{
    struct kernelsu_state *state = group->private;

    complete(&state->observer_released);
}

static void ksu_track_throne_tw_func(struct callback_head *cb)
{
    kfree(cb);
    // Runs after exit_fs() if the task is exiting; path lookups would oops
    if (!(current->flags & PF_EXITING))
        track_throne(TRACK_THRONE_FORCE_SYNCHRONOUS);
#if KSU_CAN_UNLOAD
    module_put(THIS_MODULE);
#endif
}

// Never scan from the fsnotify handler: fsnotify_mark_srcu and the rename's dir
// locks would be held for the whole scan. Defer with task_work, not a kthread
// or kworker: the scan must finish before the rename returns, or the manager
// can be opened before it is crowned, and it must run in the renamer's
// (Android's) namespaces, which differ from init_task's on WSA/Waydroid.
static void ksu_defer_track_throne(void)
{
    struct callback_head *cb;

    if (!(current->flags & PF_KTHREAD)) {
        cb = kzalloc(sizeof(*cb), GFP_KERNEL);
        if (cb) {
            cb->func = ksu_track_throne_tw_func;
#if KSU_CAN_UNLOAD
            if (try_module_get(THIS_MODULE)) {
                if (!task_work_add(current, cb, TWA_RESUME))
                    return;
                module_put(THIS_MODULE);
            }
#else
            if (!task_work_add(current, cb, TWA_RESUME))
                return;
#endif
            kfree(cb);
        }
    }
    pr_warn_ratelimited("could not defer package scan\n");
}

static int ksu_handle_inode_event(struct fsnotify_mark *mark, u32 mask, struct inode *inode, struct inode *dir,
                                  const struct qstr *file_name, u32 cookie)
{
    /* Two containers may have marks on the same backing inode. */
    if (mark->group->private != ksu_current_state())
        return 0;
    if (!file_name)
        return 0;
    if (mask & FS_ISDIR)
        return 0;
    if (file_name->len == 13 && !memcmp(file_name->name, "packages.list", 13)) {
        pr_info("packages.list detected: %d\n", mask);
        ksu_defer_track_throne();
    }
    return 0;
}

static void ksu_free_mark(struct fsnotify_mark *mark)
{
    kfree(mark);
}

static const struct fsnotify_ops ksu_ops = {
    .handle_inode_event = ksu_handle_inode_event,
    .free_mark = ksu_free_mark,
    .free_group_priv = ksu_free_observer,
};

static void destroy_observer(struct kernelsu_state *state, struct fsnotify_group *group)
{
    fsnotify_destroy_group(group);
    /* The last mark can drop its reference asynchronously. */
    wait_for_completion(&state->observer_released);
}

void ksu_observer_unwatch_state(struct kernelsu_state *state)
{
    struct fsnotify_group *group;

    mutex_lock(&observer_lock);
    group = state->pkg_observer;
    state->pkg_observer = NULL;
    if (group)
        destroy_observer(state, group);
    mutex_unlock(&observer_lock);
}

int ksu_observer_init(void)
{
    struct kernelsu_state *state = ksu_current_state();
    struct fsnotify_group *group;
    struct fsnotify_mark *mark;
    struct path path;
    int ret = 0;

    if (!state)
        return -EPERM;

    mutex_lock(&observer_lock);
    if (state->pkg_observer)
        goto out;
    ret = kern_path("/data/system", LOOKUP_FOLLOW, &path);
    if (ret)
        goto out;

    mark = kzalloc(sizeof(*mark), GFP_KERNEL);
    if (!mark) {
        ret = -ENOMEM;
        goto put_path;
    }
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 0, 0)
    group = fsnotify_alloc_group(&ksu_ops, 0);
#else
    group = fsnotify_alloc_group(&ksu_ops);
#endif
    if (IS_ERR(group)) {
        ret = PTR_ERR(group);
        kfree(mark);
        goto put_path;
    }

    group->private = state;
    fsnotify_init_mark(mark, group);
    mark->mask = FS_CREATE | FS_MOVE | FS_EVENT_ON_CHILD;
    ret = fsnotify_add_inode_mark(mark, d_inode(path.dentry), 0);
    /* The group owns the attached mark and the mark pins the inode. */
    fsnotify_put_mark(mark);
    if (ret)
        destroy_observer(state, group);
    else
        state->pkg_observer = group;

put_path:
    path_put(&path);
out:
    mutex_unlock(&observer_lock);
    if (ret)
        pr_warn("cannot watch /data/system: %d\n", ret);
    return ret;
}

void __exit __nocfi ksu_observer_exit(void)
{
    ksu_state_for_each(ksu_observer_unwatch_state);
}
