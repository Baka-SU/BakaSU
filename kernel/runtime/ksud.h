#ifndef __KSU_H_KSUD
#define __KSU_H_KSUD

#include <linux/compat.h>
#include <asm/syscall.h>
#include "compat/kernel_compat.h"

#define KSUD_PATH "/data/adb/ksud"

void ksu_ksud_init(void);
void ksu_ksud_exit(void);
void ksu_boot_hooks_stop(void);

void ksu_handle_execveat_ksud(char *filename, struct user_arg_ptr *argv, struct user_arg_ptr *envp, int *flags);
void ksu_start_init_rc_hook(void);
void ksu_stop_ksud_execve_hook(void);
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
void ksu_execve_hook_ksud(const char __user *filename, const char __user *const __user *argv_user,
                         const char __user *const __user *envp_user);
#endif
void ksu_stop_input_hook_runtime(void);

#endif
