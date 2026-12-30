#ifndef __KSU_JAILBREAK_H
#define __KSU_JAILBREAK_H

#include <linux/cred.h>
#include <linux/errno.h>
#include <linux/version.h>
#include <linux/jump_label.h>

#if defined(CONFIG_ARM64) && defined(MODULE) && LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
#define KSU_SAMSUNG_LATELOAD_COMPAT 1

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
