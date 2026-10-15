#ifndef __KSU_H_KSU
#define __KSU_H_KSU

#include <linux/version.h>
#include <linux/types.h>
#include <linux/cred.h>
#include <linux/workqueue.h>

#define KERNEL_SU_VERSION KSU_VERSION
#define KERNEL_SU_OPTION 0xDEADBEEF

extern struct cred *ksu_cred;
extern bool ksu_late_loaded;
extern bool allow_shell;
#ifdef MODULE
extern bool ksu_bundled;
#endif
extern bool ksu_no_custom_rc;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0) || defined(KSU_COMPAT_HAS_SELINUX_POLICY_STRUCT)
extern struct selinux_policy *backup_sepolicy;
#else
extern struct policydb *backup_policydb;
extern struct sidtab *backup_sidtab;
#endif

// kernel su version full strings
#ifndef KSU_VERSION_FULL
#define KSU_VERSION_FULL "v3.x-00000000@unknown"
#endif
#define KSU_FULL_VERSION_STRING 255

void setup_ksu_cred(void);

#include <linux/errno.h>
#if defined(CONFIG_ARM64) && defined(MODULE) && LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
#define KSU_SAMSUNG_COMPAT 1
#include <linux/jump_label.h>

DECLARE_STATIC_KEY_FALSE(ksu_kdp_key);
DECLARE_STATIC_KEY_FALSE(ksu_rkp_key);

int init_jailbreak(void);
void exit_jailbreak(void);

int ksu_rkp_branch_patch(void *dst, void *src);
int ksu_rkp_branch_patch_with_callthrough(void *dst, void *src, void **callthrough);
void *ksu_rkp_get_stub(void *fn);
static inline bool ksu_samsung_rkp_active(void)
{
    return static_branch_unlikely(&ksu_rkp_key);
}
#ifdef __aarch64__
void ksu_rkp_branch_exit(void);
#endif

void ksu_put_cred(const struct cred *cred);
int ksu_commit_creds(struct cred *cred);

#else
static inline int init_jailbreak(void) { return 0; }
static inline void exit_jailbreak(void) { }
static inline bool ksu_samsung_rkp_active(void) { return false; }
static inline int ksu_rkp_branch_patch(void *dst, void *src) { return -EOPNOTSUPP; }
static inline int ksu_rkp_branch_patch_with_callthrough(void *dst, void *src, void **callthrough)
{
    return -EOPNOTSUPP;
}
static inline void ksu_put_cred(const struct cred *cred) { put_cred(cred); }
static inline int ksu_commit_creds(struct cred *cred) { return commit_creds(cred); }
#endif



#endif
