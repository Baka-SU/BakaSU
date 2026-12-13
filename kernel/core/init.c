#include <linux/delay.h>
#include <linux/export.h>
#include <linux/fs.h>
#include <linux/kobject.h>
#include <linux/module.h>
#include <linux/rcupdate.h>
#ifndef MODULE
#include <generated/compile.h>
#endif
#include <linux/version.h> /* LINUX_VERSION_CODE, KERNEL_VERSION macros */
#include <linux/moduleparam.h>

#ifdef CONFIG_KSU_SUSFS
#include <linux/susfs.h>
#endif
#include <linux/sched.h>

#include "policy/allowlist.h"
#include "policy/app_profile.h"
#include "policy/feature.h"
#include "klog.h" // IWYU pragma: keep
#include "manager/manager_observer.h"
#include "manager/throne_tracker.h"
#include "runtime/ksud.h"
#include "runtime/ksud_boot.h"
#include "supercall/supercall.h"
#include "ksu.h"
#include "core/unload.h"
#include "infra/android_ns.h"
#include "infra/ksu_state.h"
#include "infra/file_wrapper.h"
#include "selinux/selinux.h"
#include "selinux/sepolicy.h"
#include "hook/setuid_hook.h"
#include "compat/kernel_compat.h"
#include "feature/shell_su_adb_only.h"
#include "feature/sulog.h"
#include "feature/adb_root.h"
#include "feature/module_blacklist.h"
#include "feature/sucompat.h"
#include "feature/selinux_hide/selinux_hide.h"
#include "infra/symbol_resolver.h"
#include "preinit/preinit.h"
#include "uapi/supercall.h"

#ifdef CONFIG_ARM64
#include "compat/apatch_conflict.h"
#endif

// if we are in Tracepoint hook, and won't enable PATCH_SYSCALL_DISPATCHER, check x86-64 hooks
#if defined(CONFIG_KSU_TRACEPOINT_HOOK) && defined(__x86_64__) && !defined(CONFIG_KSU_X86_PATCH_SYSCALL_DISPATCHER)
#include <asm/cpufeature.h>
#include <linux/version.h>
#ifndef X86_FEATURE_INDIRECT_SAFE
#error "FATAL: Your kernel is missing the indirect syscall bypass patches!"
#endif
#endif

// workaround for A12-5.10 kernel
// Some third-party kernel (e.g. LineageOS) uses wrong toolchain, which supports
// CC_HAVE_STACKPROTECTOR_SYSREG while gki's toolchain doesn't.
// Therefore, ksu lkm, which uses gki toolchain, requires this __stack_chk_guard,
// while those third-party kernel can't provide.
// Thus, we manually provide it instead of using kernel's
#if defined(CONFIG_STACKPROTECTOR) &&                                                                                  \
    (defined(CONFIG_ARM64) && defined(MODULE) && !defined(CONFIG_STACKPROTECTOR_PER_TASK))
#include <linux/stackprotector.h>
#include <linux/random.h>
unsigned long __stack_chk_guard __ro_after_init __attribute__((visibility("hidden")));

__attribute__((no_stack_protector)) void __init ksu_setup_stack_chk_guard()
{
    unsigned long canary;

    /* Try to get a semi random initial value. */
    get_random_bytes(&canary, sizeof(canary));
    canary ^= LINUX_VERSION_CODE;
    canary &= CANARY_MASK;
    __stack_chk_guard = canary;
}

__attribute__((naked)) int __init kernelsu_init_early(void)
{
    asm("mov x19, x30;\n"
        "bl ksu_setup_stack_chk_guard;\n"
        "mov x30, x19;\n"
        "b kernelsu_init;\n");
}
#define NEED_OWN_STACKPROTECTOR 1
#else
#define NEED_OWN_STACKPROTECTOR 0
#endif

struct cred *ksu_cred;
bool ksu_late_loaded;

// dispatcher of ksu hooks
#ifdef CONFIG_KSU_TRACEPOINT_HOOK
#include "hook/syscall_hook_manager.h"
#include "hook/syscall_hook.h"
#else
#include "hook/lsm_hooks.h"
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
#include "hook/lsm_hook_magic.h"
#endif

static inline void __init ksu_hook_init(void)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
    ksu_lsm_hook_magic_init();
#endif

#if defined(CONFIG_KSU_TRACEPOINT_HOOK)
    ksu_syscall_hook_init();
    ksu_syscall_hook_manager_init();
#elif defined(CONFIG_KSU_MANUAL_HOOK)
// only lsm hook need call init
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 8, 0)
    ksu_lsm_hook_built_in_init();
#endif
#elif defined(CONFIG_KSU_SUSFS)
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 8, 0)
    ksu_lsm_hook_built_in_init();
#endif
    susfs_init();
#else
#error "Unsupported hook type"
#endif
}

