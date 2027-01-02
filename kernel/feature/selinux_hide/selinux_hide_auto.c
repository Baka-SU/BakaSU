// WARN: NEVER compile standalone
// This file MUST be include by selinux_hide.c !!!

#include <linux/cred.h>
#include <linux/cpu.h>
#include <linux/uaccess.h>
#include <linux/ratelimit.h>
#include <linux/fs.h>
#include <asm-generic/errno-base.h>
#include <net/genetlink.h>
#include <linux/audit.h>
#include <linux/capability.h>
#include <linux/moduleparam.h>
#include <linux/rcupdate.h>
#include <linux/rwlock_types.h>
#include <linux/security.h>
#include <linux/xattr.h>
#include <linux/stop_machine.h>

#include <ss/context.h>
#include <ss/sidtab.h>
#include <ss/mls.h>
#include <ss/conditional.h>

#include "avc.h"
#include "linux/kallsyms.h"
#include "objsec.h"
#include "hook/patch_memory.h"
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
#include "hook/lsm_hook_magic.h"
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(4, 2, 0) || defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS)
#include <linux/lsm_hooks.h>
#endif

static bool ksu_selinux_hide_keep_backup __read_mostly = false;

#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
static int ksu_security_context_to_sid(struct policydb *policydb, struct sidtab *sidtab, const char *scontext,
                                       u32 scontext_len, u32 *sid, u32 def_sid, gfp_t gfp_flags, u32 *orig_sid_p,
                                       int *orig_rc_p);
#endif
static int ksu_security_sid_to_context(struct policydb *policydb, struct sidtab *sidtab, u32 sid, char **scontext,
                                       u32 *scontext_len);
static __nocfi int ksu_security_compute_av_user(struct policydb *policydb, struct sidtab *sidtab, u32 ssid,
                                                bool s_from_backup, u32 tsid, bool t_from_backup, u16 tclass,
                                                struct av_decision *avd);
struct extended_perms;
static void ksu_context_struct_compute_av_fallback(struct policydb *policydb, struct context *scontext,
                                                   struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                   struct extended_perms *xperms);
#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
static void ksu_lock_sepolicy_legacy(void);
static void ksu_unlock_sepolicy_legacy(void);
static void ksu_get_live_policy_legacy(struct policydb **pdb, struct sidtab **sidtab);
#endif

// clang-format off
// WARN: ifdef hell

// ngki compat
// commit https://github.com/torvalds/linux/commit/c1a85a00ea66cb6f0bd0f14e47c28c2b0999799f
#ifdef CAP_OPT_NOAUDIT
#define KSU_COMPAT_CAP_CAPABLE_NEW_PROTO_TYPE
#else
#define CAP_OPT_NOAUDIT SECURITY_CAP_NOAUDIT
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 6, 0) ||                                                                   \
    (LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_USE_SELINUX_STATE))
    static int (*security_validate_transition_fn)(u32 oldsid, u32 newsid, u32 tasksid, u16 tclass) = NULL;
#else
    static int (*security_validate_transition_fn)(struct selinux_state *state, u32 oldsid, u32 newsid, u32 tasksid,
                                                u16 tclass) = NULL;
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 1, 0) || defined(KSU_COMPAT_CAP_CAPABLE_NEW_PROTO_TYPE)
static int (*cap_capable_fn)(const struct cred *cred, struct user_namespace *targ_ns, int cap,
                             unsigned int opts) = NULL;
#else
static int (*cap_capable_fn)(const struct cred *cred, struct user_namespace *targ_ns, int cap,
                             int audit) = NULL;
#endif

#ifdef CONFIG_AUDIT
static void (*audit_log_n_untrustedstring_fn)(struct audit_buffer *ab, const char *string, size_t len) = NULL;
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 17, 0) || defined(KSU_COMPAT_USE_SELINUX_STATE)
    static void (*security_dump_masked_av_fn)(struct policydb *policydb, struct context *scontext, struct context *tcontext,
                                            u16 tclass, u32 permissions, const char *reason) = NULL;
    static void (*context_struct_compute_av_fn)(struct policydb *policydb, struct context *scontext,
                                                struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                struct extended_perms *xperms) = NULL;
#else
    // mostly 4.14-
    struct sidtab* sidtab_ptr;

    // compat wrapper
    static void (*legacy_security_dump_masked_av_fn)(struct context *scontext, struct context *tcontext,
                                            u16 tclass, u32 permissions, const char *reason) = NULL;
    #if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 3, 0) || defined(KSU_COMPAT_HAS_EXTENDED_PERMS)
        // extended_perms add in 4.3
        static void (*legacy_context_struct_compute_av_fn)(struct context *scontext,
                                                    struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                    struct extended_perms *xperms) = NULL;

        static void ksu_context_struct_compute_av_fn(struct policydb *policydb, struct context *scontext,
                                                    struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                    struct extended_perms *xperms)
        {
            ksu_context_struct_compute_av_fallback(policydb, scontext, tcontext, tclass, avd, xperms);
        }
    #else
        struct extended_perms {
            /* I am a placeholder, I just want to make the compiler happy */   
        }
        static void (*legacy_context_struct_compute_av_fn)(struct context *scontext,
                                                    struct context *tcontext, u16 tclass, struct av_decision *avd) = NULL;

        static void ksu_context_struct_compute_av_fn(struct policydb *policydb, struct context *scontext,
                                                    struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                    struct extended_perms *xperms)
        {
            ksu_context_struct_compute_av_fallback(policydb, scontext, tcontext, tclass, avd, xperms);
        }
    #endif
    static void ksu_security_dump_masked_av(struct policydb *policydb, struct context *scontext, struct context *tcontext,
                                            u16 tclass, u32 permissions, const char *reason)
    {
        if (legacy_security_dump_masked_av_fn) {
            legacy_security_dump_masked_av_fn(scontext, tcontext, tclass, permissions, reason);
        }
    }

    static void (*security_dump_masked_av_fn)(struct policydb *policydb, struct context *scontext, struct context *tcontext,
                                            u16 tclass, u32 permissions, const char *reason) = ksu_security_dump_masked_av;
    static void (*context_struct_compute_av_fn)(struct policydb *policydb, struct context *scontext,
                                                struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                struct extended_perms *xperms) = ksu_context_struct_compute_av_fn;
#endif
// clang-format on

static int security_context_to_sid_live(const char *scontext, u32 scontext_len, u32 *sid);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
static int security_context_to_sid_with_policy(struct selinux_policy *policy, const char *scontext, u32 scontext_len,
                                               u32 *sid, u32 def_sid, gfp_t gfp_flags, u32 *orig_sid_p, int *orig_rc_p);

static int security_sid_to_context_with_policy(struct selinux_policy *policy, u32 sid, char **scontext,
                                               u32 *scontext_len)
{
    struct policydb *policydb;
    struct sidtab *sidtab;

    // removed: if (!selinux_initialized())
    // removed: rcu lock
    policydb = &policy->policydb;
    sidtab = policy->sidtab;

    return ksu_security_sid_to_context(policydb, sidtab, sid, scontext, scontext_len);
}

#endif

static int security_context_to_sid_live_fast(const char *scontext, u32 scontext_len, u32 *sid);

static int security_context_to_sid_backup(const char *scontext, u32 scontext_len, u32 *sid, u32 *live_sid, int *live_rc)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    return security_context_to_sid_with_policy(backup_sepolicy, scontext, scontext_len, sid, SECSID_NULL, GFP_KERNEL,
                                               live_sid, live_rc);
#else
    return ksu_security_context_to_sid(backup_policydb, backup_sidtab, scontext, scontext_len, sid, SECSID_NULL,
                                       GFP_KERNEL, live_sid, live_rc);
#endif
}

static int security_sid_to_context_backup(u32 sid, char **scontext, u32 *scontext_len)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    return security_sid_to_context_with_policy(backup_sepolicy, sid, scontext, scontext_len);
#else
    return ksu_security_sid_to_context(backup_policydb, backup_sidtab, sid, scontext, scontext_len);
#endif
}

static int security_compute_av_user_backup(u32 ssid, bool s_from_backup, u32 tsid, bool t_from_backup, u16 tclass,
                                           struct av_decision *avd)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    return ksu_security_compute_av_user(&backup_sepolicy->policydb, backup_sepolicy->sidtab, ssid, s_from_backup, tsid,
                                        t_from_backup, tclass, avd);
#else
    return ksu_security_compute_av_user(backup_policydb, backup_sidtab, ssid, s_from_backup, tsid, t_from_backup,
                                        tclass, avd);
#endif
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 4, 0) || !defined(KSU_COMPAT_USE_SELINUX_STATE)
#define ksu_security_sid_to_context_compat(...) security_sid_to_context(__VA_ARGS__)
#else
#define ksu_security_sid_to_context_compat(...) security_sid_to_context(&selinux_state, __VA_ARGS__)
#endif

// 6.6+ or 4.14-
// android has backport in 4.14
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 6, 0) ||                                                                   \
    (LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_USE_SELINUX_STATE))
#define ksu_security_bounded_transition_compat(...) security_bounded_transition(__VA_ARGS__)
#define ksu_security_validate_transition_compat(...) security_validate_transition_fn(__VA_ARGS__)
#else
#define ksu_security_bounded_transition_compat(...) security_bounded_transition(&selinux_state, __VA_ARGS__)
#define ksu_security_validate_transition_compat(...) security_validate_transition_fn(&selinux_state, __VA_ARGS__)
#endif

typedef ssize_t (*write_op_fn)(struct file *, char *, size_t);

static write_op_fn *selinux_write_op;

static write_op_fn *context_write, *access_write;
static write_op_fn orig_context_write, orig_access_write;

// clang-format off
    #if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
        struct ksu_lsm_hook selinux_setprocattr_hook =
            KSU_LSM_HOOK_INIT(setprocattr, "selinux_setprocattr", ksu_handle_selinux_setprocattr, 0);
    #endif

    #if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) &&                                                                   \
        (LINUX_VERSION_CODE >= KERNEL_VERSION(4, 2, 0) || defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS))
        static setprocattr_fn ksu_orig_setprocattr;
        uintptr_t selinux_setprocattr_hook_ptr = 0;
    #else
        extern setprocattr_fn ksu_orig_setprocattr;
    #endif
// clang-format on

