#include <linux/cred.h>
#include <linux/fdtable.h>
#include <linux/file.h>
#include <linux/fs.h>
#include <linux/jiffies.h>
#include <linux/limits.h>
#include <linux/mutex.h>
#include <linux/pipe_fs_i.h>
#include <linux/poll.h>
#include <linux/version.h>
#include <linux/workqueue.h>

#include "compat/kernel_compat.h"
#include "infra/event_queue.h"
#include "infra/symbol_resolver.h"
#include "klog.h"
#include "infra/ksu_state.h"
#include "sulog/fd.h"

#define SULOG_FLUSH_BATCH 64
#define SULOG_FLUSH_RETRY_MS 50

#ifdef MODULE
static typeof(&create_pipe_files) sulog_create_pipe_files;
#endif

static int ksu_sulog_write_record(void *ctx, const void *record, size_t size)
{
    struct file *file = ctx;
    loff_t pos = 0;
    ssize_t written;

    if (WARN_ON_ONCE(size > PIPE_BUF))
        return -EMSGSIZE;

    written = ksu_kernel_write_compat(file, record, size, &pos);
    if (written < 0)
        return written;
    return written == size ? 0 : -EIO;
}

void ksu_sulog_schedule_flush(struct ksu_sulog *log)
{
    if (READ_ONCE(log->writer))
        schedule_delayed_work(&log->flush_work, 0);
}

static void ksu_sulog_flush(struct work_struct *work)
{
    struct ksu_sulog *log = container_of(work, struct ksu_sulog, flush_work.work);
    const struct cred *old_cred;
    struct file *writer;
    int ret = 0;
    int i;

    mutex_lock(&log->lock);
    writer = log->writer;
    if (!writer)
        goto out_unlock;

    old_cred = override_creds(writer->f_cred);
    for (i = 0; i < SULOG_FLUSH_BATCH; i++) {
        ret = ksu_event_queue_write_one(&log->queue, ksu_sulog_write_record, writer);
        if (ret <= 0)
            break;
    }
    revert_creds(old_cred);

    if (ret == -EAGAIN || ret == -ENOMEM) {
        // The pipe has no callback into KernelSU when space becomes available.
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 0, 0)
        mod_delayed_work(system_wq, &log->flush_work, msecs_to_jiffies(SULOG_FLUSH_RETRY_MS));
#else
        schedule_delayed_work(&log->flush_work, msecs_to_jiffies(SULOG_FLUSH_RETRY_MS));
#endif
    } else if (ret < 0) {
        if (ret != -EPIPE)
            pr_warn_ratelimited("sulog: pipe write failed: %d\n", ret);
        WRITE_ONCE(log->writer, NULL);
        fput(writer);
    } else if (ret > 0) {
        ksu_sulog_schedule_flush(log);
    }

out_unlock:
    mutex_unlock(&log->lock);
}

int __nocfi ksu_install_sulog_fd(void)
{
    struct kernelsu_state *state = ksu_current_state();
    struct ksu_sulog *log;
    struct file *pipe[2];
    int fd, ret;

    if (!state)
        return -EPERM;
    log = &state->sulog;

#ifdef MODULE
    if (!sulog_create_pipe_files)
        return -EOPNOTSUPP;
#endif

    mutex_lock(&log->lock);
    if (log->writer) {
        if (!(log->writer->f_op->poll(log->writer, NULL) & POLLERR)) {
            fd = -EBUSY;
            goto out_unlock;
        }
        fput(log->writer);
        WRITE_ONCE(log->writer, NULL);
    }

    fd = get_unused_fd_flags(O_CLOEXEC);
    if (fd < 0)
        goto out_unlock;

    // Packet mode preserves one complete record per read. The reader uses
    // the kernel pipe operations, so holding it cannot pin this module.
#ifdef MODULE
    ret = sulog_create_pipe_files(pipe, O_DIRECT | O_NONBLOCK);
#else
    ret = create_pipe_files(pipe, O_DIRECT | O_NONBLOCK);
#endif
    if (ret) {
        put_unused_fd(fd);
        fd = ret;
        goto out_unlock;
    }

    fd_install(fd, pipe[0]);
    WRITE_ONCE(log->writer, pipe[1]);
    ksu_sulog_schedule_flush(log);

out_unlock:
    mutex_unlock(&log->lock);
    return fd;
}

void __init ksu_sulog_fd_init(void)
{
#ifdef MODULE
    sulog_create_pipe_files = ksu_resolve_symbol_for_functable_hook("create_pipe_files");
    if (!sulog_create_pipe_files)
        pr_warn("sulog: pipe creation unavailable\n");
#endif
}

void ksu_sulog_state_init(struct ksu_sulog *log)
{
    mutex_init(&log->lock);
    INIT_DELAYED_WORK(&log->flush_work, ksu_sulog_flush);
    ksu_event_queue_init(&log->queue, KSU_SULOG_MAX_QUEUED, KSU_SULOG_MAX_PAYLOAD_LEN);
}

void ksu_sulog_state_destroy(struct ksu_sulog *log)
{
    struct file *writer;

    mutex_lock(&log->lock);
    writer = log->writer;
    WRITE_ONCE(log->writer, NULL);
    mutex_unlock(&log->lock);

    cancel_delayed_work_sync(&log->flush_work);
    if (writer)
        fput(writer);
    ksu_event_queue_destroy(&log->queue);
}
