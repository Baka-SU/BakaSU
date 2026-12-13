#include "linux/cred.h"
#include "linux/sched.h"
#include "linux/security.h"
#include "linux/version.h"
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
#include <linux/irqflags.h>
#include <linux/mm.h>
#include <linux/pid.h>
#include <linux/preempt.h>
#include "infra/android_ns.h"
#endif
#include "selinux_defs.h"
#include "klog.h" // IWYU pragma: keep
#include "ksu.h"
#include "compat/kernel_compat.h"

/*
 * Cached SID values for frequently checked contexts.
 * These are resolved once at init and used for fast u32 comparison
 * instead of expensive string operations on every check.
 *
 * A value of 0 means "no cached SID is available" for that context.
 * This covers both the initial "not yet cached" state and any case
 * where resolving the SID (e.g. via security_secctx_to_secid) failed.
 * With a loaded policy we can still compare context strings on a cache miss.
 */
static u32 cached_su_sid __read_mostly = 0;
static u32 cached_zygote_sid __read_mostly = 0;
static u32 cached_init_sid __read_mostly = 0;
static u32 cached_adbd_sid __read_mostly = 0;
u32 ksu_file_sid __read_mostly = 0;

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
// An empty cache is normal during first-stage init, including on Android hosts.
// Wait for Android's second stage before using the no-policy fallbacks.
static bool use_android_fallback(const struct task_struct *task)
{
    struct kernelsu_state *state;
    bool fallback;

    if (ksu_selinux_initialized())
        return false;
    rcu_read_lock();
    state = ksu_task_state_rcu(task);
    fallback = state && READ_ONCE(state->android_without_policy);
    rcu_read_unlock();
    return fallback;
}
#endif

#ifdef CONFIG_KSU_SUSFS
// only susfs need that
static u32 cached_zygote_next_sid __read_mostly = 0;
#endif

static int transive_to_domain(const char *domain, struct cred *cred, bool clear_exec_sid)
{
    u32 sid;
    int error;

#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 18, 0)
    struct task_security_struct *tsec;
#else
    struct cred_security_struct *tsec;
#endif
    if (!ksu_selinux_initialized()) {
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
        if (use_android_fallback(current))
            return 0;
#endif
        return -EOPNOTSUPP;
    }

    tsec = selinux_cred(cred);
    if (!tsec) {
        pr_err("tsec == NULL!\n");
        return -1;
    }
    error = security_secctx_to_secid(domain, strlen(domain), &sid);
    if (error) {
        pr_info("security_secctx_to_secid %s -> sid: %d, error: %d\n", domain, sid, error);
    }
    if (!error) {
        tsec->sid = sid;
        tsec->create_sid = 0;
        tsec->keycreate_sid = 0;
        tsec->sockcreate_sid = 0;
        if (clear_exec_sid) {
            tsec->exec_sid = 0;
        }
    }
    return error;
}

void setup_selinux(const char *domain, struct cred *cred)
{
    if (transive_to_domain(domain, cred, false)) {
        pr_err("transive domain failed.\n");
        return;
    }
}

void setup_ksu_cred_selinux(void)
{
    if (ksu_cred && transive_to_domain(KERNEL_SU_CONTEXT, ksu_cred, false)) {
        pr_err("setup ksu cred selinux domain failed.\n");
    }
}

void setenforce(bool enforce)
{
    __setenforce(enforce);
}

bool getenforce(void)
{
    if (is_selinux_disabled()) {
        return false;
    }

    return __is_selinux_enforcing();
}

#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 14, 0)
struct lsm_context {
    char *context;
    u32 len;
};

static int __security_secid_to_secctx(u32 secid, struct lsm_context *cp)
{
    return security_secid_to_secctx(secid, &cp->context, &cp->len);
}
static void __security_release_secctx(struct lsm_context *cp)
{
    security_release_secctx(cp->context, cp->len);
}
#else
#define __security_secid_to_secctx security_secid_to_secctx
#define __security_release_secctx security_release_secctx
#endif

#ifdef CONFIG_KSU_SUSFS
#define KERNEL_PRIV_APP_DOMAIN "u:r:priv_app:s0:c512,c768"
u32 susfs_priv_app_sid = 0; // compatible with simonpunk, why he don't use sid cache???
u32 susfs_ksu_sid = 0;
#endif

/*
 * Initialize cached SID values for frequently checked SELinux contexts.
 * Called at Android second stage or during late module loading.
 * This eliminates expensive string comparisons in hot paths.
 */