static ssize_t my_write_context(struct file *file, char *buf, size_t size)
{
    // apply to all app uids
    if (likely(ksu_get_uid_t(current_uid()) < 10000)) {
        return READ_ONCE(orig_context_write)(file, buf, size);
    }
    char *canon = NULL;
    u32 sid = SECSID_NULL, backup_sid = SECSID_NULL, len = 0;
    ssize_t length;
    int live_rc = 0;

    length =
        ksu_avc_has_perm_compat(current_sid(), SECINITSID_SECURITY, SECCLASS_SECURITY, SECURITY__CHECK_CONTEXT, NULL);
    if (length)
        goto out;

    length = security_context_to_sid_live_fast(buf, size, &sid);
    if (length == -EAGAIN) {
        length = security_context_to_sid_backup(buf, size, &backup_sid, &sid, &live_rc);
        if (length)
            goto out;
        if (live_rc)
            length = security_sid_to_context_backup(backup_sid, &canon, &len);
        else
            length = ksu_security_sid_to_context_compat(sid, &canon, &len);
    } else if (length) {
        goto out;
    } else {
        length = ksu_security_sid_to_context_compat(sid, &canon, &len);
    }
    if (length)
        goto out;

    length = -ERANGE;
    if (len > SIMPLE_TRANSACTION_LIMIT) {
        pr_err("SELinux: %s:  context size (%u) exceeds "
               "payload max\n",
               __func__, len);
        goto out;
    }

    memcpy(buf, canon, len);
    length = len;
out:
    kfree(canon);
    return length;
}

static int resolve_access_context_sid(const char *scontext, u32 scontext_len, u32 *sid, bool *from_backup)
{
    int rc;

    *from_backup = false;
    rc = security_context_to_sid_live_fast(scontext, scontext_len, sid);
    if (rc == -EAGAIN) {
        *from_backup = true;
        rc = security_context_to_sid_backup(scontext, scontext_len, sid, NULL, NULL);
    }
    return rc;
}

static ssize_t my_write_access(struct file *file, char *buf, size_t size)
{
    // apply to all app uids
    if (likely(ksu_get_uid_t(current_uid()) < 10000)) {
        return READ_ONCE(orig_access_write)(file, buf, size);
    }
    bool s_from_backup = false, t_from_backup = false;
    char *scon = NULL, *tcon = NULL;
    u32 ssid, tsid, sconlen, tconlen;
    u16 tclass;
    struct av_decision avd;
    ssize_t length;

    length = ksu_avc_has_perm_compat(current_sid(), SECINITSID_SECURITY, SECCLASS_SECURITY, SECURITY__COMPUTE_AV, NULL);
    if (length)
        goto out;

    length = -ENOMEM;
    scon = kzalloc(size + 1, GFP_KERNEL);
    if (!scon)
        goto out;

    length = -ENOMEM;
    tcon = kzalloc(size + 1, GFP_KERNEL);
    if (!tcon)
        goto out;

    length = -EINVAL;
    if (sscanf(buf, "%s %s %hu", scon, tcon, &tclass) != 3)
        goto out;

    sconlen = strlen(scon);
    tconlen = strlen(tcon);

    length = resolve_access_context_sid(scon, sconlen, &ssid, &s_from_backup);
    if (length)
        goto out;

    length = resolve_access_context_sid(tcon, tconlen, &tsid, &t_from_backup);
    if (length)
        goto out;

    length = security_compute_av_user_backup(ssid, s_from_backup, tsid, t_from_backup, tclass, &avd);
    if (length == -ESTALE) {
        length = security_context_to_sid_backup(scon, sconlen, &ssid, NULL, NULL);
        if (length)
            goto out;

        length = security_context_to_sid_backup(tcon, tconlen, &tsid, NULL, NULL);
        if (length)
            goto out;

        length = security_compute_av_user_backup(ssid, true, tsid, true, tclass, &avd);
    }
    if (length)
        goto out;

    // stock reads 1; a loader load_policy may have bumped the backup before we load
    avd.seqno = 1;
    length = scnprintf(buf, SIMPLE_TRANSACTION_LIMIT, "%x %x %x %x %u %x", avd.allowed, 0xffffffff, avd.auditallow,
                       avd.auditdeny, avd.seqno, avd.flags);
out:
    kfree(tcon);
    kfree(scon);
    return length;
}

/*
 * get the security ID of a set of credentials
 */
static inline u32 cred_sid(const struct cred *cred)
{
    const struct ksu_task_security_struct *tsec;

    tsec = selinux_cred(cred);
    return tsec->sid;
}

/*
 * get the objective security ID of a task
 */
static inline u32 task_sid_obj(const struct task_struct *task)
{
    u32 sid;

    rcu_read_lock();
    sid = cred_sid(__task_cred(task));
    rcu_read_unlock();
    return sid;
}

static u32 ptrace_parent_sid(void)
{
    u32 sid = 0;
    struct task_struct *tracer;

    rcu_read_lock();
    tracer = ptrace_parent(current);
    if (tracer)
        sid = task_sid_obj(tracer);
    rcu_read_unlock();

    return sid;
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0) || defined(KSU_COMPAT_SETPROCATTR_USE_NEW_PROTOTYPE)
int __nocfi ksu_handle_selinux_setprocattr(const char *name, void *value, size_t size)
#else
int __nocfi ksu_handle_selinux_setprocattr(struct task_struct *p, char *name, void *value, size_t size)
#endif
{
    if (likely(ksu_get_uid_t(current_uid()) < 10000)) {
        goto call_orig;
    }

    if (strcmp(name, "current")) {
        goto call_orig;
    }

    struct ksu_task_security_struct *tsec;
    struct cred *new;
    u32 mysid = current_sid(), sid = 0, ptsid;
    int error;
    char *str = value;

    error = ksu_avc_has_perm_compat(mysid, mysid, SECCLASS_PROCESS, PROCESS__SETCURRENT, NULL);
    if (error)
        return error;

    /* Obtain a SID for the context, if one was specified. */
    if (size && str[0] && str[0] != '\n') {
        if (str[size - 1] == '\n') {
            str[size - 1] = 0;
            size--;
        }
        error = security_context_to_sid_live(value, size, &sid);
        if (error) {
            return error;
        }
    }

    new = prepare_creds();
    if (!new)
        return -ENOMEM;

    /* Permission checking based on the specified context is
	   performed during the actual operation (execve,
	   open/mkdir/...), when we know the full context of the
	   operation.  See selinux_bprm_creds_for_exec for the execve
	   checks and may_create for the file creation checks. The
	   operation will then fail if the context is not permitted. */
    tsec = selinux_cred(new);
    error = -EINVAL;
    if (sid == 0)
        goto abort_change;

    if (!current_is_single_threaded()) {
        error = ksu_security_bounded_transition_compat(tsec->sid, sid);
        if (error)
            goto abort_change;
    }

    /* Check permissions for the transition. */
    error = ksu_avc_has_perm_compat(tsec->sid, sid, SECCLASS_PROCESS, PROCESS__DYNTRANSITION, NULL);
    if (error)
        goto abort_change;

    /* Check for ptracing, and update the task SID if ok.
        Otherwise, leave SID unchanged and fail. */
    ptsid = ptrace_parent_sid();
    if (ptsid != 0) {
        error = ksu_avc_has_perm_compat(ptsid, sid, SECCLASS_PROCESS, PROCESS__PTRACE, NULL);
        if (error)
            goto abort_change;
    }

    tsec->sid = sid;

    commit_creds(new);
    return size;

abort_change:
    abort_creds(new);
    return error;

call_orig:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
    return ((setprocattr_fn)selinux_setprocattr_hook.original)(name, value, size);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0) || defined(KSU_COMPAT_SETPROCATTR_USE_NEW_PROTOTYPE)
    return ksu_orig_setprocattr(name, value, size);
#else
    return ksu_orig_setprocattr(p, name, value, size);
#endif
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
static struct ksu_lsm_hook selinux_inode_setxattr_hook;
#endif

#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) &&                                                                   \
    (LINUX_VERSION_CODE >= KERNEL_VERSION(4, 2, 0) || defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS))
uintptr_t selinux_setxattr_hook_ptr = 0;
static inode_setxattr_fn ksu_orig_setxattr;
#else
extern inode_setxattr_fn ksu_orig_setxattr;
#endif

static int (*inode_doinit_with_dentry_fn)(struct inode *inode, struct dentry *dentry);
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 11, 0)
static int (*cap_inode_setxattr_fn)(struct dentry *dentry, const char *name, const void *value, size_t size,
                                    int flags) = NULL;
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0) || defined(KSU_COMPAT_USE_6_3_INODE_SETXAATR)
int __nocfi ksu_handle_selinux_inode_setxattr(struct mnt_idmap *idmap, struct dentry *dentry, const char *name,
                                              const void *value, size_t size, int flags)
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0) || defined(KSU_COMPAT_USE_5_12_INODE_SETXAATR)
int __nocfi ksu_handle_selinux_inode_setxattr(struct user_namespace *mnt_userns, struct dentry *dentry,
                                              const char *name, const void *value, size_t size, int flags)
#else
int __nocfi ksu_handle_selinux_inode_setxattr(struct dentry *dentry, const char *name, const void *value, size_t size,
                                              int flags)
#endif
{
    struct inode *inode;
    struct inode_security_struct *isec;
    struct superblock_security_struct *sbsec;
    struct common_audit_data ad;
    u32 sid, newsid;
    int rc;

    if (likely(ksu_get_uid_t(current_uid()) < 10000))
        goto call_orig;

    // Mirror native selinux_inode_setxattr() for non-SELinux xattrs
    if (strcmp(name, XATTR_NAME_SELINUX)) {
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 11, 0)
        if (unlikely(!cap_inode_setxattr_fn))
            goto call_orig;
        rc = cap_inode_setxattr_fn(dentry, name, value, size, flags);
        if (rc)
            return rc;
#endif
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 0, 0) || defined(KSU_HAS_D_INODE)
        inode = d_backing_inode(dentry);
#else
        inode = dentry->d_inode;
#endif
        isec = ksu_selinux_inode(inode);
        if (unlikely(IS_ERR_OR_NULL(isec)))
            return isec ? PTR_ERR(isec) : -EINVAL;
        // Match __inode_security_revalidate: keep old label if reload fails
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 5, 0) || defined(KSU_COMPAT_HAS_ISEC_LABEL_INITIALIZED)
        if (READ_ONCE(isec->initialized) != LABEL_INITIALIZED)
#else
        if (!isec->initialized)
#endif
            inode_doinit_with_dentry_fn(inode, dentry);

        ad.type = LSM_AUDIT_DATA_DENTRY;
        ad.u.dentry = dentry;
        return ksu_avc_has_perm_compat(current_sid(), isec->sid, isec->sclass, FILE__SETATTR, &ad);
    }

    // Keep native force parsing for callers with CAP_MAC_ADMIN
    if (!cap_capable_fn || !cap_capable_fn(current_cred(), &init_user_ns, CAP_MAC_ADMIN, CAP_OPT_NOAUDIT))
        goto call_orig;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 0, 0) || defined(KSU_HAS_D_INODE)
    inode = d_backing_inode(dentry);
#else
    inode = dentry->d_inode;
#endif
    sbsec = ksu_selinux_superblock(inode->i_sb);
#ifdef SBLABEL_MNT
    if (!(sbsec->flags & SBLABEL_MNT))
#else
    if (!(sbsec->flags & SE_SBLABELSUPP))
