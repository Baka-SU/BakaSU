#include <linux/capability.h>
#include <linux/string.h>
#include <linux/vmalloc.h>

#include "infra/ksu_state.h"
#include "infra/su_mount_ns.h"
#include "manager/manager_identity.h"
#include "manager/manager_observer.h"
#include "policy/feature.h"
#include "selinux/selinux.h"

#define KSU_DEFAULT_SELINUX_DOMAIN "u:r:" KERNEL_SU_DOMAIN ":s0"

#ifndef KSU_MAYBE_RUN_IN_NON_ANDROID
struct kernelsu_state ksu_global_state;
#endif

static void init_default_root_profile(struct root_profile *profile)
{
    kernel_cap_t full_cap = CAP_FULL_SET;

    memset(profile, 0, sizeof(*profile));
    profile->uid = 0;
    profile->gid = 0;
    profile->groups_count = 1;
    profile->groups[0] = 0;
    memcpy(&profile->capabilities.effective, &full_cap, sizeof(profile->capabilities.effective));
    profile->namespaces = KSU_NS_INHERITED;
    strcpy(profile->selinux_domain, KSU_DEFAULT_SELINUX_DOMAIN);
    profile->flags = 0;
}

void ksu_state_init(struct kernelsu_state *state)
{
    memset(state, 0, sizeof(*state));

    mutex_init(&state->post_fs_data_lock);

    init_default_root_profile(&state->default_root_profile);
    state->default_non_root_profile.umount_modules = true;
    hash_init(state->allow_list);

    mutex_init(&state->uid_policy_mutex);
    atomic64_set(&state->policy_generation, 1);
    init_waitqueue_head(&state->policy_wait);

#ifndef CONFIG_KSU_DISABLE_MANAGER
    state->last_manager_appid = KSU_INVALID_APPID;
#endif
    mutex_init(&state->manager_scan_lock);
    INIT_LIST_HEAD(&state->manager_appid_list);
#ifdef CONFIG_KSU_DEBUG
    state->debug_manager_appid = ~0U;
#endif

#if defined(CONFIG_KSU_MULTI_MANAGER_SUPPORT) && !defined(CONFIG_KSU_DISABLE_MANAGER)
    state->dynamic_manager.size = 0x300;
    memset(state->dynamic_manager.hash, '0', 64);
    state->dynamic_manager.hash[64] = '\0';
    state->dynamic_manager.is_set = 0;
#endif

    init_completion(&state->observer_released);

    INIT_LIST_HEAD(&state->mount_list);
    init_rwsem(&state->mount_list_lock);

    state->su_compat_enabled = true;
    state->kernel_umount_enabled = true;
    ksu_sulog_state_init(&state->sulog);
    ksu_feature_copy_forced_mask(state->forced_feature_pending);
}

void ksu_state_destroy(struct kernelsu_state *state)
{
    if (!state)
        return;

    ksu_sulog_state_destroy(&state->sulog);
    ksu_observer_unwatch_state(state);
    ksu_manager_clear_state(state);
    ksu_allowlist_clear_state(state);
    ksu_umount_list_clear_state(state);

    vfree(state->init_rc.module_rc_buf);
    state->init_rc.module_rc_buf = NULL;
    state->init_rc.module_rc_len = 0;
}

void __init ksu_global_state_init(void)
{
#ifndef KSU_MAYBE_RUN_IN_NON_ANDROID
    ksu_state_init(&ksu_global_state);
#endif
}

void __exit ksu_global_state_exit(void)
{
#ifndef KSU_MAYBE_RUN_IN_NON_ANDROID
    ksu_state_destroy(&ksu_global_state);
#endif
}