void cache_sid(void)
{
    u32 su_sid = 0;
    u32 adbd_sid = 0;
    int err;

    // Before policy load, unrelated context strings can all resolve to the
    // kernel initial SID. Never cache those as Android process identities.
    if (!ksu_selinux_initialized()) {
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
        struct kernelsu_state *state = ksu_current_state();

        if (task_pid_vnr(current) == 1 && state) {
            WRITE_ONCE(state->android_without_policy, true);
            pr_info("Android second stage without SELinux policy, using process fallbacks\n");
        }
#endif
        return;
    }

    err = security_secctx_to_secid(KERNEL_SU_CONTEXT, strlen(KERNEL_SU_CONTEXT), &su_sid);
    if (err) {
        pr_warn("Failed to cache kernel su domain SID: %d\n", err);
        su_sid = 0;
    } else {
        pr_info("Cached su SID: %u\n", su_sid);
    }

    err = security_secctx_to_secid(ZYGOTE_CONTEXT, strlen(ZYGOTE_CONTEXT), &cached_zygote_sid);
    if (err) {
        pr_warn("Failed to cache zygote SID: %d\n", err);
        cached_zygote_sid = 0;
    } else {
        pr_info("Cached zygote SID: %u\n", cached_zygote_sid);
    }

#ifdef CONFIG_KSU_SUSFS
    err = security_secctx_to_secid(ZYGOTE_NEXT_DOMAIN, strlen(ZYGOTE_NEXT_DOMAIN), &cached_zygote_next_sid);
    if (err) {
        pr_warn("Failed to cache zygote next SID: %d, Safe ignore that when you are Android 17-\n", err);
        cached_zygote_next_sid = 0;
    } else {
        pr_info("Cached zygote next SID: %u\n", cached_zygote_next_sid);
    }
#endif

    err = security_secctx_to_secid(INIT_CONTEXT, strlen(INIT_CONTEXT), &cached_init_sid);
    if (err) {
        pr_warn("Failed to cache init SID: %d\n", err);
        cached_init_sid = 0;
    } else {
        pr_info("Cached init SID: %u\n", cached_init_sid);
    }

    err = security_secctx_to_secid(ADBD_CONTEXT, strlen(ADBD_CONTEXT), &adbd_sid);
    if (err) {
        pr_warn("Failed to cache adbd SID: %d\n", err);
        adbd_sid = 0;
    } else {
        pr_info("Cached adbd SID: %u\n", adbd_sid);
    }
    WRITE_ONCE(cached_adbd_sid, adbd_sid);
    WRITE_ONCE(cached_su_sid, su_sid);

    err = security_secctx_to_secid(KSU_FILE_CONTEXT, strlen(KSU_FILE_CONTEXT), &ksu_file_sid);
    if (err) {
        pr_warn("Failed to cache ksu_file SID: %d\n", err);
        ksu_file_sid = 0;
    } else {
        pr_info("Cached ksu_file SID: %u\n", ksu_file_sid);
    }

#ifdef CONFIG_KSU_SUSFS
    // compatible with current susfs
    err = security_secctx_to_secid(KERNEL_PRIV_APP_DOMAIN, strlen(KERNEL_PRIV_APP_DOMAIN), &susfs_priv_app_sid);
    if (err) {
        pr_warn("Failed to cache susfs_priv_app SID: %d\n", err);
        susfs_priv_app_sid = 0;
    } else {
        pr_info("Cached susfs_priv_app SID: %u\n", susfs_priv_app_sid);
    }

    susfs_ksu_sid = cached_su_sid;
#endif
}

#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 18, 0)
static inline bool is_sid_match_tsec(const struct task_security_struct *tsec, u32 cached_sid,
                                     const char *fallback_context)
#else
static inline bool is_sid_match_tsec(const struct cred_security_struct *tsec, u32 cached_sid,
                                     const char *fallback_context)
#endif
{
    // Fast path: use cached SID if available
    if (likely(cached_sid != 0)) {
        return tsec->sid == cached_sid;
    }

    // Slow path fallback: string comparison (only before cache is initialized)
    struct lsm_context ctx;
    bool result;
    if (__security_secid_to_secctx(tsec->sid, &ctx)) {
        return false;
    }
    result = strncmp(fallback_context, ctx.context, ctx.len) == 0;
    __security_release_secctx(&ctx);

    return result;
}

/*
 * Fast path: compare task's SID directly against cached value.
 * Falls back to string comparison if cache is not initialized.
 */
static inline bool is_sid_match(const struct cred *cred, u32 cached_sid, const char *fallback_context)
{
    if (!cred || (!cached_sid && !ksu_selinux_initialized())) {
        return false;
    }
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 18, 0)
    const struct task_security_struct *tsec;
#else
    const struct cred_security_struct *tsec;
#endif
    tsec = selinux_cred(cred);
    if (!tsec) {
        return false;
    }

    return is_sid_match_tsec(tsec, cached_sid, fallback_context);
}

bool ksu_sid_available(void)
{
    return READ_ONCE(cached_su_sid) != 0;
}

