#include <linux/err.h>
#include <linux/fs.h>
#include <linux/gfp.h>
#include <linux/kernel.h>
#include <linux/slab.h>
#include <linux/version.h>
#include <linux/sched.h>
#include <linux/pid.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 11, 0)
#include <linux/sched/task.h>
#endif
#ifdef CONFIG_KSU_DEBUG
#include <linux/moduleparam.h>
#endif
#include <crypto/hash.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 11, 0)
#include <crypto/sha2.h>
#else
#include <crypto/sha.h>
#endif

#include "infra/ksu_state.h"
#include "manager/throne_tracker.h"
#include "compat/kernel_compat.h"
#include "dynamic_manager.h"
#include "klog.h" // IWYU pragma: keep
#include "manager/manager_identity.h"
#include "ksu.h"

bool ksu_is_dynamic_manager_enabled(void)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return false;
    lockdep_assert_held(&state->manager_scan_lock);
    return state->dynamic_manager.is_set;
}

apk_sign_key_t ksu_get_dynamic_manager_sign(void)
{
    struct kernelsu_state *state = ksu_current_state();
    apk_sign_key_t sign_key = { .size = 0, .sha256 = NULL };

    if (state) {
        lockdep_assert_held(&state->manager_scan_lock);
        sign_key.size = state->dynamic_manager.size;
        sign_key.sha256 = state->dynamic_manager.hash;
    }

    return sign_key;
}

int ksu_handle_dynamic_manager(struct ksu_dynamic_manager_cmd *cmd)
{
    struct kernelsu_state *state = ksu_current_state();
    int ret = 0;
    int i;

    if (!state) {
        return -EPERM;
    }

    if (!cmd) {
        return -EINVAL;
    }

    switch (cmd->operation) {
    case DYNAMIC_MANAGER_OP_SET_SYNCHRONOUS:
    case DYNAMIC_MANAGER_OP_SET:
        if (cmd->size < 0x100 || cmd->size > 0x1000) {
            pr_err("invalid size: 0x%x\n", cmd->size);
            return -EINVAL;
        }

        // Validate hash format
        for (i = 0; i < 64; i++) {
            char c = cmd->hash[i];
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                pr_err("invalid hash character at position %d: %c\n", i, c);
                return -EINVAL;
            }
        }

        mutex_lock(&state->manager_scan_lock);
        if (state->dynamic_manager.is_set) {
            ksu_unregister_manager_by_signature_index(KSU_SIGNATURE_INDEX_DYNAMIC_MANAGER);
        }

        state->dynamic_manager.size = cmd->size;
        // userspace always put an char[64] to our
        // we just use memcpy to copy memory, and flag [64] to \0 by ourselves
        memcpy(state->dynamic_manager.hash, cmd->hash, 64);
        state->dynamic_manager.hash[64] = '\0';

        state->dynamic_manager.is_set = 1;
        mutex_unlock(&state->manager_scan_lock);

        if (cmd->operation == DYNAMIC_MANAGER_OP_SET_SYNCHRONOUS)
            track_throne(TRACK_THRONE_FORCE_SYNCHRONOUS);
        else
            track_throne(0);
        pr_info("dynamic manager updated: size=0x%x, hash=%.16s\n", cmd->size, cmd->hash);
        break;

    case DYNAMIC_MANAGER_OP_GET:
        mutex_lock(&state->manager_scan_lock);
        if (state->dynamic_manager.is_set) {
            cmd->size = state->dynamic_manager.size;

            // only copy [64] is enough, userspace will handle that
            memcpy(cmd->hash, state->dynamic_manager.hash, 64);
            ret = 0;
        } else {
            ret = -ENODATA;
        }
        mutex_unlock(&state->manager_scan_lock);
        break;
    case DYNAMIC_MANAGER_OP_WIPE:
        mutex_lock(&state->manager_scan_lock);
        state->dynamic_manager.is_set = 0;
        ret = 0;
        ksu_unregister_manager_by_signature_index(KSU_SIGNATURE_INDEX_DYNAMIC_MANAGER);
        mutex_unlock(&state->manager_scan_lock);
        pr_info("dynamic manager kernel settings reset\n");
        break;

    default:
        pr_err("Invalid dynamic manager operation: %d\n", cmd->operation);
        return -EINVAL;
    }

    return ret;
}
