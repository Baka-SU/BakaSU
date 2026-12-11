#include <linux/slab.h>
#include <linux/rculist.h>
#include <linux/uaccess.h>
#include <linux/cred.h>
#include <linux/sched.h>
#include "manager_identity.h"
#include "policy/uid_policy.h"
#include "ksu.h"
#include "uapi/supercall.h"
#include "compat/kernel_compat.h"

u16 ksu_last_manager_appid = KSU_INVALID_APPID;

struct ksu_manager_node {
    u8 signature_index;
    u16 appid;
    struct list_head list;
    struct rcu_head rcu;
};

static LIST_HEAD(ksu_manager_appid_list);
static DEFINE_SPINLOCK(ksu_manager_list_write_lock);

bool ksu_is_manager_appid(u16 appid)
{
    bool found = false;
    struct ksu_manager_node *pos;

    rcu_read_lock();
    list_for_each_entry_rcu (pos, &ksu_manager_appid_list, list) {
        if (pos->appid == appid) {
            found = true;
            break;
        }
    }
    rcu_read_unlock();

    return found;
}

bool ksu_is_manager_uid(u32 uid)
{
    u16 appid = uid % PER_USER_RANGE;

    return ksu_is_manager_appid(appid);
}

bool is_manager(void)
{
    return ksu_is_manager_uid(ksu_get_uid_t(current_uid()));
}

void ksu_register_manager(u32 uid, u8 signature_index)
{
    struct ksu_manager_node *node;
    u16 appid;

    if (ksu_is_manager_uid(uid))
        return;

    node = kzalloc(sizeof(*node), GFP_ATOMIC);
    if (unlikely(!node))
        return;

    appid = uid % PER_USER_RANGE;

    node->appid = appid;
    node->signature_index = signature_index;

    mutex_lock(&ksu_uid_policy_mutex);
    spin_lock(&ksu_manager_list_write_lock);

    if (ksu_is_manager_uid(uid)) {
        spin_unlock(&ksu_manager_list_write_lock);
        mutex_unlock(&ksu_uid_policy_mutex);
        kfree(node);
        return;
    }

    list_add_tail_rcu(&node->list, &ksu_manager_appid_list);

    spin_unlock(&ksu_manager_list_write_lock);

    if (READ_ONCE(ksu_last_manager_appid) == (u16)KSU_INVALID_APPID)
        WRITE_ONCE(ksu_last_manager_appid, appid);

    ksu_uid_policy_changed();
    mutex_unlock(&ksu_uid_policy_mutex);
    ksu_uid_policy_notify();
    return;
}

void ksu_unregister_manager(u32 uid)
{
    struct ksu_manager_node *node, *pos, *tmp;
    bool mark_another_manager = false;
    bool changed = false;

    if (!ksu_is_manager_uid(uid))
        return;

    u16 appid = uid % PER_USER_RANGE;

    mutex_lock(&ksu_uid_policy_mutex);

    if (READ_ONCE(ksu_last_manager_appid) == appid)
        mark_another_manager = true;

    spin_lock(&ksu_manager_list_write_lock);

    list_for_each_entry_safe (pos, tmp, &ksu_manager_appid_list, list) {
        if (pos->appid == appid) {
            list_del_rcu(&pos->list);
            kfree_rcu(pos, rcu);
            changed = true;
            break;
        }

        if (mark_another_manager) {
            WRITE_ONCE(ksu_last_manager_appid, pos->appid);
            mark_another_manager = false;
        }
    }

    spin_unlock(&ksu_manager_list_write_lock);

    if (mark_another_manager)
        WRITE_ONCE(ksu_last_manager_appid, KSU_INVALID_APPID);

    if (changed)
        ksu_uid_policy_changed();
    mutex_unlock(&ksu_uid_policy_mutex);

    if (changed)
        ksu_uid_policy_notify();
    return;
}

void ksu_unregister_manager_by_signature_index(u8 signature_index)
{
    struct ksu_manager_node *node, *pos, *tmp;
    bool mark_another_manager = false;
    bool changed = false;
    u16 last_each_alive_appid = KSU_INVALID_APPID;

    mutex_lock(&ksu_uid_policy_mutex);
    spin_lock(&ksu_manager_list_write_lock);

    list_for_each_entry_safe (pos, tmp, &ksu_manager_appid_list, list) {
        if (pos->signature_index == signature_index) {
            if (pos->appid == READ_ONCE(ksu_last_manager_appid)) {
                mark_another_manager = true;
            }

            list_del_rcu(&pos->list);
            kfree_rcu(pos, rcu);
            changed = true;
        } else {
            last_each_alive_appid = pos->appid;
        }
    }

    spin_unlock(&ksu_manager_list_write_lock);

    if (mark_another_manager)
        WRITE_ONCE(ksu_last_manager_appid, last_each_alive_appid);

    if (changed)
        ksu_uid_policy_changed();
    mutex_unlock(&ksu_uid_policy_mutex);

    if (changed)
        ksu_uid_policy_notify();
}

void ksu_unregister_all_manager(void)
{
    struct ksu_manager_node *node, *pos, *tmp;
    bool changed = false;

    mutex_lock(&ksu_uid_policy_mutex);
    spin_lock(&ksu_manager_list_write_lock);

    list_for_each_entry_safe (pos, tmp, &ksu_manager_appid_list, list) {
        list_del_rcu(&pos->list);
        kfree_rcu(pos, rcu);
        changed = true;
    }

    spin_unlock(&ksu_manager_list_write_lock);

    if (changed) {
        WRITE_ONCE(ksu_last_manager_appid, KSU_INVALID_APPID);
        ksu_uid_policy_changed();
    }
    mutex_unlock(&ksu_uid_policy_mutex);

    if (changed)
        ksu_uid_policy_notify();
}

bool ksu_has_manager(void)
{
    bool empty;

    rcu_read_lock();
    empty = list_empty(&ksu_manager_appid_list);
    rcu_read_unlock();

    return !empty;
}

int ksu_handle_get_managers_cmd(struct ksu_get_managers_cmd __user *arg, struct ksu_get_managers_cmd *cmd)
{
    struct ksu_manager_node *pos;
    struct ksu_manager_entry *entries;
    u16 max_allowed = cmd->count;
    int count = 0;
    int copy_count;

    entries = kcalloc(max_allowed, sizeof(*entries), GFP_KERNEL);
    if (!entries && max_allowed)
        return -ENOMEM;

    rcu_read_lock();
    list_for_each_entry_rcu (pos, &ksu_manager_appid_list, list) {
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
    struct ksu_manager_node *pos;

    rcu_read_lock();
    list_for_each_entry_rcu (pos, &ksu_manager_appid_list, list) {
        if (pos->appid == appid) {
            rcu_read_unlock();
            return pos->signature_index;
        }
    }
    rcu_read_unlock();
    return -ENODATA;
}