#endif
        return -EOPNOTSUPP;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0) || defined(KSU_COMPAT_USE_6_3_INODE_SETXAATR)
    if (!inode_owner_or_capable(idmap, inode))
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0) || defined(KSU_COMPAT_USE_5_12_INODE_SETXAATR)
    if (!inode_owner_or_capable(mnt_userns, inode))
#else
    if (!inode_owner_or_capable(inode))
#endif
        return -EPERM;

    isec = ksu_selinux_inode(inode);
    if (IS_ERR(isec))
        return PTR_ERR(isec);
    // Match backing_inode_security: keep old label if reload fails
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 5, 0) || defined(KSU_COMPAT_HAS_ISEC_LABEL_INITIALIZED)
    if (READ_ONCE(isec->initialized) != LABEL_INITIALIZED)
#else
    if (!isec->initialized)
#endif
        inode_doinit_with_dentry_fn(inode, dentry);

    sid = current_sid();
    ad.type = LSM_AUDIT_DATA_DENTRY;
    ad.u.dentry = dentry;
    rc = ksu_avc_has_perm_compat(sid, isec->sid, isec->sclass, FILE__RELABELFROM, &ad);
    if (rc)
        return rc;

    // Keep context parsing after native relabelfrom check
    rc = security_context_to_sid_live(value, size, &newsid);

#ifdef CONFIG_AUDIT
    if (rc == -EINVAL) {
        struct audit_buffer *ab;
        size_t audit_size = value ? size : 0;

        if (!audit_log_n_untrustedstring_fn)
            goto call_orig;

        // Strip only final NUL so embedded NUL bytes remain in audit log
        if (audit_size && ((const char *)value)[audit_size - 1] == '\0')
            audit_size--;
        ab = audit_log_start(audit_context(), GFP_ATOMIC, AUDIT_SELINUX_ERR);
        if (ab) {
            audit_log_format(ab, "op=setxattr invalid_context=");
            audit_log_n_untrustedstring_fn(ab, value, audit_size);
            audit_log_end(ab);
        }
    }
#endif
    if (rc)
        return rc;

    rc = ksu_avc_has_perm_compat(sid, newsid, isec->sclass, FILE__RELABELTO, &ad);
    if (rc)
        return rc;
    if (!security_validate_transition_fn)
        goto call_orig;
    rc = ksu_security_validate_transition_compat(isec->sid, newsid, sid, isec->sclass);
    if (rc)
        return rc;
    return ksu_avc_has_perm_compat(newsid, sbsec->sid, SECCLASS_FILESYSTEM, FILESYSTEM__ASSOCIATE, &ad);

call_orig:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0) || defined(KSU_COMPAT_USE_6_3_INODE_SETXAATR)
    return ((inode_setxattr_fn)selinux_inode_setxattr_hook.original)(idmap, dentry, name, value, size, flags);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0) || defined(KSU_COMPAT_USE_5_12_INODE_SETXAATR)
    return ((inode_setxattr_fn)selinux_inode_setxattr_hook.original)(mnt_userns, dentry, name, value, size, flags);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
    return ((inode_setxattr_fn)selinux_inode_setxattr_hook.original)(dentry, name, value, size, flags);
#else
    return ksu_orig_setxattr(dentry, name, value, size, flags);
#endif
#undef ksu_call_orig_setxattr
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
static struct ksu_lsm_hook selinux_inode_setxattr_hook =
    KSU_LSM_HOOK_INIT(inode_setxattr, "selinux_inode_setxattr", ksu_handle_selinux_inode_setxattr, 0);
#endif

static int selinux_hide_init_setxattr()
{
    int ret;

    ret = ksu_selinux_superblock_init();
    if (ret)
        return ret;

#ifdef CONFIG_KALLSYMS_ALL
    inode_doinit_with_dentry_fn = ksu_resolve_symbol_for_functable_hook("inode_doinit_with_dentry");
    if (!inode_doinit_with_dentry_fn)
        return -ENOENT;

#else
    extern int inode_doinit_with_dentry(struct inode * inode, struct dentry * opt_dentry);

    inode_doinit_with_dentry_fn = &inode_doinit_with_dentry;
#endif

#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 11, 0)
#ifdef CONFIG_KALLSYMS_ALL
    cap_inode_setxattr_fn = (typeof(cap_inode_setxattr_fn))find_kernel_symbol_exact("cap_inode_setxattr");
#else
    extern int cap_inode_setxattr(struct dentry *dentry, const char *name, const void *value, size_t size,
                                  int flags);

    cap_inode_setxattr_fn = &cap_inode_setxattr;
#endif
#endif
    return 0;
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 6, 0) || defined(KSU_COMPAT_HAS_SIDTAB_HASH_STATS)
// https://github.com/torvalds/linux/commit/749153636643aaa793f14e84e864fdaf5ed0620d
// clang-format off
#define ksu_level_datum_level(lev)                                                                                     \
    _Generic((lev)->level, struct mls_level *: (lev)->level, struct mls_level: &(lev)->level)
// clang-format on

static bool sidtab_entry_visible_in_backup_slow(struct policydb *live_db, struct policydb *backup_db,
                                                const struct context *ctx)
{
    struct user_datum *usr;
    struct role_datum *role;
    struct type_datum *typ;
    struct context backup_ctx;
    const char *name;

    if (live_db->mls_enabled != backup_db->mls_enabled)
        return false;
    if (!ctx->user || ctx->user > live_db->p_users.nprim || !ctx->role || ctx->role > live_db->p_roles.nprim ||
        !ctx->type || ctx->type > live_db->p_types.nprim)
        return false;

    name = sym_name(live_db, SYM_TYPES, ctx->type - 1);
    if (!name)
        return false;
    typ = symtab_search(&backup_db->p_types, name);
    if (!typ || typ->attribute)
        return false;
    name = sym_name(live_db, SYM_ROLES, ctx->role - 1);
    if (!name)
        return false;
    role = symtab_search(&backup_db->p_roles, name);
    if (!role)
        return false;
    name = sym_name(live_db, SYM_USERS, ctx->user - 1);
    if (!name)
        return false;
    usr = symtab_search(&backup_db->p_users, name);
    if (!usr)
        return false;

    backup_ctx = *ctx;
    backup_ctx.user = usr->value;
    backup_ctx.role = role->value;
    backup_ctx.type = typ->value;
    if (backup_db->mls_enabled) {
        int l;

        for (l = 0; l < 2; l++) {
            const struct mls_level *lev_mls;
            struct level_datum *lev;
            u32 sens = ctx->range.level[l].sens;

            if (!sens || sens > live_db->p_levels.nprim)
                return false;
            name = sym_name(live_db, SYM_LEVELS, sens - 1);
            if (!name)
                return false;
            lev = symtab_search(&backup_db->p_levels, name);
            if (!lev)
                return false;
            lev_mls = ksu_level_datum_level(lev);
            if (!lev_mls || !lev_mls->sens || lev_mls->sens > backup_db->p_levels.nprim ||
                !sym_name(backup_db, SYM_LEVELS, lev_mls->sens - 1))
                return false;
            backup_ctx.range.level[l].sens = lev_mls->sens;
        }
    }
    return policydb_context_isvalid(backup_db, &backup_ctx) != 0;
}

// https://cs.android.com/android/_/android/kernel/common/+/66f8e2f03c02e812002f8e9e465681cc62edda5b
static int security_sidtab_hash_stats_filtered(struct policydb *backup_db, char *page)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    struct selinux_policy *policy;
#endif
    struct policydb *live_db;
    u32 generation;
    struct sidtab *sidtab;
    typeof(((struct sidtab_node_leaf *)0)->entries[0]) *entry;
    u32 orig_users, orig_roles, orig_types;
    bool fast_type_mark;
    unsigned int i;
    unsigned int cur_bucket = 0;
    int chain_len = 0;
    int slots_used = 0;
    int entries = 0;
    int max_chain_len = 0;

    rcu_read_lock();
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    policy = rcu_dereference(selinux_state.policy);
    if (unlikely(!policy || !policy->sidtab)) {
        rcu_read_unlock();
        return -EINVAL;
    }

    live_db = &policy->policydb;
    sidtab = policy->sidtab;
    generation = policy->latest_granting;
#else
    ksu_lock_sepolicy_legacy();
    ksu_get_live_policy_legacy(&live_db, &sidtab);
    generation = ksu_get_legacy_policy_generation();
#endif
    orig_users = backup_db->p_users.nprim;
    orig_roles = backup_db->p_roles.nprim;
    orig_types = backup_db->p_types.nprim;
    fast_type_mark =
        orig_types && orig_types <= live_db->p_types.nprim && ksu_type_is_original(live_db, generation, 1) > 0 &&
        ksu_user_is_original(live_db, generation, 1) > 0 && ksu_role_is_original(live_db, generation, 1) > 0;

    hash_for_each_rcu (sidtab->context_to_sid, i, entry, list) {
        const struct context *ctx = &entry->context;

        if (unlikely(ctx->len))
            continue;
        if (likely(fast_type_mark)) {
            if (!ctx->type || ctx->type > orig_types || !ctx->user || ctx->user > orig_users || !ctx->role ||
                ctx->role > orig_roles)
                continue;
        } else if (!sidtab_entry_visible_in_backup_slow(live_db, backup_db, ctx)) {
            continue;
        }
        entries++;
        if (i == cur_bucket) {
            chain_len++;
            if (chain_len == 1)
                slots_used++;
        } else {
            cur_bucket = i;
            if (chain_len > max_chain_len)
                max_chain_len = chain_len;
            chain_len = 0;
        }
    }
#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    ksu_unlock_sepolicy_legacy();
#endif
    rcu_read_unlock();

    if (chain_len > max_chain_len)
        max_chain_len = chain_len;

    return scnprintf(page, PAGE_SIZE,
                     "entries: %d\nbuckets used: %d/%d\n"
                     "longest chain: %d\n",
                     entries, slots_used, SIDTAB_HASH_BUCKETS, max_chain_len);
}

typedef typeof(((struct file_operations *)0)->read) sel_read_sidtab_hash_stats_fn;
static sel_read_sidtab_hash_stats_fn orig_sel_read_sidtab_hash_stats, *sel_read_sidtab_hash_stats_slot;

static ssize_t my_sel_read_sidtab_hash_stats(struct file *filp, char __user *buf, size_t count, loff_t *ppos)
{
    sel_read_sidtab_hash_stats_fn orig_read = READ_ONCE(orig_sel_read_sidtab_hash_stats);
    struct policydb *backup_db;
    char *page;
    ssize_t length;

    if (unlikely(!orig_read))
        return -EINVAL;

    if (likely(ksu_get_uid_t(current_uid()) < 10000) || !READ_ONCE(ksu_selinux_hide_enabled))
        return orig_read(filp, buf, count, ppos);

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    struct selinux_policy *backup = READ_ONCE(backup_sepolicy);
    backup_db = backup ? &backup->policydb : NULL;
#else
    backup_db = READ_ONCE(backup_policydb);
#endif
    if (unlikely(!backup_db))
        return orig_read(filp, buf, count, ppos);

    page = (char *)__get_free_page(GFP_KERNEL);
    if (!page)
        return -ENOMEM;

    length = security_sidtab_hash_stats_filtered(backup_db, page);
    if (length >= 0)
        length = simple_read_from_buffer(buf, count, ppos, page, length);
    free_page((unsigned long)page);

    return length;
}

