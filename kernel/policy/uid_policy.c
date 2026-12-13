#include <linux/anon_inodes.h>
#include <linux/atomic.h>
#include <linux/err.h>
#include <linux/file.h>
#include <linux/fs.h>
#include <linux/limits.h>
#include <linux/mm.h>
#include <linux/poll.h>
#include <linux/slab.h>
#include <linux/uaccess.h>
#include <linux/vmalloc.h>

#include "compat/kernel_compat.h"
#include "infra/ksu_state.h"
#include "policy/allowlist.h"
#include "policy/uid_policy.h"
#include "uapi/supercall.h"

struct uid_policy_reader {
    struct mutex read_mutex;
    atomic64_t generation;
    struct kernelsu_state *state;
};

u64 ksu_uid_policy_generation(struct kernelsu_state *state)
{
    if (!state)
        return 0;
    return atomic64_read(&state->policy_generation);
}

void ksu_uid_policy_changed(struct kernelsu_state *state)
{
    lockdep_assert_held(&state->uid_policy_mutex);
    atomic64_inc(&state->policy_generation);
}

void ksu_uid_policy_notify(struct kernelsu_state *state)
{
    wake_up_interruptible_poll(&state->policy_wait, EPOLLIN | EPOLLRDNORM);
}

int ksu_uid_policy_get_snapshot(void __user *arg)
{
    struct ksu_get_uid_policy_snapshot_cmd cmd;
    struct ksu_uid_policy *entries = NULL;
    u32 capacity;
    int ret;

    if (copy_from_user(&cmd, arg, sizeof(cmd)))
        return -EFAULT;
    if (cmd.reserved[0] || cmd.reserved[1] || cmd.reserved[2])
        return -EINVAL;

    /* The profile table has at most U16_MAX entries. Bound user allocations. */
    capacity = min_t(u32, cmd.capacity, U16_MAX);
    if (capacity) {
        entries = vmalloc(capacity * sizeof(*entries));
        if (!entries)
            return -ENOMEM;
    }

    ret = ksu_get_uid_policy_snapshot(&cmd, entries);
    if (!ret && cmd.count && copy_to_user((void __user *)(uintptr_t)cmd.entries, entries, cmd.count * sizeof(*entries)))
        ret = -EFAULT;
    if ((!ret || ret == -ENOSPC) && copy_to_user(arg, &cmd, sizeof(cmd)))
        ret = -EFAULT;

    vfree(entries);
    return ret;
}

static bool uid_policy_reader_ready(struct uid_policy_reader *reader)
{
    return ksu_uid_policy_generation(reader->state) != atomic64_read(&reader->generation);
}

static ssize_t uid_policy_read(struct file *file, char __user *buf, size_t count, loff_t *ppos)
{
    struct uid_policy_reader *reader = file->private_data;
    struct ksu_uid_policy_event event;
    int ret;

    if (reader->state != ksu_current_state())
        return -EPERM;
    if (!count)
        return 0;
    if (count < sizeof(event))
        return -EINVAL;

    if (file->f_flags & O_NONBLOCK) {
        if (!mutex_trylock(&reader->read_mutex))
            return -EAGAIN;
    } else {
        ret = mutex_lock_interruptible(&reader->read_mutex);
        if (ret)
            return ret;
    }

    while (!uid_policy_reader_ready(reader)) {
        if (file->f_flags & O_NONBLOCK) {
            ret = -EAGAIN;
            goto out;
        }
        ret = wait_event_interruptible(reader->state->policy_wait, uid_policy_reader_ready(reader));
        if (ret)
            goto out;
    }

    event.generation = ksu_uid_policy_generation(reader->state);
    if (copy_to_user(buf, &event, sizeof(event))) {
        ret = -EFAULT;
        goto out;
    }

    /* A change during copy_to_user must remain visible to the next read. */
    atomic64_set(&reader->generation, event.generation);
    ret = sizeof(event);
out:
    mutex_unlock(&reader->read_mutex);
    return ret;
}

// typedef unsigned __bitwise __poll_t;
static unsigned __bitwise uid_policy_poll(struct file *file, poll_table *wait)
{
    struct uid_policy_reader *reader = file->private_data;

    if (reader->state != ksu_current_state())
        return EPOLLERR;
    poll_wait(file, &reader->state->policy_wait, wait);
    return uid_policy_reader_ready(reader) ? EPOLLIN | EPOLLRDNORM : 0;
}

static int uid_policy_release(struct inode *inode, struct file *file)
{
    struct uid_policy_reader *reader = file->private_data;

    ksu_state_put(reader->state);
    kfree(reader);
    return 0;
}

static const struct file_operations uid_policy_fops = {
    .owner = THIS_MODULE,
    .read = uid_policy_read,
    .poll = uid_policy_poll,
    .release = uid_policy_release,
};

int ksu_uid_policy_get_event_fd(void __user *arg)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_get_uid_policy_event_fd_cmd cmd;
    struct uid_policy_reader *reader;
    int fd;

    if (!state)
        return -EPERM;

    if (copy_from_user(&cmd, arg, sizeof(cmd)))
        return -EFAULT;
    if (cmd.flags || cmd.reserved || cmd.generation > ksu_uid_policy_generation(state))
        return -EINVAL;

    reader = kzalloc(sizeof(*reader), GFP_KERNEL);
    if (!reader)
        return -ENOMEM;
    mutex_init(&reader->read_mutex);
    atomic64_set(&reader->generation, cmd.generation);
    ksu_state_get(state);
    reader->state = state;

    fd = anon_inode_getfd("[ksu_uid_policy]", &uid_policy_fops, reader, O_RDONLY | O_CLOEXEC | O_NONBLOCK);
    if (fd < 0) {
        ksu_state_put(state);
        kfree(reader);
    }
    return fd;
}
