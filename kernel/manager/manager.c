#include <linux/slab.h>
#include <linux/rculist.h>
#include <linux/uaccess.h>
#include <linux/cred.h>
#include <linux/sched.h>
#include "infra/ksu_state.h"
#include "manager_identity.h"
#include "policy/uid_policy.h"
#include "ksu.h"
#include "uapi/supercall.h"
#include "compat/kernel_compat.h"

struct ksu_manager_node {
    u8 signature_index;
    u16 appid;
    struct list_head list;
    struct rcu_head rcu;
};

void ksu_mark_manager(u32 uid)
{
    struct kernelsu_state *state = ksu_current_state();
    u16 appid = uid % PER_USER_RANGE;

    if (!state || READ_ONCE(state->last_manager_appid) == appid)
        return;

    mutex_lock(&state->uid_policy_mutex);
    if (READ_ONCE(state->last_manager_appid) == appid || !ksu_is_manager_uid_in_state(state, uid)) {
        mutex_unlock(&state->uid_policy_mutex);
        return;
    }
    WRITE_ONCE(state->last_manager_appid, appid);
    ksu_uid_policy_changed(state);
    mutex_unlock(&state->uid_policy_mutex);
    ksu_uid_policy_notify(state);
}

u16 ksu_get_last_manager_appid(void)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return KSU_INVALID_APPID;
    return READ_ONCE(state->last_manager_appid);
}

static bool manager_appid_in_state(struct kernelsu_state *state, u16 appid)
{
    bool found = false;
    struct ksu_manager_node *pos;

    if (!state)
        return false;

    rcu_read_lock();
    list_for_each_entry_rcu (pos, &state->manager_appid_list, list) {
        if (pos->appid == appid) {
            found = true;
            break;
        }
    }
    rcu_read_unlock();

    return found;
}

bool ksu_is_manager_appid(u16 appid)
{
    return manager_appid_in_state(ksu_current_state(), appid);
}

bool ksu_is_manager_uid_in_state(struct kernelsu_state *state, u32 uid)
{
    return manager_appid_in_state(state, uid % PER_USER_RANGE);
}

bool ksu_is_manager_uid(u32 uid)
{
    return ksu_is_manager_uid_in_state(ksu_current_state(), uid);
}

bool is_manager(void)
{
    return ksu_is_manager_uid(ksu_get_uid_t(current_uid()));
}

void ksu_register_manager(u32 uid, u8 signature_index)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_manager_node *node;
    u16 appid;

    if (!state || ksu_is_manager_uid_in_state(state, uid))
        return;

    node = kzalloc(sizeof(*node), GFP_ATOMIC);
    if (unlikely(!node))
        return;

    appid = uid % PER_USER_RANGE;

    node->appid = appid;
    node->signature_index = signature_index;

    mutex_lock(&state->uid_policy_mutex);

    if (ksu_is_manager_uid_in_state(state, uid)) {
        mutex_unlock(&state->uid_policy_mutex);
        kfree(node);
        return;
    }

    list_add_tail_rcu(&node->list, &state->manager_appid_list);

    if (READ_ONCE(state->last_manager_appid) == (u16)KSU_INVALID_APPID)
        WRITE_ONCE(state->last_manager_appid, appid);

    ksu_uid_policy_changed(state);
    mutex_unlock(&state->uid_policy_mutex);
    ksu_uid_policy_notify(state);
}

void ksu_unregister_manager(u32 uid)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_manager_node *pos, *tmp;
    bool changed = false;
    u16 appid;

    if (!state || !ksu_is_manager_uid_in_state(state, uid))
        return;

    appid = uid % PER_USER_RANGE;

    mutex_lock(&state->uid_policy_mutex);

    list_for_each_entry_safe (pos, tmp, &state->manager_appid_list, list) {
        if (pos->appid == appid) {
            list_del_rcu(&pos->list);
            kfree_rcu(pos, rcu);
            changed = true;
            break;
        }
    }

    if (changed && READ_ONCE(state->last_manager_appid) == appid) {
        u16 next = KSU_INVALID_APPID;

        if (!list_empty(&state->manager_appid_list))
            next = list_first_entry(&state->manager_appid_list, struct ksu_manager_node, list)->appid;
        WRITE_ONCE(state->last_manager_appid, next);
    }

    if (changed)
        ksu_uid_policy_changed(state);
    mutex_unlock(&state->uid_policy_mutex);

    if (changed)
        ksu_uid_policy_notify(state);
}