#endif

typedef int (*sel_open_handle_status_fn)(struct inode *inode, struct file *filp);
static sel_open_handle_status_fn orig_sel_open_handle_status, *sel_open_handle_status_slot;
static int my_sel_open_handle_status(struct inode *inode, struct file *filp)
{
    int ret = READ_ONCE(orig_sel_open_handle_status)(inode, filp);
    if (ret)
        return ret;

    if (likely(ksu_get_uid_t(current_uid()) >= 10000 && ksu_selinux_hide_enabled)) {
        void *data = fake_status;
        if (data) {
            filp->private_data = data;
            return 0;
        }
    }

#ifdef KSU_COMPAT_USE_STATIC_KEY
    if (static_branch_unlikely(&fake_status_initialize_key) && !fake_status) {
        initialize_fake_status();
    }
#else
    if (!fake_status_initialize_key && !fake_status) {
        initialize_fake_status();
    }
#endif
    return 0;
}

static int hook_selinux_write(write_op_fn *slot, write_op_fn *orig, write_op_fn fn)
{
    if (*slot == fn)
        return 0;

    bool saved_orig = !READ_ONCE(*orig);
    if (saved_orig)
        WRITE_ONCE(*orig, *slot);
    int ret = ksu_patch_text(slot, &fn, sizeof(fn), KSU_PATCH_TEXT_FLUSH_DCACHE);
    if (ret && saved_orig)
        WRITE_ONCE(*orig, NULL);
    return ret;
}

static void hook_selinux_status_open()
{
    if (sel_open_handle_status_slot && *sel_open_handle_status_slot == my_sel_open_handle_status)
        return;
    if (!sel_open_handle_status_slot) {
#ifdef CONFIG_KALLSYMS_ALL
        struct file_operations *ops = (struct file_operations *)find_kernel_symbol_exact("sel_handle_status_ops");
#else
        extern struct file_operations sel_handle_status_ops;
        struct file_operations *ops = &sel_handle_status_ops;
#endif
        if (!ops) {
            pr_err("selinux_hide: sel_handle_status_ops not found, fake status will not work\n");
            return;
        }
        sel_open_handle_status_slot = &ops->open;
    }
    sel_open_handle_status_fn new_fn = my_sel_open_handle_status;
    bool saved_orig = !READ_ONCE(orig_sel_open_handle_status);
    if (saved_orig)
        WRITE_ONCE(orig_sel_open_handle_status, *sel_open_handle_status_slot);
    int ret = ksu_patch_text(sel_open_handle_status_slot, &new_fn, sizeof(new_fn), KSU_PATCH_TEXT_FLUSH_DCACHE);
    if (ret) {
        pr_err("selinux_hide: init: patch_text sel_open_handle_status err: %d\n", ret);
        sel_open_handle_status_slot = NULL;
        if (saved_orig)
            WRITE_ONCE(orig_sel_open_handle_status, NULL);
    }
}

#if LINUX_VERSION_CODE < KERNEL_VERSION(4, 2, 0) && !defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS)
extern int ksu_unregister_setprocattr_lsm_hook(void *data);
extern int ksu_unregister_setxattr_lsm_hook(void *data);
#endif

static void ksu_selinux_hide_unhook()
{
    int ret;
    // Keep originals for callbacks already dispatched or left installed after a failed restore
    if (context_write && *context_write == my_write_context) {
        ret =
            ksu_patch_text(context_write, &orig_context_write, sizeof(orig_context_write), KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: exit: patch_text context_write err: %d\n", ret);
        }
    }
    if (access_write && *access_write == my_write_access) {
        ret = ksu_patch_text(access_write, &orig_access_write, sizeof(orig_access_write), KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: exit: patch_text access_write err: %d\n", ret);
        }
    }
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 6, 0) || defined(KSU_COMPAT_HAS_SIDTAB_HASH_STATS)
    if (sel_read_sidtab_hash_stats_slot && READ_ONCE(orig_sel_read_sidtab_hash_stats) &&
        *sel_read_sidtab_hash_stats_slot == my_sel_read_sidtab_hash_stats) {
        sel_read_sidtab_hash_stats_fn orig_read = READ_ONCE(orig_sel_read_sidtab_hash_stats);

        ret =
            ksu_patch_text(sel_read_sidtab_hash_stats_slot, &orig_read, sizeof(orig_read), KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: exit: patch_text sel_read_sidtab_hash_stats err: %d\n", ret);
        }
    }
#endif
    if (sel_open_handle_status_slot && *sel_open_handle_status_slot == my_sel_open_handle_status) {
        ret = ksu_patch_text(sel_open_handle_status_slot, &orig_sel_open_handle_status,
                             sizeof(orig_sel_open_handle_status), KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: exit: patch_text sel_open_handle_status err: %d\n", ret);
        }
    }
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
    ksu_lsm_unhook(&selinux_setprocattr_hook);
    ksu_lsm_unhook(&selinux_inode_setxattr_hook);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(4, 2, 0) || defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS)
    if (ksu_orig_setprocattr) {
        ret = ksu_patch_text((void *)selinux_setprocattr_hook_ptr, &ksu_orig_setprocattr, sizeof(ksu_orig_setprocattr),
                             KSU_PATCH_TEXT_FLUSH_DCACHE);
        ksu_orig_setprocattr = NULL;
        if (ret) {
            pr_err("selinux_hide: exit: patch_text setprocattr err: %d\n", ret);
        }
    }

    if (ksu_orig_setxattr) {
        ret = ksu_patch_text((void *)selinux_setxattr_hook_ptr, &ksu_orig_setxattr, sizeof(ksu_orig_setxattr),
                             KSU_PATCH_TEXT_FLUSH_DCACHE);
        ksu_orig_setxattr = NULL;
        if (ret) {
            pr_err("selinux_hide: exit: patch_text setxattr err: %d\n", ret);
        }
    }
#else
    stop_machine(ksu_unregister_setprocattr_lsm_hook, NULL, NULL);
    stop_machine(ksu_unregister_setxattr_lsm_hook, NULL, NULL);
#endif
}

#if LINUX_VERSION_CODE < KERNEL_VERSION(4, 2, 0) && !defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS)
extern int ksu_register_setprocattr_lsm_hook(void *data);
extern int ksu_register_setxattr_lsm_hook(void *data);
#endif

static int ksu_selinux_hide_hook(void)
{
    int ret;

    // clang-format off
#ifdef CONFIG_KALLSYMS_ALL
    #if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 17, 0) || defined(KSU_COMPAT_USE_SELINUX_STATE)
        security_dump_masked_av_fn = ksu_resolve_symbol_for_functable_hook("security_dump_masked_av");
        if (!security_dump_masked_av_fn) {
            pr_warn("security_dump_masked_av not found!\n");
        }
        context_struct_compute_av_fn = ksu_resolve_symbol_for_functable_hook("context_struct_compute_av");
        if (!context_struct_compute_av_fn) {
            pr_warn("context_struct_compute_av not found!\n");
        }
    #else
        legacy_security_dump_masked_av_fn = ksu_resolve_symbol_for_functable_hook("security_dump_masked_av");
        if (!legacy_security_dump_masked_av_fn) {
            pr_warn("security_dump_masked_av not found!\n");
        }
        legacy_context_struct_compute_av_fn = ksu_resolve_symbol_for_functable_hook("context_struct_compute_av");
        if (!legacy_context_struct_compute_av_fn) {
            pr_warn("context_struct_compute_av not found!\n");
        }
    #endif

    #if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_USE_SELINUX_STATE)
        sidtab_ptr = ksu_resolve_symbol_for_functable_hook("sidtab");
        if (!sidtab_ptr) {
            pr_err("sidtab can not find!");
            return -EFAULT;
        }
    #endif
#else
    #if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 17, 0) || defined(KSU_COMPAT_USE_SELINUX_STATE)
        extern void security_dump_masked_av(struct policydb * policydb, struct context * scontext,
                                            struct context * tcontext, u16 tclass, u32 permissions, const char *reason);
        extern void context_struct_compute_av(struct policydb * policydb, struct context * scontext,
                                            struct context * tcontext, u16 tclass, struct av_decision * avd,
                                            struct extended_perms * xperms);

        security_dump_masked_av_fn = &security_dump_masked_av;
        if (!security_dump_masked_av_fn) {
            pr_warn("security_dump_masked_av not found!\n");
        }

        context_struct_compute_av_fn = &context_struct_compute_av;
        if (!context_struct_compute_av_fn) {
            pr_warn("context_struct_compute_av not found!\n");
        }
    #else
        extern void security_dump_masked_av(struct context *scontext, struct context *tcontext,
                                                        u16 tclass, u32 permissions, const char *reason);
        #if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 3, 0) || defined(KSU_COMPAT_HAS_EXTENDED_PERMS)
        extern void context_struct_compute_av(struct context *scontext,
                                                struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                struct extended_perms *xperms);
        #else
        extern void context_struct_compute_av(struct context *scontext, 
                                                struct context *tcontext, u16 tclass, struct av_decision *avd);
        #endif

        legacy_security_dump_masked_av_fn = &security_dump_masked_av;
        if (!legacy_security_dump_masked_av_fn) {
            pr_warn("security_dump_masked_av not found!\n");
        }

        legacy_context_struct_compute_av_fn = &context_struct_compute_av;
        if (!legacy_context_struct_compute_av_fn) {
            pr_warn("context_struct_compute_av not found!\n");
        }
    #endif

    #if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_USE_SELINUX_STATE)
        extern struct sidtab sidtab;

        sidtab_ptr = &sidtab;
    #endif
#endif
    // clang-format on

    ret = selinux_hide_init_setxattr();
    if (ret) {
        pr_err("selinux_hide: init: setxattr helpers err: %d\n", ret);
        return ret;
    }

#ifdef CONFIG_KALLSYMS_ALL
    selinux_write_op = (write_op_fn *)find_kernel_symbol_exact("write_op");

    cap_capable_fn = (typeof(cap_capable_fn))find_kernel_symbol_exact("cap_capable");
#ifdef CONFIG_AUDIT
    audit_log_n_untrustedstring_fn =
        (typeof(audit_log_n_untrustedstring_fn))find_kernel_symbol_exact("audit_log_n_untrustedstring");
#endif
    security_validate_transition_fn =
        (typeof(security_validate_transition_fn))find_kernel_symbol_exact("security_validate_transition");
#else
    extern ssize_t (*const write_op[])(struct file *, char *, size_t);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 1, 0) || defined(KSU_COMPAT_CAP_CAPABLE_NEW_PROTO_TYPE)
    // https://github.com/torvalds/linux/commit/c1a85a00ea66cb6f0bd0f14e47c28c2b0999799f
    // 5.1
    extern int cap_capable(const struct cred *cred, struct user_namespace *target_ns, int cap, unsigned int opts);
