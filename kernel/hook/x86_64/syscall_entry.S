/* SPDX-License-Identifier: GPL-2.0-only */
#include <linux/linkage.h>
#include <linux/version.h>
#include <asm/frame.h>
#include <asm/nospec-branch.h>

SYM_FUNC_START(ksu_x86_sys_call)
	/* ENDBR64, also a NOP on CPUs without IBT. */
	.byte 0xf3, 0x0f, 0x1e, 0xfa
	movq ksu_syscall_table(%rip), %rax
	movl %esi, %esi
	movq (%rax,%rsi,8), %rax
	/* A sleeping native syscall must not retain a module return address. */
	JMP_NOSPEC rax
SYM_FUNC_END(ksu_x86_sys_call)

#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 7, 0) && !defined(CONFIG_X86_X32_ABI)
SYM_FUNC_START(ksu_x86_do_syscall_64)
	.byte 0xf3, 0x0f, 0x1e, 0xfa
	FRAME_BEGIN
#if LINUX_VERSION_CODE < KERNEL_VERSION(5, 14, 0)
	xchgq %rdi, %rsi
#endif
	call ksu_x86_dispatch_legacy
	movq %rax, %rdi
	movq ksu_x86_finish_syscall(%rip), %rax
	FRAME_END
	/* Finish in the kernel before it transitions to user-mode RCU state. */
	JMP_NOSPEC rax
SYM_FUNC_END(ksu_x86_do_syscall_64)
#endif
