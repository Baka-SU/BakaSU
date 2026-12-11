//
// Created by weishu on 2022/12/9.
//

#ifndef KERNELSU_KSU_H
#define KERNELSU_KSU_H

#include "prelude.h"
#include <stdint.h>
#include <sys/types.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <sys/syscall.h>

#include "uapi/ksu.h"

uint32_t get_kernel_uapi_version();

uint32_t get_manager_uapi_version();

uint32_t get_version();

bool uid_should_umount(int uid);

bool is_safe_mode();

bool is_lkm_mode();

bool is_manager();

bool is_late_load_mode();

bool is_lkm_bundled();

bool is_pr_build();

void get_full_version(char* buff);

bool set_app_profile(const struct app_profile *profile);

int get_app_profile(struct app_profile* profile);

void get_hook_type(char *buff);

int get_kernel_patch_implement();

bool is_dynamic_manager_supported();

bool set_dynamic_manager(unsigned int size, const char* hash);

bool get_dynamic_manager(struct ksu_dynamic_manager_cmd* config);

bool clear_dynamic_manager();

// Su compat
bool set_su_enabled(bool enabled);
bool is_su_enabled();

// sulog
bool is_sulog_enabled();

bool set_sulog_enabled(bool enabled);

// Kernel umount
bool set_kernel_umount_enabled(bool enabled);
bool is_kernel_umount_enabled();

// SELinux hide
int set_selinux_hide_enabled(bool enabled);

bool is_selinux_hide_enabled();

bool get_managers_list(struct ksu_get_managers_cmd **out_cmd);
bool get_allow_list(struct ksu_new_get_allow_list_cmd *);

int get_uid_policy_snapshot(struct ksu_get_uid_policy_snapshot_cmd *cmd);

int get_uid_policy_event_fd(uint64_t generation);

// Legacy Compatible
struct ksu_version_info legacy_get_info();

struct ksu_version_info {
    int32_t version;
    int32_t flags;
};

#endif //KERNELSU_KSU_H