#else
    extern int cap_capable(const struct cred *cred, struct user_namespace *ns, int cap, int audit);
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 6, 0) ||                                                                   \
    (LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_USE_SELINUX_STATE))
    extern int security_validate_transition(u32 oldsid, u32 newsid, u32 tasksid, u16 tclass);
#else
    extern int security_validate_transition(struct selinux_state * state, u32 oldsid, u32 newsid, u32 tasksid,
                                            u16 tclass);
#endif

    selinux_write_op = (write_op_fn *)&write_op;
    cap_capable_fn = &cap_capable;
    security_validate_transition_fn = &security_validate_transition;

#ifdef CONFIG_AUDIT
    extern void audit_log_n_untrustedstring(struct audit_buffer * ab, const char *string, size_t len);
    audit_log_n_untrustedstring_fn = &audit_log_n_untrustedstring;
#endif
#endif
    if (!cap_capable_fn) {
        pr_warn("cap_capable not found!\n");
    }

#ifdef CONFIG_AUDIT
    if (!audit_log_n_untrustedstring_fn) {
        pr_warn("audit_log_n_untrustedstring not found!\n");
    }
#endif

    if (!security_validate_transition_fn) {
        pr_warn("security_validate_transition not found!\n");
    }

    if (!selinux_write_op) {
        pr_err("selinux_hide: no write_op found!\n");
        return -ENOSYS;
    }

    context_write = &selinux_write_op[SEL_CONTEXT];
    pr_info("selinux_hide: context_write: 0x%lx [%pSb]\n", (unsigned long)*context_write, *context_write);
    // Keep backup once hooks may run, including failed enable attempts
    ksu_selinux_hide_keep_backup = true;
    ret = hook_selinux_write(context_write, &orig_context_write, my_write_context);
    if (ret) {
        pr_err("selinux_hide: init: patch_text context_write err: %d\n", ret);
        goto unhook;
    }

    access_write = &selinux_write_op[SEL_ACCESS];
    pr_info("selinux_hide: access_write: 0x%lx [%pSb]\n", (unsigned long)*access_write, *access_write);
    ret = hook_selinux_write(access_write, &orig_access_write, my_write_access);
    if (ret) {
        pr_err("selinux_hide: init: patch_text access_write err: %d\n", ret);
        goto unhook;
    }

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 6, 0) || defined(KSU_COMPAT_HAS_SIDTAB_HASH_STATS)
    if (!sel_read_sidtab_hash_stats_slot) {
#ifdef CONFIG_KALLSYMS_ALL
        const struct file_operations *stats_ops =
            (const struct file_operations *)find_kernel_symbol_exact("sel_sidtab_hash_stats_ops");
#else
        extern const struct file_operations sel_sidtab_hash_stats_ops;
        const struct file_operations *stats_ops = &sel_sidtab_hash_stats_ops;
#endif
        if (stats_ops && stats_ops->read)
            sel_read_sidtab_hash_stats_slot = (sel_read_sidtab_hash_stats_fn *)&stats_ops->read;
        else
            pr_warn("selinux_hide: sel_sidtab_hash_stats_ops not found\n");
    }
    if (sel_read_sidtab_hash_stats_slot && *sel_read_sidtab_hash_stats_slot != my_sel_read_sidtab_hash_stats) {
        sel_read_sidtab_hash_stats_fn my_read = my_sel_read_sidtab_hash_stats;
        bool saved_orig = false;

        if (!READ_ONCE(orig_sel_read_sidtab_hash_stats)) {
            WRITE_ONCE(orig_sel_read_sidtab_hash_stats, *sel_read_sidtab_hash_stats_slot);
            saved_orig = true;
        }
        ret = ksu_patch_text(sel_read_sidtab_hash_stats_slot, &my_read, sizeof(my_read), KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: init: patch_text sel_read_sidtab_hash_stats err: %d\n", ret);
            if (saved_orig)
                WRITE_ONCE(orig_sel_read_sidtab_hash_stats, NULL);
            goto unhook;
        }
    }

#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
    ret = ksu_lsm_hook(&selinux_setprocattr_hook);
    if (ret) {
        pr_err("selinux_hide: init: selinux_setprocattr_hook err: %d\n", ret);
        goto unhook;
    }

    ret = ksu_lsm_hook(&selinux_inode_setxattr_hook);
    if (ret) {
        pr_err("selinux_hide: init: selinux_inode_setxattr_hook err: %d\n", ret);
        goto unhook;
    }
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(4, 2, 0) || defined(KSU_COMPAT_HAS_LIST_OF_LSM_HOOKS)
    struct security_hook_list *hp;

    // https://github.com/torvalds/linux/commit/df0ce17331e2501dbffc060041dfc6c5f85227b5
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 17, 0) || defined(KSU_COMPAT_HLIST_FOR_SECURITY_HOOK_LIST)
#define ksu_for_each_lsm_entry hlist_for_each_entry
#else
#define ksu_for_each_lsm_entry list_for_each_entry
#endif

    ksu_for_each_lsm_entry(hp, &security_hook_heads.setprocattr, list)
    {
        // https://github.com/torvalds/linux/commit/d69dece5f5b6bc7a5e39d2b6136ddc69469331fe
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0) || defined(KSU_COMPAT_REQUIRE_PROVIDE_LSM_NAME)
        // when we are in 4.11+, we can ensure we are control "selinux" LSM by that
        if (strcmp("selinux", hp->lsm))
            continue;
#endif // #if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0)
        selinux_setprocattr_hook_ptr = (unsigned long)&hp->hook.setprocattr;
        ksu_orig_setprocattr = hp->hook.setprocattr;
        setprocattr_fn my_setprocattr = ksu_handle_selinux_setprocattr;
        ret =
            ksu_patch_text(&hp->hook.setprocattr, &my_setprocattr, sizeof(my_setprocattr), KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: init: patch_text selinux setprocattr err: %d\n", ret);
            goto unhook;
        }
        break;
    }
    if (!ksu_orig_setprocattr) {
        ret = -ENOENT;
        goto unhook;
    }

    ksu_for_each_lsm_entry(hp, &security_hook_heads.inode_setxattr, list)
    {
        // https://github.com/torvalds/linux/commit/d69dece5f5b6bc7a5e39d2b6136ddc69469331fe
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0) || defined(KSU_COMPAT_REQUIRE_PROVIDE_LSM_NAME)
        // when we are in 4.11+, we can ensure we are control "selinux" LSM by that
        if (strcmp("selinux", hp->lsm))
            continue;
#endif // #if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0)
        selinux_setxattr_hook_ptr = (unsigned long)&hp->hook.inode_setxattr;
        ksu_orig_setxattr = hp->hook.inode_setxattr;
        inode_setxattr_fn my_inode_setxattr = ksu_handle_selinux_inode_setxattr;
        ret = ksu_patch_text(&hp->hook.inode_setxattr, &my_inode_setxattr, sizeof(my_inode_setxattr),
                             KSU_PATCH_TEXT_FLUSH_DCACHE);
        if (ret) {
            pr_err("selinux_hide: init: patch_text selinux inode_setxattr err: %d\n", ret);
            goto unhook;
        }
        break;
    }
    if (!ksu_orig_setxattr) {
        ret = -ENOENT;
        goto unhook;
    }

#undef ksu_for_each_lsm_entry
#else
    // for 4.2-, We handle it in lsm_hooks.c

    stop_machine(ksu_register_setprocattr_lsm_hook, NULL, NULL);
    stop_machine(ksu_register_setxattr_lsm_hook, NULL, NULL);
#endif // #if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)

    return 0;

unhook:
    ksu_selinux_hide_unhook();
    return -ENOSYS;
}

static void ksu_selinux_hide_prepare(void)
{
    hook_selinux_status_open();
}

static bool ksu_selinux_hide_backup_in_use(void)
{
    return ksu_selinux_hide_keep_backup;
}

/*
 * Caveat:  Mutates scontext.
 */
static int string_to_context_struct(struct policydb *pol, struct policydb *orig_pol, struct sidtab *sidtabp,
                                    struct sidtab *orig_sidtabp, char *scontext, const char *source, u32 source_len,
                                    struct context *ctx, struct context *orig_ctx, u32 policy_generation, u32 def_sid,
                                    int *orig_rc_p)
{
    struct role_datum *role;
    struct type_datum *typdatum;
    struct user_datum *usrdatum;
    char *scontextp, *p, oldc;
    bool orig_valid = true;
    bool live_valid = true;
    int rc = -EINVAL, orig_rc = -EINVAL;
    int is_original;

    context_init(ctx);
    context_init(orig_ctx);

    // Split fields once and reuse values from the original symbol snapshot.
    scontextp = scontext;

    /* Extract the user. */
    p = scontextp;
    while (*p && *p != ':')
        p++;

    if (*p == 0)
        goto out;

    *p++ = 0;

    usrdatum = symtab_search(&pol->p_users, scontextp);
    // Match native early return for an unknown user
    // Scanning later fields would add time based on their length
    if (!usrdatum)
        goto out;
    ctx->user = usrdatum->value;

    is_original = ksu_user_is_original(orig_pol, policy_generation, usrdatum->value);
    if (is_original < 0)
        usrdatum = symtab_search(&orig_pol->p_users, scontextp);
    if (is_original && usrdatum)
        orig_ctx->user = usrdatum->value;
    else
        orig_valid = false;

    /* Extract role. */
    scontextp = p;
    while (*p && *p != ':')
        p++;

    if (*p == 0)
        goto out;

    *p++ = 0;

    role = symtab_search(&pol->p_roles, scontextp);
    // Match native early return for an unknown role before scanning type
    if (!role)
        goto out;
    ctx->role = role->value;

    is_original = ksu_role_is_original(orig_pol, policy_generation, role->value);
    if (is_original < 0)
        role = symtab_search(&orig_pol->p_roles, scontextp);
    if (is_original && role)
        orig_ctx->role = role->value;
    else
        orig_valid = false;

    /* Extract type. */
    scontextp = p;
    while (*p && *p != ':')
        p++;
    oldc = *p;
    *p++ = 0;

    typdatum = symtab_search(&pol->p_types, scontextp);
    if (!typdatum || typdatum->attribute) {
        live_valid = false;
    } else {
        ctx->type = typdatum->value;
        is_original = ksu_type_is_original(orig_pol, policy_generation, typdatum->value);
        if (is_original < 0)
            typdatum = symtab_search(&orig_pol->p_types, scontextp);
        if (is_original && typdatum && !typdatum->attribute)
            orig_ctx->type = typdatum->value;
        else
            orig_valid = false;
    }

    if (!live_valid)
        goto out;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 20, 0) || defined(KSU_COMPAT_HAS_STRICTER_MLS_CONTEXT_TO_SID)
    rc = mls_context_to_sid(pol, oldc, p, ctx, sidtabp, def_sid);
    if (orig_valid) {
        if (oldc) {
            size_t offset = p - scontext;

            // restore MLS suffix for live policy
            memcpy(p, source + offset, source_len - offset);
            p[source_len - offset] = '\0';
        }
        // validate live context with live policy
        orig_rc = mls_context_to_sid(orig_pol, oldc, p, orig_ctx, orig_sidtabp, def_sid);
        if (!orig_rc && !policydb_context_isvalid(orig_pol, orig_ctx))
            orig_rc = -EINVAL;
    }
