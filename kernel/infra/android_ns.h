#ifndef __KSU_H_ANDROID_NS
#define __KSU_H_ANDROID_NS

#include <linux/types.h>

struct pid_namespace;
struct task_struct;
struct user_arg_ptr;

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
bool ksu_is_android_ns(struct pid_namespace *ns);
bool ksu_is_task_android_ns(struct task_struct *task);
bool ksu_is_current_android_ns(void);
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

static inline void ksu_try_mark_android_ns(const char *path, struct user_arg_ptr *argv, struct user_arg_ptr *envp)
{
}

static inline void ksu_android_ns_exit(void)
{
}
#endif

#endif // __KSU_H_ANDROID_NS
