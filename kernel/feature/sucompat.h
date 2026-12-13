#ifndef __KSU_H_SUCOMPAT
#define __KSU_H_SUCOMPAT
#include <asm/ptrace.h>
#include <linux/types.h>
#include "compat/kernel_compat.h"
#include "infra/ksu_state.h"

#if !defined(KSU_MAYBE_RUN_IN_NON_ANDROID) && defined(KSU_COMPAT_USE_STATIC_KEY)
extern struct static_key_true ksu_su_compat_enabled;

static inline bool ksu_su_compat_is_enabled(void)
{
    return static_branch_likely(&ksu_su_compat_enabled);
}
#else
static inline bool ksu_su_compat_is_enabled(void)
{
    struct kernelsu_state *state = ksu_current_state();

    return state && READ_ONCE(state->su_compat_enabled);
}
#endif

void ksu_sucompat_init(void);
void ksu_sucompat_exit(void);

// Handler functions exported for hook_manager
#ifdef CONFIG_KSU_SUSFS
int ksu_handle_faccessat(int *dfd, struct filename **filename, int *mode, int *__unused_flags);
int ksu_handle_stat(int *dfd, struct filename **filename, int *flags);
#else
int ksu_handle_faccessat(int *dfd, const char __user **filename_user, int *mode, int *__unused_flags);
int ksu_handle_stat(int *dfd, const char __user **filename_user, int *flags);
#endif // #ifdef CONFIG_KSU_SUSFS

int ksu_handle_post_execve_common(int *fd, const char **filename, void *argv, void *envp, int *flags, int *retval);

#ifdef CONFIG_KSU_TRACEPOINT_HOOK
#include <asm/current.h>
#include "hook/tp_marker.h"

// WARNING! THERE HAVE TRYING TO CALL SYSCALL INTERNALLY
// ENSURE CALL IT ONLY IN TRACEPOINT SYSCALL REDIRECT
long ksu_handle_faccessat_sucompat_internal(int orig_nr, struct pt_regs *regs);
long ksu_handle_stat_sucompat_internal(int orig_nr, struct pt_regs *regs);
long ksu_handle_execve_sucompat_internal(const char __user **filename_user, int orig_nr, struct pt_regs *regs);
long ksu_handle_execveat_sucompat_internal(const char __user **filename_user, int orig_nr, struct pt_regs *regs);

// false for ksu_is_current_proc_unprivillege
// when the check of this flag executed in tracepoint, then mean we MUST be marked, or the code won't be executed
#define ksu_is_current_proc_unprivillege() false
#define ksu_set_current_proc_unprivillege() ksu_unmark_current()
#define ksu_clear_current_proc_unprivillege() ksu_mark_task(current, true)

#elif defined(CONFIG_KSU_SUSFS) // susfs
#include <linux/susfs_def.h>

// sync with manual hook
// #define TIF_KSU_SYSCALL_TRACEPOINT_REDIRECT 62 <-- in tp_marker.h
#define TIF_PROC_IN_KSU_EXECVE 61

#define ksu_is_current_proc_unprivillege susfs_is_current_proc_no_su
#define ksu_set_current_proc_unprivillege susfs_set_current_proc_no_su
#define ksu_clear_current_proc_unprivillege susfs_clear_current_proc_no_su
#else // manual hook

// we have a huge number spare TIFs can use
// https://elixir.bootlin.com/linux/v7.2.2/source/arch/arm64/include/asm/thread_info.h#L90
// https://elixir.bootlin.com/linux/v7.2.2/source/arch/arm/include/asm/thread_info.h#L154
// https://elixir.bootlin.com/linux/v7.2.2/source/arch/x86/include/asm/thread_info.h#L103
// 23 - 31 is spare in arm32  (9 tifs)
// 32 - 63 is spare in arm64  (32 tifs)
// 28 - 31 is spare in x86    (4 tifs)
// 28 - 63 is spare in x86-64 (36 tifs)

// 63 already used as TIF_KSU_DISABLE_ESCAPE_WITH_ROOT (64bit)
// 31 already used as TIF_KSU_DISABLE_ESCAPE_WITH_ROOT (32bit)
// TIF_PROC_IN_KSU_EXECVE may reuse in future? because it only useful when current->in_execve=1
#ifdef CONFIG_64BIT
#define TIF_PROC_NON_PRIVILEGE 62
#define TIF_PROC_IN_KSU_EXECVE 61
#else
#define TIF_PROC_NON_PRIVILEGE 30
#define TIF_PROC_IN_KSU_EXECVE 29
#endif

static inline bool ksu_is_current_proc_unprivillege(void)
{
    return (likely(test_thread_flag(TIF_PROC_NON_PRIVILEGE)));
}

static inline void ksu_set_current_proc_unprivillege(void)
{
    set_thread_flag(TIF_PROC_NON_PRIVILEGE);
}

static inline void ksu_clear_current_proc_unprivillege(void)
{
    clear_thread_flag(TIF_PROC_NON_PRIVILEGE);
}
#endif

#endif