#else
    {
        size_t mls_offset = p - scontext;

        rc = mls_context_to_sid(pol, oldc, &p, ctx, sidtabp, def_sid);
        if ((p - scontext) < source_len) {
            rc = -EINVAL;
            goto out;
        }

        if (orig_valid) {
            char *orig_p;

            if (oldc) {
                // restore MLS suffix for live policy
                memcpy(scontext + mls_offset, source + mls_offset, source_len - mls_offset);
                scontext[source_len] = '\0';
            }
            orig_p = scontext + mls_offset;
            orig_rc = mls_context_to_sid(orig_pol, oldc, &orig_p, orig_ctx, orig_sidtabp, def_sid);
            if (!orig_rc && (orig_p - scontext) < source_len)
                orig_rc = -EINVAL;
            if (!orig_rc && !policydb_context_isvalid(orig_pol, orig_ctx))
                orig_rc = -EINVAL;
        }
    }
#endif
    if (!rc && !policydb_context_isvalid(pol, ctx))
        rc = -EINVAL;
out:
    if (rc) {
        context_destroy(ctx);
        // ignore live result if backup fails
        orig_rc = -EINVAL;
    }
    if (rc || orig_rc)
        context_destroy(orig_ctx);
    *orig_rc_p = orig_rc;
    return rc;
}

extern rwlock_t *ksu_policy_rwlock_ptr;

static inline void ksu_lock_sepolicy_legacy(void)
{
#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_HAS_POLICY_MUTEX)
// 4.14 - 5.10
#if defined(KSU_COMPAT_USE_SELINUX_STATE)
    read_lock(&selinux_state.ss->policy_rwlock);
// 4.14-
#else
    read_lock(ksu_policy_rwlock_ptr);
#endif
#endif
}

static inline void ksu_unlock_sepolicy_legacy(void)
{
#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_HAS_POLICY_MUTEX)
// 4.14 - 5.10
#if defined(KSU_COMPAT_USE_SELINUX_STATE)
    read_unlock(&selinux_state.ss->policy_rwlock);
// 4.14-
#else
    read_unlock(ksu_policy_rwlock_ptr);
#endif
#endif
}

#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 10, 0) && !defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
/* The caller holds the legacy policy read lock. */
static void ksu_get_live_policy_legacy(struct policydb **pdb, struct sidtab **sidtab)
{
#if defined(KSU_COMPAT_USE_SELINUX_STATE)
    *pdb = &selinux_state.ss->policydb;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 0, 0) || defined(KSU_COMPAT_SIDTAB_AS_REFERENCE)
    *sidtab = selinux_state.ss->sidtab;
#else
    *sidtab = &selinux_state.ss->sidtab;
#endif
#else
    *pdb = &policydb;
    *sidtab = sidtab_ptr;
#endif
}
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
static int security_context_to_sid_with_policy(struct selinux_policy *policy, const char *scontext, u32 scontext_len,
                                               u32 *sid, u32 def_sid, gfp_t gfp_flags, u32 *orig_sid_p, int *orig_rc_p)
#else
static int ksu_security_context_to_sid(struct policydb *policydb, struct sidtab *sidtab, const char *scontext,
                                       u32 scontext_len, u32 *sid, u32 def_sid, gfp_t gfp_flags, u32 *orig_sid_p,
                                       int *orig_rc_p)
#endif
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    struct selinux_policy *orig_policy;
    struct policydb *policydb;
    struct sidtab *sidtab;
#endif
    struct policydb *orig_policydb;
    struct sidtab *orig_sidtab;
    char *scontext2;
    struct context context, orig_context;
    int rc = 0, orig_rc = -EINVAL;
    u32 orig_sid;
    u32 policy_generation;

    /* An empty security context is never valid. */
    if (!scontext_len)
        return -EINVAL;

    /* Copy the string to allow changes and ensure a NUL terminator */
    scontext2 = kmemdup_nul(scontext, scontext_len, gfp_flags);
    if (!scontext2)
        return -ENOMEM;

    // removed: if (!selinux_initialized())
    *sid = SECSID_NULL;
    if (orig_sid_p)
        *orig_sid_p = SECSID_NULL;

    // removed: if (force)
retry:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    rcu_read_lock();
    policydb = &policy->policydb;
    sidtab = policy->sidtab;
    orig_policy = rcu_dereference(selinux_state.policy);
    orig_policydb = &orig_policy->policydb;
    orig_sidtab = orig_policy->sidtab;
    policy_generation = orig_policy->latest_granting;
#else
    ksu_lock_sepolicy_legacy();
    ksu_get_live_policy_legacy(&orig_policydb, &orig_sidtab);
    policy_generation = ksu_get_legacy_policy_generation();
#endif

    // parse both policies together
    orig_rc = -EINVAL;
    rc = string_to_context_struct(policydb, orig_policydb, sidtab, orig_sidtab, scontext2, scontext, scontext_len,
                                  &context, &orig_context, policy_generation, def_sid, &orig_rc);
    if (rc)
        goto out_unlock;

    // update backup sidtab first
#ifdef KSU_COMPAT_HAS_CONTEXT_ADD_HASH
    rc = context_add_hash(policydb, &context);
    if (!rc)
#endif
        rc = sidtab_context_to_sid(sidtab, &context, sid);
    context_destroy(&context);
    if (rc) {
        if (!orig_rc)
            context_destroy(&orig_context);
        // backup sidtab is not reloaded
        orig_rc = rc;
        goto out_unlock;
    }

    if (orig_rc)
        goto out_unlock;

    // only sync valid contexts
    // sync to live sidtab
#ifdef KSU_COMPAT_HAS_CONTEXT_ADD_HASH
    orig_rc = context_add_hash(orig_policydb, &orig_context);
#endif
    if (!orig_rc)
        orig_rc = sidtab_context_to_sid(orig_sidtab, &orig_context, &orig_sid);
    context_destroy(&orig_context);
    if (!orig_rc && orig_sid_p)
        *orig_sid_p = orig_sid;
    if (orig_rc == -ESTALE) {
        // retry after live policy reload
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
        rcu_read_unlock();
#else
        ksu_unlock_sepolicy_legacy();
#endif
        memcpy(scontext2, scontext, scontext_len);
        scontext2[scontext_len] = '\0';
        goto retry;
    }
out_unlock:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    rcu_read_unlock();
#else
    ksu_unlock_sepolicy_legacy();
#endif
    if (orig_rc_p)
        *orig_rc_p = orig_rc;
    kfree(scontext2);
    return rc;
}

/*
 * Caveat:  Mutates scontext.
 */
static int backup_string_to_context_struct(struct policydb *pol, struct policydb *live_pol, struct sidtab *sidtabp,
                                           char *scontext, u32 scontext_len, struct context *ctx, u32 policy_generation,
                                           u32 def_sid)
{
    struct role_datum *role;
    struct type_datum *typdatum;
    struct user_datum *usrdatum;
    char *scontextp, *p, oldc;
    int rc, is_original;

    context_init(ctx);

    /* Parse the security context. */

    rc = -EINVAL;
    scontextp = scontext;

    /* Extract the user. */
    p = scontextp;
    while (*p && *p != ':')
        p++;

    if (*p == 0)
        goto out;

    *p++ = 0;

    usrdatum = symtab_search(&pol->p_users, scontextp);
    if (!usrdatum)
        goto out;

    is_original = ksu_user_is_original(live_pol, policy_generation, usrdatum->value);
    if (is_original <= 0) {
        rc = is_original ?: -EINVAL;
        goto out;
    }
    ctx->user = usrdatum->value;

    /* Extract role. */
    scontextp = p;
    while (*p && *p != ':')
        p++;

    if (*p == 0)
        goto out;

    *p++ = 0;

    role = symtab_search(&pol->p_roles, scontextp);
    if (!role)
        goto out;
    is_original = ksu_role_is_original(live_pol, policy_generation, role->value);
    if (is_original <= 0) {
        rc = is_original ?: -EINVAL;
        goto out;
    }
    ctx->role = role->value;

    /* Extract type. */
    scontextp = p;
    while (*p && *p != ':')
        p++;
    oldc = *p;
    *p++ = 0;

    // ksu types fail like unknown types
    typdatum = symtab_search(&pol->p_types, scontextp);
    if (!typdatum || typdatum->attribute)
        goto out;

    is_original = ksu_type_is_original(live_pol, policy_generation, typdatum->value);
    if (is_original <= 0) {
        rc = is_original ?: -EINVAL;
        goto out;
    }

    ctx->type = typdatum->value;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 20, 0) || defined(KSU_COMPAT_HAS_STRICTER_MLS_CONTEXT_TO_SID)
    rc = mls_context_to_sid(pol, oldc, p, ctx, sidtabp, def_sid);
#else
    rc = mls_context_to_sid(pol, oldc, &p, ctx, sidtabp, def_sid);
    if ((p - scontext) < scontext_len)
        rc = -EINVAL;
#endif
    if (rc)
        goto out;

    /* Check the validity of the new context. */
    // user, role and original type values are the same in both policies
    rc = -EINVAL;
    if (!policydb_context_isvalid(pol, ctx))
        goto out;
    rc = 0;
out:
    if (rc)
        context_destroy(ctx);
    return rc;
}

// Reuse symbol values when the snapshot matches the live policy, otherwise parse both policies.
static int security_context_to_sid_live_fast(const char *scontext, u32 scontext_len, u32 *sid)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    struct selinux_policy *policy;
#endif
    struct policydb *backup_pol, *live_pol;
    struct sidtab *backup_sidtabp, *live_sidtab;
    struct context context;
    char *scontext2;
    u32 policy_generation;
    int rc;

    /* An empty security context is never valid. */
    if (!scontext_len)
        return -EINVAL;

    /* Copy the string to allow changes and ensure a NUL terminator */
    scontext2 = kmemdup_nul(scontext, scontext_len, GFP_KERNEL);
    if (!scontext2)
        return -ENOMEM;

    *sid = SECSID_NULL;