static inline void __exit ksu_hook_exit(void)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 10, 0)
    ksu_lsm_hook_magic_exit();
#endif

#if defined(CONFIG_KSU_TRACEPOINT_HOOK)
    ksu_syscall_hook_manager_exit();
#else
    ksu_sucompat_exit();
    ksu_setuid_hook_exit();
#endif
}

void setup_ksu_cred(void)
{
    setup_ksu_cred_selinux();
    if (init_session_keyring == NULL) {
        init_session_keyring = ksu_get_session_keyring(current_cred());
    }

    setup_ksu_cred_session_keyring();
}

#ifdef CONFIG_KSU_DEBUG
bool allow_shell = true;
#else
bool allow_shell = false;
#endif

bool ksu_no_custom_rc = false;
module_param_named(norc, ksu_no_custom_rc, bool, 0);

#ifdef MODULE
bool ksu_bundled = false;
module_param_named(bundled, ksu_bundled, bool, 0);
#endif

char ksu_block_modules[256];
module_param_string(block_modules, ksu_block_modules, sizeof(ksu_block_modules), 0);
MODULE_PARM_DESC(block_modules, "Comma-separated preset module names to acknowledge without loading");

int __init kernelsu_init(void)
{
    int ret;

    // clang-format off
    
    // ddk in x86-64 doesn't have generated/compile.h
    // manually ifdef in there...
#ifdef MODULE
    #if defined(__x86_64__) 
        pr_info("Initialized with driver version: %u, full_version: %s, ABI: x86-64, Work mode: LKM, ksu_uapi_version: %d\n", KSU_VERSION, KSU_VERSION_FULL, KERNEL_SU_UAPI_VERSION);
    #elif defined(CONFIG_ARM64)
        pr_info("Initialized with driver version: %u, full_version: %s, ABI: aarch64, Work mode: LKM, ksu_uapi_version: %d\n", KSU_VERSION, KSU_VERSION_FULL, KERNEL_SU_UAPI_VERSION);
    #elif defined(CONFIG_RISCV) && defined(CONFIG_64BIT)
        pr_info("Initialized with driver version: %u, full_version: %s, ABI: riscv64, Work mode: LKM, ksu_uapi_version: %d\n", KSU_VERSION, KSU_VERSION_FULL, KERNEL_SU_UAPI_VERSION);
    #else
        #error Unsupported arch!
    #endif
#else
    pr_info("Initialized with driver version: %u, full_version: %s, ABI: %s, Work mode: Built-in, ksu_uapi_version: %d\n", KSU_VERSION, KSU_VERSION_FULL, UTS_MACHINE, KERNEL_SU_UAPI_VERSION);
#endif
    // clang-format on

    // non android kernel, we don't support late load mode, so we can just set it to false
    // because in Android common kernel (Google Downstream), CONFIG_PID_NS is NOT enabled, if it enabled, that means we are in non-Android kernel or a custom kernel
    // so user 100% no need to use late load mode, because they must modify kernel image
#if defined(MODULE) && !defined(KSU_MAYBE_RUN_IN_NON_ANDROID)
    ksu_late_loaded = (current->pid != 1);
#else
    ksu_late_loaded = false;
#endif

    // If we are in tracepoint hook, and won't enable PATCH_SYSCALL_DISPATCHER, check x86-64 hooks
#if defined(__x86_64__) && !defined(CONFIG_KSU_X86_PATCH_SYSCALL_DISPATCHER)
    // If the kernel has the hardening patch, X86_FEATURE_INDIRECT_SAFE must be set
    if (!boot_cpu_has(X86_FEATURE_INDIRECT_SAFE)) {
        pr_alert("*************************************************************");
        pr_alert("**     NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE    **");
        pr_alert("**                                                         **");
        pr_alert("**        X86_FEATURE_INDIRECT_SAFE is not enabled!        **");
        pr_alert("**      KernelSU will abort initialization to prevent      **");
        pr_alert("**                     kernel panic.                       **");
        pr_alert("**                                                         **");
        pr_alert("**     NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE    **");
        pr_alert("*************************************************************");
        return -ENOSYS;
    }
#endif

#ifdef CONFIG_KSU_DEBUG
    pr_alert("*************************************************************");
    pr_alert("**     NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE    **");
    pr_alert("**                                                         **");
    pr_alert("**          You are running KernelSU in DEBUG mode         **");
    pr_alert("**                                                         **");
    pr_alert("**     NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE NOTICE    **");
    pr_alert("*************************************************************");
#endif

    if (allow_shell) {
        pr_alert("shell is allowed at init!");
    }

    ksu_cred = prepare_creds();
    if (!ksu_cred) {
        pr_err("prepare cred failed!\n");
        return -ENOSYS;
    }

    pr_info("initializing symbol resolver\n");
    ksu_init_symbol_resolver();
    ret = ksu_selinux_inode_init();
    if (ret) {
        put_cred(ksu_cred);
        ksu_cred = NULL;
        return ret;
    }
    ret = ksu_app_profile_init();
    if (ret) {
        put_cred(ksu_cred);
        ksu_cred = NULL;
        return ret;
    }

    ksu_unload_init();
#if defined(CONFIG_MODULES) && defined(MODULE) && defined(CONFIG_MODULE_UNLOAD)
    if (!ksu_unloadable)
        __module_get(THIS_MODULE);
#endif

#ifdef CONFIG_ARM64
    ksu_start_apatch_conflict_check();
#endif
    ksu_selinux_init();
    ksu_global_state_init();
    ksu_feature_init();
    ksu_sulog_init();
    ksu_adb_root_init();
    ksu_selinux_hide_init();
    ksu_shell_su_adb_only_init();

    ksu_supercalls_init();

    ksu_setuid_hook_init();
    ksu_sucompat_init();
    if (ksu_late_loaded) {
        // This way are only happen when tracepoint+lkm
        // so we use ifdef MODULE there to avoid manual hook compile failed
#if defined(MODULE) && !defined(KSU_MAYBE_RUN_IN_NON_ANDROID)
        pr_info("late load mode, skipping kprobe hooks\n");

        apply_kernelsu_rules();
        cache_sid();
        setup_ksu_cred();

        // Grant current process (ksud late-load) root
        // with KSU SELinux domain before enforcing SELinux, so it
        // can continue to access /data/app etc. after enforcement.
        escape_to_root_for_init();

        ksu_load_allow_list_sync(NULL);

        ksu_stop_ksud_execve_hook();
        ksu_hook_init();

        ksu_throne_tracker_init();
        ksu_observer_init();
        ksu_file_wrapper_init();

        WRITE_ONCE(ksu_current_state()->boot_completed, true);
        track_throne(TRACK_THRONE_FORCE_SYNCHRONOUS);

        ksu_feature_apply_forced();

        if (!getenforce()) {
            pr_info("Permissive SELinux, enforcing\n");
            setenforce(true);
        }
#endif
    } else {
        ksu_hook_init();

        ksu_module_blacklist_init(ksu_block_modules);

        ksu_throne_tracker_init();

        ksu_ksud_init();

        ksu_preinit_init();

        ksu_file_wrapper_init();
    }

#ifdef MODULE
#ifndef CONFIG_KSU_DEBUG
    if (!ksu_unloadable)
        kobject_del(&THIS_MODULE->mkobj.kobj);
#endif
#endif
    return 0;
}

