#include "ksu.h"
#include "linux/cred.h"
#include <linux/err.h>
#include <linux/fs.h>
#include <linux/list.h>
#include <linux/slab.h>
#include <linux/bitmap.h>
#include <linux/string.h>
#include <linux/types.h>
#include <linux/version.h>
#include <linux/stat.h>
#include <linux/namei.h>
#include <linux/kernel.h> // for container_of in UL
#ifdef CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER
#include <linux/susfs.h>
#endif

#include "policy/allowlist.h"
#include "manager/apk_sign.h"
#include "klog.h" // IWYU pragma: keep
#include "manager/manager_identity.h"
#include "manager/throne_tracker.h"
#include "compat/kernel_compat.h"

#define SYSTEM_PACKAGES_LIST_PATH "/data/system/packages.list"
#define SYSTEM_PACKAGES_LIST_TMP_PATH "/data/system/packages.list.tmp"

struct uid_data {
    struct list_head list;
    u32 uid;
    char package[KSU_MAX_PACKAGE_NAME];
};

static void crown_manager(const char *apk, struct list_head *uid_data, u8 signature_index)
{
    char pkg[KSU_MAX_PACKAGE_NAME];
    struct uid_data *np;
    if (get_pkg_from_apk_path(pkg, apk) < 0) {
        pr_err("Failed to get package name from apk path: %s\n", apk);
        return;
    }

    pr_info("manager pkg: %s\n", pkg);

    list_for_each_entry (np, uid_data, list) {
        if (strncmp(np->package, pkg, KSU_MAX_PACKAGE_NAME) == 0) {
            pr_info("Crowning manager: %s uid=%d, signature_index=%d\n", pkg, np->uid, signature_index);

            ksu_register_manager(np->uid, signature_index);
            break;
        }
    }
}

#define DATA_PATH_LEN 384 // 384 is enough for /data/app/<package>/base.apk

struct data_path {
    char dirpath[DATA_PATH_LEN];
    int depth;
    struct list_head list;
};

struct apk_path_hash {
    unsigned int hash;
    bool exists;
    struct list_head list;
};

struct my_dir_context {
    struct dir_context ctx;
    struct list_head *data_path_list;
    char *parent_dir;
    void *private_data;
    int depth;
};
// https://docs.kernel.org/filesystems/porting.html
// filldir_t (readdir callbacks) calling conventions have changed. Instead of returning 0 or -E... it returns bool now. false means "no more" (as -E... used to) and true - "keep going" (as 0 in old calling conventions). Rationale: callers never looked at specific -E... values anyway. -> iterate_shared() instances require no changes at all, all filldir_t ones in the tree converted.
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 1, 0)
#define FILLDIR_RETURN_TYPE bool
#define FILLDIR_ACTOR_CONTINUE true
#define FILLDIR_ACTOR_STOP false
#else
#define FILLDIR_RETURN_TYPE int
#define FILLDIR_ACTOR_CONTINUE 0
#define FILLDIR_ACTOR_STOP -EINVAL
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 19, 0)
#define MY_ACTOR_CTX_ARG struct dir_context *ctx
#else
#define MY_ACTOR_CTX_ARG void *ctx_void
#endif

#ifdef KSU_MANAGER_PACKAGE
static bool ksu_manager_pkg_dir(const char *name, int namelen)
{
    static const char *const pkgs[] = {
        KSU_MANAGER_PACKAGE,
        "com.resukisu.resukisu",
        "com.resukisu.resukisu.dev",
    };
    int i;

    // /data/app/~~<hash> staging directories stay traversed
    if (namelen > 1 && name[0] == '~' && name[1] == '~')
        return true;
    for (i = 0; i < ARRAY_SIZE(pkgs); i++) {
        size_t len = strlen(pkgs[i]);
        if ((size_t)namelen > len && strncmp(name, pkgs[i], len) == 0 &&
            name[len] == '-')
            return true;
    }
    return false;
}
#endif