retry:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    rcu_read_lock();
    policy = rcu_dereference(selinux_state.policy);
    backup_pol = &backup_sepolicy->policydb;
    backup_sidtabp = backup_sepolicy->sidtab;
    live_pol = &policy->policydb;
    live_sidtab = policy->sidtab;
    policy_generation = policy->latest_granting;
#else
    ksu_lock_sepolicy_legacy();
    backup_pol = backup_policydb;
    backup_sidtabp = backup_sidtab;
    ksu_get_live_policy_legacy(&live_pol, &live_sidtab);
    policy_generation = ksu_get_legacy_policy_generation();
#endif
    rc = backup_string_to_context_struct(backup_pol, live_pol, backup_sidtabp, scontext2, scontext_len, &context,
                                         policy_generation, SECSID_NULL);
    if (rc)
        goto out_unlock;

#ifdef KSU_COMPAT_HAS_CONTEXT_ADD_HASH
    rc = context_add_hash(live_pol, &context);
    if (!rc)
#endif
        rc = sidtab_context_to_sid(live_sidtab, &context, sid);
    context_destroy(&context);
    if (rc == -ESTALE) {
        // retry after live policy reload
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
        rcu_read_unlock();
#else
        ksu_unlock_sepolicy_legacy();
#endif
        memcpy(scontext2, scontext, scontext_len);
        scontext2[scontext_len] = '\0';
        goto retry;
    }
out_unlock:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    rcu_read_unlock();
#else
    ksu_unlock_sepolicy_legacy();
#endif
    kfree(scontext2);
    return rc;
}

static int security_context_to_sid_live(const char *scontext, u32 scontext_len, u32 *sid)
{
    u32 backup_sid;
    int rc, live_rc;

    rc = security_context_to_sid_live_fast(scontext, scontext_len, sid);
    if (rc != -EAGAIN)
        return rc;
    rc = security_context_to_sid_backup(scontext, scontext_len, &backup_sid, sid, &live_rc);
    return rc ?: live_rc;
}

/*
 * Write the security context string representation of
 * the context structure `context' into a dynamically
 * allocated string of the correct size.  Set `*scontext'
 * to point to this string and set `*scontext_len' to
 * the length of the string.
 */
static int context_struct_to_string(struct policydb *p, struct context *context, char **scontext, u32 *scontext_len)
{
    char *scontextp;

    if (scontext)
        *scontext = NULL;
    *scontext_len = 0;

    if (context->len) {
        *scontext_len = context->len;
        if (scontext) {
            *scontext = kstrdup(context->str, GFP_ATOMIC);
            if (!(*scontext))
                return -ENOMEM;
        }
        return 0;
    }

    /* Compute the size of the context. */
    *scontext_len += strlen(sym_name(p, SYM_USERS, context->user - 1)) + 1;
    *scontext_len += strlen(sym_name(p, SYM_ROLES, context->role - 1)) + 1;
    *scontext_len += strlen(sym_name(p, SYM_TYPES, context->type - 1)) + 1;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 17, 0) || defined(KSU_COMPAT_USE_SELINUX_STATE)
    *scontext_len += mls_compute_context_len(p, context);
#else
    *scontext_len += mls_compute_context_len(context);
#endif

    if (!scontext)
        return 0;

    /* Allocate space for the context; caller must free this space. */
    scontextp = kmalloc(*scontext_len, GFP_ATOMIC);
    if (!scontextp)
        return -ENOMEM;
    *scontext = scontextp;

    /*
     * Copy the user name, role name and type name into the context.
     */
    scontextp += sprintf(scontextp, "%s:%s:%s", sym_name(p, SYM_USERS, context->user - 1),
                         sym_name(p, SYM_ROLES, context->role - 1), sym_name(p, SYM_TYPES, context->type - 1));

#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 17, 0) || defined(KSU_COMPAT_USE_SELINUX_STATE)
    mls_sid_to_context(p, context, &scontextp);
#else
    mls_sid_to_context(context, &scontextp);
#endif

    *scontextp = 0;

    return 0;
}

static int ksu_security_sid_to_context(struct policydb *policydb, struct sidtab *sidtab, u32 sid, char **scontext,
                                       u32 *scontext_len)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    struct sidtab_entry *entry;
#else
    struct context *context;
#endif
    int rc = 0;

    if (scontext)
        *scontext = NULL;
    *scontext_len = 0;

    // removed: if (!selinux_initialized())
    // removed: rcu lock

    // removed: force
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    entry = sidtab_search_entry(sidtab, sid);
    if (!entry) {
        pr_err("SELinux: %s:  unrecognized SID %d\n", __func__, sid);
        rc = -EINVAL;
        goto out;
    }
    // removed: only_invalid

    // rc = sidtab_entry_to_string(policydb, sidtab, entry, scontext, scontext_len);
    rc = sidtab_sid2str_get(sidtab, entry, scontext, scontext_len);
    if (rc != -ENOENT)
        goto out;

    rc = context_struct_to_string(policydb, &entry->context, scontext, scontext_len);

    if (!rc && scontext)
        sidtab_sid2str_put(sidtab, entry, *scontext, *scontext_len);
#else
    context = sidtab_search(sidtab, sid);
    if (!context) {
        printk(KERN_ERR "SELinux: %s:  unrecognized SID %d\n", __func__, sid);
        rc = -EINVAL;
        goto out;
    }
    rc = context_struct_to_string(policydb, context, scontext, scontext_len);
#endif

out:
    return rc;
}

static void avd_init(struct av_decision *avd)
{
    avd->allowed = 0;
    avd->auditallow = 0;
    avd->auditdeny = 0xffffffff;

    // hardcode 1 to avoid detect for "avdSeqNo"
    // Normal android only set selinux policy once,
    // So there can be simple hardcode to 1
    avd->seqno = 1;
    avd->flags = 0;
}

/*
 * security_boundary_permission - drops violated permissions
 * on boundary constraint.
 */
static void __nocfi type_attribute_bounds_av(struct policydb *policydb, struct context *scontext,
                                             struct context *tcontext, u16 tclass, struct av_decision *avd)
{
    struct context lo_scontext;
    struct context lo_tcontext, *tcontextp = tcontext;
    struct av_decision lo_avd;
    struct type_datum *source;
    struct type_datum *target;
    u32 masked = 0;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 1, 0) || defined(KSU_COMPAT_HAS_MODERN_POLICYDB)
    source = policydb->type_val_to_struct[scontext->type - 1];
#else
    source = flex_array_get_ptr(policydb->type_val_to_struct_array, scontext->type - 1);
#endif
    BUG_ON(!source);

    if (!source->bounds)
        return;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 1, 0) || defined(KSU_COMPAT_HAS_MODERN_POLICYDB)
    target = policydb->type_val_to_struct[tcontext->type - 1];
#else
    target = flex_array_get_ptr(policydb->type_val_to_struct_array, tcontext->type - 1);
#endif
    BUG_ON(!target);

    memset(&lo_avd, 0, sizeof(lo_avd));

    memcpy(&lo_scontext, scontext, sizeof(lo_scontext));
    lo_scontext.type = source->bounds;

    if (target->bounds) {
        memcpy(&lo_tcontext, tcontext, sizeof(lo_tcontext));
        lo_tcontext.type = target->bounds;
        tcontextp = &lo_tcontext;
    }

    if (context_struct_compute_av_fn) {
        context_struct_compute_av_fn(policydb, &lo_scontext, tcontextp, tclass, &lo_avd, NULL);
    } else {
        ksu_context_struct_compute_av_fallback(policydb, &lo_scontext, tcontextp, tclass, &lo_avd, NULL);
    }

    masked = ~lo_avd.allowed & avd->allowed;

    if (likely(!masked))
        return; /* no masked permission */

    /* mask violated permissions */
    avd->allowed &= ~masked;

    /* audit masked permissions */
    if (security_dump_masked_av_fn)
        security_dump_masked_av_fn(policydb, scontext, tcontext, tclass, masked, "bounds");
}

/*
 * Return the boolean value of a constraint expression
 * when it is applied to the specified source and target
 * security contexts.
 *
 * xcontext is a special beast...  It is used by the validatetrans rules
 * only.  For these rules, scontext is the context before the transition,
 * tcontext is the context after the transition, and xcontext is the context
 * of the process performing the transition.  All other callers of
 * constraint_expr_eval should pass in NULL for xcontext.
 */
static int constraint_expr_eval(struct policydb *policydb, struct context *scontext, struct context *tcontext,
                                struct context *xcontext, struct constraint_expr *cexpr)
{
    u32 val1, val2;
    struct context *c;
    struct role_datum *r1, *r2;
    struct mls_level *l1, *l2;
    struct constraint_expr *e;
    int s[CEXPR_MAXDEPTH];
    int sp = -1;

    for (e = cexpr; e; e = e->next) {
        switch (e->expr_type) {
        case CEXPR_NOT:
            BUG_ON(sp < 0);
            s[sp] = !s[sp];
            break;
        case CEXPR_AND:
            BUG_ON(sp < 1);
            sp--;
            s[sp] &= s[sp + 1];
            break;
        case CEXPR_OR:
            BUG_ON(sp < 1);
            sp--;
            s[sp] |= s[sp + 1];
            break;
        case CEXPR_ATTR:
            if (sp == (CEXPR_MAXDEPTH - 1))
                return 0;
            switch (e->attr) {
            case CEXPR_USER:
                val1 = scontext->user;
                val2 = tcontext->user;
                break;
            case CEXPR_TYPE:
                val1 = scontext->type;
                val2 = tcontext->type;
                break;
            case CEXPR_ROLE:
                val1 = scontext->role;
                val2 = tcontext->role;
                r1 = policydb->role_val_to_struct[val1 - 1];
                r2 = policydb->role_val_to_struct[val2 - 1];
                switch (e->op) {
                case CEXPR_DOM:
                    s[++sp] = ebitmap_get_bit(&r1->dominates, val2 - 1);
                    continue;
                case CEXPR_DOMBY:
                    s[++sp] = ebitmap_get_bit(&r2->dominates, val1 - 1);
                    continue;
                case CEXPR_INCOMP:
                    s[++sp] =
                        (!ebitmap_get_bit(&r1->dominates, val2 - 1) && !ebitmap_get_bit(&r2->dominates, val1 - 1));
                    continue;
                default:
                    break;
                }
                break;
            case CEXPR_L1L2:
                l1 = &(scontext->range.level[0]);
                l2 = &(tcontext->range.level[0]);
                goto mls_ops;
            case CEXPR_L1H2:
                l1 = &(scontext->range.level[0]);
                l2 = &(tcontext->range.level[1]);
                goto mls_ops;
            case CEXPR_H1L2:
                l1 = &(scontext->range.level[1]);
                l2 = &(tcontext->range.level[0]);
                goto mls_ops;
            case CEXPR_H1H2:
                l1 = &(scontext->range.level[1]);
                l2 = &(tcontext->range.level[1]);
                goto mls_ops;
            case CEXPR_L1H1:
                l1 = &(scontext->range.level[0]);
                l2 = &(scontext->range.level[1]);
                goto mls_ops;
            case CEXPR_L2H2:
                l1 = &(tcontext->range.level[0]);
                l2 = &(tcontext->range.level[1]);
                goto mls_ops;
            mls_ops:
                switch (e->op) {
                case CEXPR_EQ:
                    s[++sp] = mls_level_eq(l1, l2);
                    continue;
                case CEXPR_NEQ:
                    s[++sp] = !mls_level_eq(l1, l2);
                    continue;
                case CEXPR_DOM:
                    s[++sp] = mls_level_dom(l1, l2);
                    continue;
                case CEXPR_DOMBY:
                    s[++sp] = mls_level_dom(l2, l1);
                    continue;
                case CEXPR_INCOMP:
                    s[++sp] = mls_level_incomp(l2, l1);
                    continue;
                default:
                    BUG();
                    return 0;
                }
                break;
            default:
                BUG();
                return 0;
            }

            switch (e->op) {
            case CEXPR_EQ:
                s[++sp] = (val1 == val2);
                break;
            case CEXPR_NEQ:
                s[++sp] = (val1 != val2);
                break;
            default:
                BUG();
                return 0;
            }
            break;
        case CEXPR_NAMES:
            if (sp == (CEXPR_MAXDEPTH - 1))
                return 0;
            c = scontext;
            if (e->attr & CEXPR_TARGET)
                c = tcontext;
            else if (e->attr & CEXPR_XTARGET) {
                c = xcontext;
                if (!c) {
                    BUG();
                    return 0;
                }
            }
            if (e->attr & CEXPR_USER)
                val1 = c->user;
            else if (e->attr & CEXPR_ROLE)
                val1 = c->role;
            else if (e->attr & CEXPR_TYPE)
                val1 = c->type;
            else {
                BUG();
                return 0;
            }

            switch (e->op) {
            case CEXPR_EQ:
                s[++sp] = ebitmap_get_bit(&e->names, val1 - 1);
                break;
            case CEXPR_NEQ:
                s[++sp] = !ebitmap_get_bit(&e->names, val1 - 1);
                break;
            default:
                BUG();
                return 0;
            }
            break;
        default:
            BUG();
            return 0;
        }
    }

