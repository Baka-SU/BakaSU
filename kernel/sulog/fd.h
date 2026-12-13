#ifndef __KSU_H_SULOG_FD
#define __KSU_H_SULOG_FD

#include <linux/mutex.h>
#include <linux/workqueue.h>
#include "infra/event_queue.h"

#define KSU_SULOG_MAX_QUEUED 256U
#define KSU_SULOG_MAX_PAYLOAD_LEN 2048U

struct ksu_sulog {
    struct ksu_event_queue queue;
    struct mutex lock;
    struct file *writer;
    struct delayed_work flush_work;
};

int ksu_install_sulog_fd(void);
void ksu_sulog_schedule_flush(struct ksu_sulog *log);
void ksu_sulog_fd_init(void);
void ksu_sulog_state_init(struct ksu_sulog *log);
void ksu_sulog_state_destroy(struct ksu_sulog *log);

#endif