FILLDIR_RETURN_TYPE my_actor(MY_ACTOR_CTX_ARG, const char *name, int namelen, loff_t off, u64 ino, unsigned int d_type)
{
#if LINUX_VERSION_CODE < KERNEL_VERSION(3, 19, 0)
    // then pull it out of the void
    struct dir_context *ctx = (struct dir_context *)ctx_void;
#endif
    struct my_dir_context *my_ctx = container_of(ctx, struct my_dir_context, ctx);
    char dirpath[DATA_PATH_LEN];

    // we put the apk path we collected here
    char *candidate_path = (char *)my_ctx->private_data;

#ifdef CONFIG_KSU_DEBUG
    pr_info("Testing path: %s/%.*s", my_ctx->parent_dir, namelen, name);
#endif

    if (!my_ctx) {
        pr_err("Invalid context\n");
        return FILLDIR_ACTOR_STOP;
    }

    if (!strncmp(name, "..", namelen) || !strncmp(name, ".", namelen))
        return FILLDIR_ACTOR_CONTINUE; // Skip "." and ".."

    if (d_type == DT_DIR && namelen >= 8 && !strncmp(name, "vmdl", 4) && !strncmp(name + namelen - 4, ".tmp", 4)) {
        pr_info("Skipping directory: %.*s\n", namelen, name);
        return FILLDIR_ACTOR_CONTINUE; // Skip staging package
    }

    if (snprintf(dirpath, DATA_PATH_LEN, "%s/%.*s", my_ctx->parent_dir, namelen, name) >= DATA_PATH_LEN) {
        pr_err("Path too long: %s/%.*s\n", my_ctx->parent_dir, namelen, name);
        return FILLDIR_ACTOR_CONTINUE;
    }

    if (d_type == DT_DIR && my_ctx->depth > 0) {
#ifdef KSU_MANAGER_PACKAGE
        if (!ksu_manager_pkg_dir(name, namelen))
            return FILLDIR_ACTOR_CONTINUE;
#endif
        struct data_path *data = kzalloc(sizeof(struct data_path), GFP_KERNEL);

        if (!data) {
            pr_err("Failed to allocate memory for %s\n", dirpath);
            return FILLDIR_ACTOR_CONTINUE;
        }

        strscpy(data->dirpath, dirpath, DATA_PATH_LEN);
        data->depth = my_ctx->depth - 1;
        list_add_tail(&data->list, my_ctx->data_path_list);
        return FILLDIR_ACTOR_CONTINUE;
    }

    // now put this on candidate_path
    if (d_type == DT_REG && namelen == 8 && !memcmp(name, "base.apk", 8)) {
#ifndef CONFIG_KSU_MULTI_MANAGER_SUPPORT
        char path[DATA_PATH_LEN];
        char pkg[KSU_MAX_PACKAGE_NAME];

        // build path first
        snprintf(path, sizeof(path), "%s/%.*s", my_ctx->parent_dir, namelen, name);

        // extract package name from path
        if (get_pkg_from_apk_path(pkg, path) < 0) {
            pr_err("Failed to get package name from apk path: %s\n", path);
            return FILLDIR_ACTOR_CONTINUE;
        }

        // always allow these packages
        if (!strcmp(pkg, "com.resukisu.resukisu") || !strcmp(pkg, "com.resukisu.resukisu.dev"))
            goto write_candidate_path;

#ifdef KSU_MANAGER_PACKAGE
        // PR build
        if (!strcmp(pkg, KSU_MANAGER_PACKAGE))
            goto write_candidate_path;
#endif

        return FILLDIR_ACTOR_CONTINUE;
    write_candidate_path:
        strscpy(candidate_path, path, DATA_PATH_LEN);
#else
        snprintf(candidate_path, DATA_PATH_LEN, "%s/%.*s", my_ctx->parent_dir, namelen, name);
#endif
    }

    return FILLDIR_ACTOR_CONTINUE;
}

// compat: https://elixir.bootlin.com/linux/v3.9/source/include/linux/fs.h#L771
#if LINUX_VERSION_CODE >= KERNEL_VERSION(3, 9, 0)
#define S_MAGIC_COMPAT(x) ((x)->f_inode->i_sb->s_magic)
#else
#define S_MAGIC_COMPAT(x) ((x)->f_path.dentry->d_inode->i_sb->s_magic)
#endif