    BUG_ON(sp != 0);
    return s[0];
}

/*
 * Compute access vectors and extended permissions based on a context
 * structure pair for the permissions in a particular class.
 */
static void ksu_context_struct_compute_av_fallback(struct policydb *policydb, struct context *scontext,
                                                   struct context *tcontext, u16 tclass, struct av_decision *avd,
                                                   struct extended_perms *xperms)
{
    struct constraint_node *constraint;
    struct role_allow *ra;
    struct avtab_key avkey;
    struct avtab_node *node;
    struct class_datum *tclass_datum;
    struct ebitmap *sattr, *tattr;
    struct ebitmap_node *snode, *tnode;
    unsigned int i, j;

    avd->allowed = 0;
    avd->auditallow = 0;
    avd->auditdeny = 0xffffffff;
    if (xperms) {
        memset(&xperms->drivers, 0, sizeof(xperms->drivers));
        xperms->len = 0;
    }

    if (unlikely(!tclass || tclass > policydb->p_classes.nprim)) {
        pr_warn_ratelimited("SELinux:  Invalid class %u\n", tclass);
        return;
    }

    tclass_datum = policydb->class_val_to_struct[tclass - 1];

    /*
     * If a specific type enforcement rule was defined for
     * this permission check, then use it.
     */
    avkey.target_class = tclass;
    avkey.specified = AVTAB_AV | AVTAB_XPERMS;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 1, 0) ||                                                                   \
    (defined(KSU_COMPAT_HAS_MODERN_POLICYDB) && !defined(KSU_COMPAT_TYPE_ATTR_MAP_ARRAY_NOT_FOUND))
    sattr = &policydb->type_attr_map_array[scontext->type - 1];
    tattr = &policydb->type_attr_map_array[tcontext->type - 1];
#elif defined(KSU_COMPAT_TYPE_ATTR_MAP_ARRAY_NOT_FOUND)
    // huawei! why rename??!
    sattr = &policydb->type_attr_map[scontext->type - 1];
    tattr = &policydb->type_attr_map[tcontext->type - 1];
#else
    sattr = flex_array_get(policydb->type_attr_map_array, scontext->type - 1);
    BUG_ON(!sattr);
    tattr = flex_array_get(policydb->type_attr_map_array, tcontext->type - 1);
    BUG_ON(!tattr);
#endif
    ebitmap_for_each_positive_bit(sattr, snode, i)
    {
        ebitmap_for_each_positive_bit(tattr, tnode, j)
        {
            avkey.source_type = i + 1;
            avkey.target_type = j + 1;
            for (node = avtab_search_node(&policydb->te_avtab, &avkey); node;
                 node = avtab_search_node_next(node, avkey.specified)) {
                if (node->key.specified == AVTAB_ALLOWED)
                    avd->allowed |= node->datum.u.data;
                else if (node->key.specified == AVTAB_AUDITALLOW)
                    avd->auditallow |= node->datum.u.data;
                else if (node->key.specified == AVTAB_AUDITDENY)
                    avd->auditdeny &= node->datum.u.data;
                else if (xperms && (node->key.specified & AVTAB_XPERMS))
                    services_compute_xperms_drivers(xperms, node);
            }

            /* Check conditional av table for additional permissions */
            cond_compute_av(&policydb->te_cond_avtab, &avkey, avd, xperms);
        }
    }

    /*
     * Remove any permissions prohibited by a constraint (this includes
     * the MLS policy).
     */
    constraint = tclass_datum->constraints;
    while (constraint) {
        if ((constraint->permissions & (avd->allowed)) &&
            !constraint_expr_eval(policydb, scontext, tcontext, NULL, constraint->expr)) {
            avd->allowed &= ~(constraint->permissions);
        }
        constraint = constraint->next;
    }

    /*
     * If checking process transition permission and the
     * role is changing, then check the (current_role, new_role)
     * pair.
     */
    if (tclass == policydb->process_class && (avd->allowed & policydb->process_trans_perms) &&
        scontext->role != tcontext->role) {
        for (ra = policydb->role_allow; ra; ra = ra->next) {
            if (scontext->role == ra->role && tcontext->role == ra->new_role)
                break;
        }
        if (!ra)
            avd->allowed &= ~policydb->process_trans_perms;
    }

    /*
     * If the given source and target types have boundary
     * constraint, lazy checks have to mask any violated
     * permission and notice it to userspace via audit.
     */
    type_attribute_bounds_av(policydb, scontext, tcontext, tclass, avd);
}

static bool live_context_matches_backup(struct policydb *live_db, u32 generation, struct policydb *policydb,
                                        const struct context *ctx)
{
    if (!live_db || !ctx || ctx->len)
        return false;
    if (ksu_type_is_original(live_db, generation, ctx->type) <= 0)
        return false;
    if (!ctx->type || ctx->type > policydb->p_types.nprim)
        return false;
    return ctx->user && ctx->user <= policydb->p_users.nprim && ctx->role && ctx->role <= policydb->p_roles.nprim &&
           ksu_user_is_original(live_db, generation, ctx->user) > 0 &&
           ksu_role_is_original(live_db, generation, ctx->role) > 0;
}

static int __nocfi ksu_security_compute_av_user(struct policydb *policydb, struct sidtab *sidtab, u32 ssid,
                                                bool s_from_backup, u32 tsid, bool t_from_backup, u16 tclass,
                                                struct av_decision *avd)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    struct selinux_policy *live_policy;
#endif
    struct policydb *live_db = NULL;
    struct sidtab *live_sidtab = NULL, *s_sidtab, *t_sidtab;
    struct context *scontext = NULL, *tcontext = NULL;
    u32 generation = 0;
    int rc = 0;

    avd_init(avd);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    rcu_read_lock();
    live_policy = rcu_dereference(selinux_state.policy);
    if (live_policy) {
        live_db = &live_policy->policydb;
        live_sidtab = live_policy->sidtab;
        generation = live_policy->latest_granting;
    }
#else
    ksu_lock_sepolicy_legacy();
    ksu_get_live_policy_legacy(&live_db, &live_sidtab);
    generation = ksu_get_legacy_policy_generation();
#endif
    s_sidtab = s_from_backup ? sidtab : live_sidtab;
    t_sidtab = t_from_backup ? sidtab : live_sidtab;

    if (s_sidtab)
        scontext = sidtab_search(s_sidtab, ssid);
    if (!scontext) {
        if (!s_from_backup) {
            rc = -ESTALE;
            goto out;
        }
        pr_err("SELinux: %s:  unrecognized SID %d\n", __func__, ssid);
        goto out;
    }
    if (!s_from_backup && !live_context_matches_backup(live_db, generation, policydb, scontext)) {
        rc = -ESTALE;
        goto out;
    }

    if (t_sidtab)
        tcontext = sidtab_search(t_sidtab, tsid);
    if (!tcontext) {
        if (!t_from_backup) {
            rc = -ESTALE;
            goto out;
        }
        pr_err("SELinux: %s:  unrecognized SID %d\n", __func__, tsid);
        goto out;
    }
    if (!t_from_backup && !live_context_matches_backup(live_db, generation, policydb, tcontext)) {
        rc = -ESTALE;
        goto out;
    }

    /* permissive domain? */
    if (ebitmap_get_bit(&policydb->permissive_map, scontext->type))
        avd->flags |= AVD_FLAGS_PERMISSIVE;

#ifdef AVD_FLAGS_NEVERAUDIT
    // https://cs.android.com/android/_/android/kernel/common/+/1106896146d8711fdc899e6fc792e1d01f9b9f15
    /* neveraudit domain? */
    if (ebitmap_get_bit(&policydb->neveraudit_map, scontext->type))
        avd->flags |= AVD_FLAGS_NEVERAUDIT;

    /* both permissive and neveraudit => allow */
    if (avd->flags == (AVD_FLAGS_PERMISSIVE | AVD_FLAGS_NEVERAUDIT))
        goto allow;
#endif

    if (unlikely(!tclass)) {
        if (policydb->allow_unknown)
            goto allow;
        goto out;
    }

    if (context_struct_compute_av_fn) {
        context_struct_compute_av_fn(policydb, scontext, tcontext, tclass, avd, NULL);
    } else {
        ksu_context_struct_compute_av_fallback(policydb, scontext, tcontext, tclass, avd, NULL);
    }
out:
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
    rcu_read_unlock();
#else
    ksu_unlock_sepolicy_legacy();
#endif
#ifdef AVD_FLAGS_NEVERAUDIT
    if (avd->flags & AVD_FLAGS_NEVERAUDIT)
        avd->auditallow = avd->auditdeny = 0;
#endif
    return rc;
allow:
    avd->allowed = 0xffffffff;
    goto out;
}
