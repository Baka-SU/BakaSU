#ifndef __KSU_H_ANDROID_NS
#define __KSU_H_ANDROID_NS

#include <linux/types.h>
#include "infra/ksu_state.h"

struct user_arg_ptr;

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
bool ksu_is_current_android_ns(void);
bool ksu_in_android_container(void);
void ksu_android_ns_stop_gc(void);
bool ksu_android_ns_needs_init_rc(void);
bool ksu_android_ns_claim_preinit(void);
void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp);
void ksu_android_ns_exit(void);
#else
static inline bool ksu_is_current_android_ns(void)
{
    return true;
}

static inline bool ksu_in_android_container(void)
{
    return false;
}

static inline void ksu_android_ns_stop_gc(void)
{
}

static inline bool ksu_android_ns_needs_init_rc(void)
{
    return false;
}

static inline void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
}

static inline void ksu_android_ns_exit(void)
{
}
#endif

#endif // __KSU_H_ANDROID_NS
