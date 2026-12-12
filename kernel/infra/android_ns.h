#ifndef __KSU_H_ANDROID_NS
#define __KSU_H_ANDROID_NS

#include <linux/types.h>

struct pid_namespace;
struct task_struct;
struct user_arg_ptr;

struct ksu_init_rc_state {
    bool injected;
    bool snapshot_loaded;
    char *module_rc_buf;
    size_t module_rc_len;
};

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
bool ksu_is_android_ns(struct pid_namespace *ns);
bool ksu_is_task_android_ns(struct task_struct *task);
bool ksu_is_current_android_ns(void);
struct ksu_init_rc_state *ksu_current_init_rc_state(void);
unsigned long *ksu_current_android_services_state(void);
bool ksu_android_ns_needs_init_rc(void);
bool ksu_android_ns_claim_preinit(void);
void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp);
void ksu_android_ns_exit(void);
#else
static inline bool ksu_is_android_ns(struct pid_namespace *ns)
{
    return true;
}

static inline bool ksu_is_task_android_ns(struct task_struct *task)
{
    return true;
}

static inline bool ksu_is_current_android_ns(void)
{
    return true;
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