void ksu_unregister_manager_by_signature_index(u8 signature_index)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_manager_node *pos, *tmp;
    bool mark_another_manager = false;
    bool changed = false;
    u16 last_each_alive_appid = KSU_INVALID_APPID;

    if (!state)
        return;

    mutex_lock(&state->uid_policy_mutex);

    list_for_each_entry_safe (pos, tmp, &state->manager_appid_list, list) {
        if (pos->signature_index == signature_index) {
            if (pos->appid == READ_ONCE(state->last_manager_appid)) {
                mark_another_manager = true;
            }

            list_del_rcu(&pos->list);
            kfree_rcu(pos, rcu);
            changed = true;
        } else {
            last_each_alive_appid = pos->appid;
        }
    }

    if (mark_another_manager)
        WRITE_ONCE(state->last_manager_appid, last_each_alive_appid);

    if (changed)
        ksu_uid_policy_changed(state);
    mutex_unlock(&state->uid_policy_mutex);

    if (changed)
        ksu_uid_policy_notify(state);
}

static bool clear_managers_locked(struct kernelsu_state *state)
{
    struct ksu_manager_node *pos, *tmp;

    lockdep_assert_held(&state->uid_policy_mutex);
    if (list_empty(&state->manager_appid_list))
        return false;
    list_for_each_entry_safe (pos, tmp, &state->manager_appid_list, list) {
        list_del_rcu(&pos->list);
        kfree_rcu(pos, rcu);
    }
    WRITE_ONCE(state->last_manager_appid, KSU_INVALID_APPID);
    return true;
}

void ksu_unregister_all_manager(void)
{
    struct kernelsu_state *state = ksu_current_state();
    bool changed;

    if (!state)
        return;

    mutex_lock(&state->uid_policy_mutex);
    changed = clear_managers_locked(state);
    if (changed)
        ksu_uid_policy_changed(state);
    mutex_unlock(&state->uid_policy_mutex);

    if (changed)
        ksu_uid_policy_notify(state);
}

void ksu_manager_clear_state(struct kernelsu_state *state)
{
    mutex_lock(&state->uid_policy_mutex);
    clear_managers_locked(state);
    mutex_unlock(&state->uid_policy_mutex);
}

bool ksu_has_manager(void)
{
    struct kernelsu_state *state = ksu_current_state();
    bool empty;

    if (!state)
        return false;

    rcu_read_lock();
    empty = list_empty(&state->manager_appid_list);
    rcu_read_unlock();

    return !empty;
}

int ksu_handle_get_managers_cmd(struct ksu_get_managers_cmd __user *arg, struct ksu_get_managers_cmd *cmd)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_manager_node *pos;
    struct ksu_manager_entry *entries;
    u16 max_allowed = cmd->count;
    int count = 0;
    int copy_count;

    if (!state)
        return -EPERM;

    entries = kcalloc(max_allowed, sizeof(*entries), GFP_KERNEL);
    if (!entries && max_allowed)
        return -ENOMEM;

    rcu_read_lock();
    list_for_each_entry_rcu (pos, &state->manager_appid_list, list) {
        if (count < max_allowed) {
            entries[count].uid = pos->appid;
            entries[count].signature_index = pos->signature_index;
        }

        count++;
    }
    rcu_read_unlock();

    cmd->total_count = count;

    copy_count = min_t(int, count, max_allowed);

    if (copy_count && copy_to_user((char __user *)arg + sizeof(*cmd), entries, copy_count * sizeof(*entries))) {
        kfree(entries);
        return -EFAULT;
    }

    kfree(entries);
    return 0;
}

int ksu_get_manager_signature_index_by_appid(u16 appid)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_manager_node *pos;

    if (!state)
        return -ENODATA;

    rcu_read_lock();
    list_for_each_entry_rcu (pos, &state->manager_appid_list, list) {
        if (pos->appid == appid) {
            int index = pos->signature_index;

            rcu_read_unlock();
            return index;
        }
    }
    rcu_read_unlock();
    return -ENODATA;
}