void search_manager(const char *path, int depth, struct list_head *uid_data)
{
    int i;
    unsigned long data_app_magic = 0;
    struct apk_path_hash *pos, *n;
    struct list_head data_path_list;
    struct data_path data = {};

    INIT_LIST_HEAD(&data_path_list);

    // First depth
    strscpy(data.dirpath, path, DATA_PATH_LEN);
    data.depth = depth;
    list_add_tail(&data.list, &data_path_list);

    // we put the apk path we collected here
    char candidate_path[DATA_PATH_LEN];

    for (i = depth; i >= 0; i--) {
        struct data_path *pos, *n;

        list_for_each_entry_safe (pos, n, &data_path_list, list) {
            struct my_dir_context ctx = {
                .ctx.actor = my_actor,
                .data_path_list = &data_path_list,
                .parent_dir = pos->dirpath,
                .private_data = candidate_path,
                .depth = pos->depth,
            };
            struct file *file;
            u8 signature_index = 0;

            // make sure to clean buffer on every iteration
            memset(candidate_path, 0, DATA_PATH_LEN);

            file = ksu_filp_open_nonotify(pos->dirpath, O_RDONLY | O_NOFOLLOW);
            if (IS_ERR(file)) {
                pr_err("Failed to open directory: %s, err: %ld\n", pos->dirpath, PTR_ERR(file));
                goto skip_iterate;
            }

            // grab magic on first folder, which is /data/app
            if (!data_app_magic) {
                if (S_MAGIC_COMPAT(file)) {
                    data_app_magic = S_MAGIC_COMPAT(file);
                    pr_info("%s: dir: %s got magic! 0x%lx\n", __func__, pos->dirpath, data_app_magic);
                } else {
                    filp_close(file, NULL);
                    goto skip_iterate;
                }
            }

            if (S_MAGIC_COMPAT(file) != data_app_magic) {
                pr_info("%s: skip: %s magic: 0x%lx expected: 0x%lx\n", __func__, pos->dirpath, S_MAGIC_COMPAT(file),
                        data_app_magic);
                filp_close(file, NULL);
                goto skip_iterate;
            }

            iterate_dir(file, &ctx.ctx);
            filp_close(file, NULL);
            if (!strstarts(candidate_path, "/data/ap"))
                goto skip_iterate;

            bool is_manager = is_manager_apk(candidate_path, &signature_index);
#ifdef CONFIG_KSU_MULTI_MANAGER_SUPPORT
            pr_info("Found new base.apk at path: %s, is_manager: %d\n", candidate_path, is_manager);
#else
            pr_info("Found manager base.apk at path: %s, is_manager: %d\n", candidate_path, is_manager);
#endif

            if (likely(!is_manager))
                goto skip_iterate;

            crown_manager(candidate_path, uid_data, signature_index);

        skip_iterate:
            list_del(&pos->list);
            if (pos != &data)
                kfree(pos);
        }
    }
}

static bool is_uid_exist(uid_t uid, char *package, void *data)
{
    struct list_head *list = (struct list_head *)data;
    struct uid_data *np;

    bool exist = false;
    list_for_each_entry (np, list, list) {
        if (np->uid == uid % PER_USER_RANGE && strncmp(np->package, package, KSU_MAX_PACKAGE_NAME) == 0) {
            exist = true;
            break;
        }
    }
    return exist;
}

struct track_throne_struct {
    unsigned int flags;
};

void do_track_throne(void *data)
{
    struct track_throne_struct *tts = (struct track_throne_struct *)data;
    unsigned int flags = tts->flags;
    kfree(tts);

    struct list_head uid_list;
    struct uid_data *np, *n;
    struct file *fp;
    char chr = 0;
    loff_t pos = 0;
    loff_t line_start = 0;
    char buf[KSU_MAX_PACKAGE_NAME];

    // init uid list head
    INIT_LIST_HEAD(&uid_list);

    const struct cred *old_cred = override_creds(ksu_cred);

    if (flags & TRACK_THRONE_FROM_RENAMEAT) {
        fp = filp_open(SYSTEM_PACKAGES_LIST_TMP_PATH, O_RDONLY, 0);
        if (IS_ERR(fp)) {
            pr_err("%s: open " SYSTEM_PACKAGES_LIST_TMP_PATH " failed: %ld\n", __func__, PTR_ERR(fp));
            goto out;
        }
    } else {
        fp = filp_open(SYSTEM_PACKAGES_LIST_PATH, O_RDONLY, 0);
        if (IS_ERR(fp)) {
            pr_err("%s: open " SYSTEM_PACKAGES_LIST_PATH " failed: %ld\n", __func__, PTR_ERR(fp));
            goto out;
        }
    }

    for (;;) {
        struct uid_data *data = NULL;
        ssize_t count = ksu_kernel_read_compat(fp, &chr, sizeof(chr), &pos);
        const char *delim = " ";
        char *package = NULL;
        char *tmp = NULL;
        char *uid = NULL;
        u32 res;

        if (count != sizeof(chr))
            break;
        if (chr != '\n')
            continue;

        count = ksu_kernel_read_compat(fp, buf, sizeof(buf) - 1, &line_start);
        if (count <= 0) {
            break;
        }
        buf[count] = '\0';

        data = kzalloc(sizeof(struct uid_data), GFP_KERNEL);
        if (!data) {
            filp_close(fp, 0);
            goto out;
        }

        tmp = buf;

        package = strsep(&tmp, delim);
        uid = strsep(&tmp, delim);
        if (!uid || !package) {
            pr_err("update_uid: package or uid is NULL!\n");
            kfree(data);
            break;
        }

        if (kstrtou32(uid, 10, &res)) {
            pr_err("update_uid: uid parse err\n");
            kfree(data);
            break;
        }
        data->uid = res;
        strscpy(data->package, package, KSU_MAX_PACKAGE_NAME);
        list_add_tail(&data->list, &uid_list);

        // reset line start
        line_start = pos;
    }

    filp_close(fp, 0);

    if (flags & TRACK_THRONE_PRUNE_ONLY)
        goto prune;

    // unregister all managers first
    ksu_unregister_all_manager();

    pr_info("Searching for manager(s)...\n");
    search_manager("/data/app", 2, &uid_list);
    pr_info("Manager search finished\n");

prune:
    // then prune the allowlist
    ksu_prune_allowlist(is_uid_exist, &uid_list);
out:
    // free uid_list
    list_for_each_entry_safe (np, n, &uid_list, list) {
        list_del(&np->list);
        kfree(np);
    }
    revert_creds(old_cred);
#ifdef CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER
    // Refresh after tracking completes, including deferred scans.
    susfs_parse_priority_app_strings();
#endif
#ifdef CONFIG_KSU_SUSFS_SUS_PATH
    // Renew the sus path uid bitmap filter
    susfs_parse_sus_path_app_strings();
#endif // #ifdef CONFIG_KSU_SUSFS_SUS_PATH
}