bool ksu_is_trusted_shell_cred(const struct cred *cred)
{
    u32 su_sid = READ_ONCE(cached_su_sid);
    u32 adbd_sid = READ_ONCE(cached_adbd_sid);

    if (!su_sid)
        return false;

    return is_sid_match(cred, su_sid, KERNEL_SU_CONTEXT) ||
           (adbd_sid && is_sid_match(cred, adbd_sid, ADBD_CONTEXT));
}

bool is_task_ksu_domain(const struct task_struct *task, const struct cred *cred)
{
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
    if (!cached_su_sid && use_android_fallback(task))
        return cred && ksu_get_uid_t(cred->uid) == 0;
#endif
    return is_sid_match(cred, cached_su_sid, KERNEL_SU_CONTEXT);
}

bool is_ksu_domain(void)
{
    return is_task_ksu_domain(current, current_cred());
}

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
static bool is_task_cmdline_zygote(const struct task_struct *t)
{
    char cmdline[16];
    int len;

    if (!t)
        return false;

    if (in_atomic() || irqs_disabled())
        return strcmp(t->comm, "main") == 0;

    len = get_cmdline((struct task_struct *)t, cmdline, sizeof(cmdline) - 1);
    if (len < 6)
        return false;

    cmdline[len] = '\0';
    return strncmp(cmdline, "zygote", 6) == 0;
}
#endif

bool is_task_zygote(const struct task_struct *t, const struct cred *cred)
{
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
    if (!cached_zygote_sid && use_android_fallback(t)) {
        pr_warn_once("cached_zygote_sid is not initialized, fallback to cmdline comparison\n");
        return is_task_cmdline_zygote(t);
    }
#endif
    return is_sid_match(cred, cached_zygote_sid, ZYGOTE_CONTEXT);
}

bool is_zygote(const struct cred *cred)
{
    return is_task_zygote(current, cred);
}

#ifdef CONFIG_KSU_SUSFS
bool is_zygote_next(const struct cred *cred)
{
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
    if (!cached_zygote_next_sid && use_android_fallback(current)) {
        pr_warn_once("cached_zygote_next_sid is not initialized, fallback to comm comparison\n");
        return strncmp(current->comm, "zygote_next", 11) == 0;
    }
#endif
    return is_sid_match(cred, cached_zygote_next_sid, ZYGOTE_NEXT_DOMAIN);
}
#endif

bool is_init(const struct cred *cred)
{
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
    if (!cached_init_sid && use_android_fallback(current)) {
        pr_warn_once("cached_init_sid is not initialized, fallback to comm comparison\n");
        return strcmp(current->comm, "init") == 0;
    }
#endif
    return is_sid_match(cred, cached_init_sid, INIT_CONTEXT);
}

bool is_task_adbd(const struct task_struct *t, const struct cred *cred)
{
#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
    if (!cached_adbd_sid && use_android_fallback(t)) {
        pr_warn_once("cached_adbd_sid is not initialized, fallback to comm comparison\n");
        return t && strcmp(t->comm, "adbd") == 0;
    }
#endif
    return is_sid_match(cred, cached_adbd_sid, ADBD_CONTEXT);
}

bool is_adbd(const struct cred *cred)
{
    return is_task_adbd(current, cred);
}

#ifdef CONFIG_KSU_SUSFS
#define KERNEL_PRIV_APP_DOMAIN "u:r:priv_app:s0:c512,c768"

u32 susfs_get_sid_from_name(const char *secctx_name)
{
    u32 out_sid = 0;
    int err;

    if (!secctx_name || !ksu_selinux_initialized()) {
        pr_err("secctx_name is NULL\n");
        return 0;
    }
    err = security_secctx_to_secid(secctx_name, strlen(secctx_name), &out_sid);
    if (err) {
        pr_err("failed getting sid from secctx_name: %s, err: %d\n", secctx_name, err);
        return 0;
    }
    return out_sid;
}

u32 susfs_get_current_sid(void)
{
    return current_sid();
}

bool susfs_is_current_zygote_domain(void)
{
    return is_zygote(current_cred());
}

bool susfs_is_current_ksu_domain(void)
{
    return is_ksu_domain();
}

bool susfs_is_current_init_domain(void)
{
    return is_init(current_cred());
}
#endif // #ifdef CONFIG_KSU_SUSFS

void escape_to_root_for_adb_root(void)
{
    struct cred *cred = prepare_creds();
    if (!cred) {
        pr_err("Failed to prepare adbd's creds!\n");
        return;
    }

    if (transive_to_domain(KERNEL_SU_CONTEXT, cred, true)) {
        pr_err("transive domain failed.\n");
        abort_creds(cred);
        return;
    }
    commit_creds(cred);
}