void __exit kernelsu_exit(void)
{
    int ret;

    // Close boot-hook registration before detaching the syscall hooks.
    ksu_boot_hooks_stop();
    ksu_hook_exit();
    ksu_supercalls_exit();
#ifdef CONFIG_ARM64
    ksu_stop_apatch_conflict_check();
#endif

    // Boot callbacks can create resources that the following steps tear down.
    ksu_unload_drain_callbacks();

    if (!ksu_late_loaded) {
        ksu_ksud_exit();
        ksu_preinit_exit();
    }

    ksu_android_ns_stop_gc();
    ksu_observer_exit();

    // Keep module text and callback state alive until all slots are restored.
    while ((ret = ksu_selinux_hide_quiesce())) {
        pr_err_ratelimited("selinux_hide: callback restoration failed (%d), retrying unload\n", ret);
        msleep(1000);
    }

    // Wait for in-flight hooked callbacks and RCU readers to leave module code.
    ksu_unload_drain_callbacks();
    synchronize_rcu();

    // Phase 2: Release data structures.

    ksu_android_ns_exit();
    ksu_global_state_exit();
    ksu_throne_tracker_exit();

    ksu_shell_su_adb_only_exit();
    ksu_selinux_hide_exit();
    ksu_original_symbols_exit();
    ksu_adb_root_exit();
    ksu_sulog_exit();
    ksu_feature_exit();
    ksu_module_blacklist_exit();
    ksu_app_profile_exit();

    put_cred(ksu_cred);
}

#if NEED_OWN_STACKPROTECTOR
module_init(kernelsu_init_early);
#else
module_init(kernelsu_init);
#endif
module_exit(kernelsu_exit);
module_param(allow_shell, bool, 0);

MODULE_LICENSE("GPL");
MODULE_AUTHOR("weishu");
MODULE_DESCRIPTION("Android KernelSU");

#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 0, 0)
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 13, 0)
MODULE_IMPORT_NS("VFS_internal_I_am_really_a_filesystem_and_am_NOT_a_driver");
MODULE_IMPORT_NS("ANDROID_GKI_VFS_internal_I_am_really_a_filesystem_and_am_NOT_a_driver");
#else
MODULE_IMPORT_NS(VFS_internal_I_am_really_a_filesystem_and_am_NOT_a_driver);
#endif
#endif
