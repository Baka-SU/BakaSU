#ifndef __KSU_H_UID_POLICY
#define __KSU_H_UID_POLICY

#include <linux/mutex.h>
#include <linux/types.h>
#include <linux/uaccess.h>

struct kernelsu_state;

u64 ksu_uid_policy_generation(struct kernelsu_state *state);
/* Caller holds state->uid_policy_mutex. Wake readers after releasing it. */
void ksu_uid_policy_changed(struct kernelsu_state *state);
void ksu_uid_policy_notify(struct kernelsu_state *state);

int ksu_uid_policy_get_snapshot(void __user *arg);
int ksu_uid_policy_get_event_fd(void __user *arg);

#endif
