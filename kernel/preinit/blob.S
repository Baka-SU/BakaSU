/* SPDX-License-Identifier: GPL-2.0-only */
/* Containers can start after the kernel has freed init memory. */
#ifdef CONFIG_PID_NS
	.section .rodata, "a"
#else
	.section .init.rodata, "a"
#endif
	.balign 16
	.global ksu_preinit_runner_start
ksu_preinit_runner_start:
	.incbin KSU_PREINIT_RUNNER_BIN
	.global ksu_preinit_runner_end
ksu_preinit_runner_end:
