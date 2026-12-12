#ifndef KSU_EVENT_QUEUE_H
#define KSU_EVENT_QUEUE_H

#include <linux/gfp.h>
#include <linux/list.h>
#include <linux/spinlock.h>
#include <linux/types.h>

#define KSU_EVENT_RECORD_FLAG_INTERNAL (1U << 0)
#define KSU_EVENT_QUEUE_TYPE_DROPPED ((__u16)0xFFFF)

struct ksu_event_record_hdr {
    __u16 type;
    __u16 flags;
    __u32 len;
    __u64 seq;
    __u64 ts_ns;
};

struct ksu_event_queue_dropped_info {
    __u64 dropped;
    __u64 first_seq;
    __u64 last_seq;
};

struct ksu_event_queue {
    spinlock_t lock;
    struct list_head pending;
    __u32 queued;
    __u32 max_queued;
    __u32 max_payload_len;
    __u64 next_seq;
    __u64 dropped_pending;
    __u64 dropped_first_seq;
    __u64 dropped_last_seq;
};

void ksu_event_queue_init(struct ksu_event_queue *queue, __u32 max_queued, __u32 max_payload_len);
void ksu_event_queue_destroy(struct ksu_event_queue *queue);

int ksu_event_queue_push(struct ksu_event_queue *queue, __u16 type, __u16 flags, const void *payload, __u32 len,
                         gfp_t gfp);
void ksu_event_queue_drop(struct ksu_event_queue *queue);

/* A single consumer calls this. The writer returns zero or a negative errno. */
int ksu_event_queue_write_one(struct ksu_event_queue *queue, int (*write)(void *, const void *, size_t), void *ctx);

#endif // KSU_EVENT_QUEUE_H
