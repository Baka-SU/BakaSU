#ifndef __KSU_H_STATE
#define __KSU_H_STATE

#include <linux/atomic.h>
#include <linux/bitmap.h>
#include <linux/completion.h>
#include <linux/list.h>
#include <linux/mutex.h>
#include <linux/rwsem.h>
#include <linux/types.h>
#include <linux/version.h>
#include <linux/wait.h>

#if LINUX_VERSION_CODE < KERNEL_VERSION(3, 9, 0)
#include "compat/backport/hashtable.h"
#else
#include <linux/hashtable.h>
#endif

#include "sulog/fd.h"
#include "uapi/app_profile.h"
#include "uapi/feature.h"
#if defined(CONFIG_KSU_MULTI_MANAGER_SUPPORT) && !defined(CONFIG_KSU_DISABLE_MANAGER)
#include "feature/dynamic_manager.h"
#endif

struct fsnotify_group;
struct task_struct;

#define KSU_ALLOW_LIST_BITS 8

struct ksu_init_rc_state {
    bool injected;
    bool snapshot_loaded;
    char *module_rc_buf;
    size_t module_rc_len;
};

struct kernelsu_state {
    /* Boot / init lifecycle */
    struct ksu_init_rc_state init_rc;
    unsigned long services_started;
    unsigned long boot_complete_reported;
    bool preinit_done;
    bool second_stage_done;
    bool zygote_started;
    bool android_without_policy;
    struct mutex post_fs_data_lock;
    bool post_fs_data_done;
    bool module_mounted;
    bool boot_completed;

    /* Allowlist & app profiles */
    struct root_profile default_root_profile;
    struct non_root_profile default_non_root_profile;
    DECLARE_HASHTABLE(allow_list, KSU_ALLOW_LIST_BITS);
    u16 allow_list_count;

    /* UID policy synchronization & events */
    struct mutex uid_policy_mutex;
    atomic64_t policy_generation;
    wait_queue_head_t policy_wait;

    /* Scans serialize with signature updates. uid_policy_mutex protects
     * manager list writes and their generation changes. Readers use RCU.
     */
    struct mutex manager_scan_lock;
    u16 last_manager_appid;
    struct list_head manager_appid_list;
#ifdef CONFIG_KSU_DEBUG
    unsigned int debug_manager_appid;
#endif
#if defined(CONFIG_KSU_MULTI_MANAGER_SUPPORT) && !defined(CONFIG_KSU_DISABLE_MANAGER)
    struct dynamic_manager_config dynamic_manager;
#endif

    /* Package observer watch */
    struct fsnotify_group *pkg_observer;
    struct completion observer_released;

    /* Kernel umount list */
    struct list_head mount_list;
    struct rw_semaphore mount_list_lock;

    /* Per-state feature settings */
    bool su_compat_enabled;
    bool kernel_umount_enabled;
    bool adb_root_enabled;
    bool shell_su_adb_only_enabled;
    bool sulog_enabled;
    struct ksu_sulog sulog;
    DECLARE_BITMAP(forced_feature_pending, KSU_FEATURE_MAX);
};

void ksu_state_init(struct kernelsu_state *state);
void ksu_state_destroy(struct kernelsu_state *state);

/* Subsystem cleanup helpers invoked during ksu_state_destroy() */
void ksu_allowlist_clear_state(struct kernelsu_state *state);
void ksu_umount_list_clear_state(struct kernelsu_state *state);

#ifdef KSU_MAYBE_RUN_IN_NON_ANDROID
/* Current pins its active PID namespace. Descriptors additionally hold a
 * reference to the allocation and must check ownership on each operation.
 * Watches, workers and policy contents are released when the namespace dies.
 */
struct kernelsu_state *ksu_current_state(void);
/* The caller must hold rcu_read_lock() throughout access to another task's state. */
struct kernelsu_state *ksu_task_state_rcu(const struct task_struct *task);
void ksu_state_get(struct kernelsu_state *state);
void ksu_state_put(struct kernelsu_state *state);
void ksu_state_for_each(void (*fn)(struct kernelsu_state *state));
#else
extern struct kernelsu_state ksu_global_state;

static inline struct kernelsu_state *ksu_current_state(void)
{
    return &ksu_global_state;
}

static inline struct kernelsu_state *ksu_task_state_rcu(const struct task_struct *task)
{
    (void)task;
    return &ksu_global_state;
}

static inline void ksu_state_get(struct kernelsu_state *state)
{
    (void)state;
}

static inline void ksu_state_put(struct kernelsu_state *state)
{
    (void)state;
}

static inline void ksu_state_for_each(void (*fn)(struct kernelsu_state *state))
{
    fn(&ksu_global_state);
}
#endif

void ksu_global_state_init(void);
void ksu_global_state_exit(void);

#endif // __KSU_H_STATE