void track_throne(unsigned int flags)
{
    struct track_throne_struct *tts = kzalloc(sizeof(struct track_throne_struct), GFP_KERNEL);
    tts->flags = flags;

    if (flags & TRACK_THRONE_FORCE_SYNCHRONOUS) {
        // usecase:
        // renameat & userspace call

        do_track_throne(tts);
    } else {
        ksu_run_in_init_if_possible(do_track_throne, tts);
    }
}

// for 6.8- kernel, we can use LSM hook in manual hook
// 6.8+, we use pkg_observer
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 8, 0) && !defined(CONFIG_KSU_TRACEPOINT_HOOK)
#ifdef CONFIG_KSU_SUSFS
#include <linux/task_work.h>

static void ksu_track_throne_tw_func(struct callback_head *cb)
{
    kfree(cb);
    if (current->flags & PF_EXITING)
        return;
    track_throne(TRACK_THRONE_FORCE_SYNCHRONOUS);
}
#endif

void ksu_handle_rename(struct dentry *old_dentry, struct dentry *new_dentry)
{
    // skip kernel threads
    if (!current->mm) {
        return;
    }

    // skip non system uid
    if (ksu_get_uid_t(current_uid()) != 1000) {
        return;
    }

    if (!old_dentry || !new_dentry) {
        return;
    }

    // /data/system/packages.list.tmp -> /data/system/packages.list
    if (strcmp(new_dentry->d_iname, "packages.list")) {
        return;
    }

    char path[128];
    char *buf = dentry_path_raw(new_dentry, path, sizeof(path));
    if (IS_ERR(buf)) {
        pr_err("dentry_path_raw failed.\n");
        return;
    }

    if (!strstr(buf, "/system/packages.list")) {
        return;
    }

    pr_info("renameat: %s -> %s, new path: %s\n", old_dentry->d_iname, new_dentry->d_iname, buf);

    // a fancy thing to run in post renameat, execute in THIS task before return to userspace
    // we only need that in susfs, because some susfs things requires read /data/system/packages.list
    // even they using kthread, it still unreliable in some really slow devices
    // Let's directly call track_throne when renameat complete
#ifdef CONFIG_KSU_SUSFS
    struct callback_head *cb;

    if (!(current->flags & PF_KTHREAD)) {
        cb = kzalloc(sizeof(*cb), GFP_KERNEL);
        if (cb) {
            cb->func = ksu_track_throne_tw_func;
            if (!task_work_add(current, cb, TWA_RESUME))
                return;
            kfree(cb);
        }
        return;
    }
#endif
    // after renameat hook, packages.list.tmp -> packages.list
    // don't async for it, or it will always have an race
    // for example,
    // we put track_throne task to init
    // and user install an new app before task_work executed
    // ^ race here
    track_throne(TRACK_THRONE_FROM_RENAMEAT | TRACK_THRONE_FORCE_SYNCHRONOUS);
}
#endif

void __init ksu_throne_tracker_init(void)
{
    // nothing to do
}

void __exit ksu_throne_tracker_exit(void)
{
    // nothing to do
}
