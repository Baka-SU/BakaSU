#ifndef __KSU_H_SYSCALL_EVENT_BRIDGE
#define __KSU_H_SYSCALL_EVENT_BRIDGE

#include <asm/ptrace.h>

long ksu_hook_newfstatat(int orig_nr, const struct pt_regs *regs);
long ksu_hook_faccessat(int orig_nr, const struct pt_regs *regs);
long ksu_hook_execve(int orig_nr, const struct pt_regs *regs);
long ksu_hook_execveat(int orig_nr, const struct pt_regs *regs);
long ksu_hook_setresuid(int orig_nr, const struct pt_regs *regs);

void ksu_stop_ksud_execve_hook(void);

#if defined(KSU_MAYBE_RUN_IN_NON_ANDROID) && defined(CONFIG_KSU_TRACEPOINT_HOOK)
void ksu_syscall_event_bridge_exit(void);
bool ksu_is_current_android_ns(void);
#else
static inline void ksu_syscall_event_bridge_exit(void)
{
}
static inline bool ksu_is_current_android_ns(void)
{
    return true;
}
#endif

#endif // __KSU_H_SYSCALL_EVENT_BRIDGE
