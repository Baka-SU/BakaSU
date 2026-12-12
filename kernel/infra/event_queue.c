#include <linux/ktime.h>
#include <linux/list.h>
#include <linux/slab.h>
#include <linux/spinlock.h>
#include <linux/string.h>

#include "infra/event_queue.h"
#include "compat/kernel_compat.h"

struct ksu_event_queue_node {
    struct list_head list;
    struct ksu_event_record_hdr hdr;
    __u8 payload[];
};

static size_t ksu_event_queue_record_size(__u32 payload_len)
{
    return sizeof(struct ksu_event_record_hdr) + payload_len;
}

static void ksu_event_queue_note_drop_locked(struct ksu_event_queue *queue, __u64 seq)
{
    if (!queue->dropped_pending) {
        queue->dropped_first_seq = seq;
    }
    queue->dropped_pending++;
    queue->dropped_last_seq = seq;
}

void ksu_event_queue_init(struct ksu_event_queue *queue, __u32 max_queued, __u32 max_payload_len)
{
    spin_lock_init(&queue->lock);
    INIT_LIST_HEAD(&queue->pending);
    queue->queued = 0;
    queue->max_queued = max_queued;
    queue->max_payload_len = max_payload_len;
    queue->next_seq = 1;
    queue->dropped_pending = 0;
    queue->dropped_first_seq = 0;
    queue->dropped_last_seq = 0;
}

void ksu_event_queue_destroy(struct ksu_event_queue *queue)
{
    struct ksu_event_queue_node *node, *tmp;
    unsigned long irq_flags;

    spin_lock_irqsave(&queue->lock, irq_flags);
    list_for_each_entry_safe (node, tmp, &queue->pending, list) {
        list_del(&node->list);
        kfree(node);
    }
    queue->queued = 0;
    queue->dropped_pending = 0;
    queue->dropped_first_seq = 0;
    queue->dropped_last_seq = 0;
    spin_unlock_irqrestore(&queue->lock, irq_flags);
}

int ksu_event_queue_push(struct ksu_event_queue *queue, __u16 type, __u16 flags, const void *payload, __u32 len,
                         gfp_t gfp)
{
    struct ksu_event_queue_node *node = NULL;
    unsigned long irq_flags;
    __u64 seq;
    int ret = 0;

    if (len > queue->max_payload_len) {
        return -EMSGSIZE;
    }

    if (len && !payload) {
        return -EINVAL;
    }

    node = kmalloc(struct_size(node, payload, len), gfp);

    if (node) {
        INIT_LIST_HEAD(&node->list);
        node->hdr.type = type;
        node->hdr.flags = flags;
        node->hdr.len = len;
        node->hdr.ts_ns = 0;
        node->hdr.seq = 0;

        if (len) {
            memcpy(node->payload, payload, len);
        }
    }

    spin_lock_irqsave(&queue->lock, irq_flags);
    seq = queue->next_seq++;
    if (!node || (queue->max_queued && queue->queued >= queue->max_queued)) {
        ksu_event_queue_note_drop_locked(queue, seq);
        ret = node ? -ENOSPC : -ENOMEM;
        goto out_unlock;
    }

    node->hdr.seq = seq;
    node->hdr.ts_ns = ktime_get_ns();
    list_add_tail(&node->list, &queue->pending);
    queue->queued++;

out_unlock:
    spin_unlock_irqrestore(&queue->lock, irq_flags);

    if (ret && node) {
        kfree(node);
    }

    return ret;
}

void ksu_event_queue_drop(struct ksu_event_queue *queue)
{
    unsigned long irq_flags;
    __u64 seq;

    spin_lock_irqsave(&queue->lock, irq_flags);
    seq = queue->next_seq++;
    ksu_event_queue_note_drop_locked(queue, seq);
    spin_unlock_irqrestore(&queue->lock, irq_flags);
}

int ksu_event_queue_write_one(struct ksu_event_queue *queue, int (*write)(void *, const void *, size_t), void *ctx)
{
    struct {
        struct ksu_event_record_hdr hdr;
        struct ksu_event_queue_dropped_info info;
    } dropped;
    struct ksu_event_queue_node *node;
    unsigned long irq_flags;
    int ret;

    spin_lock_irqsave(&queue->lock, irq_flags);
    if (queue->dropped_pending) {
        dropped.hdr.type = KSU_EVENT_QUEUE_TYPE_DROPPED;
        dropped.hdr.flags = KSU_EVENT_RECORD_FLAG_INTERNAL;
        dropped.hdr.len = sizeof(dropped.info);
        dropped.hdr.seq = queue->dropped_first_seq;
        dropped.hdr.ts_ns = ktime_get_ns();
        dropped.info.dropped = queue->dropped_pending;
        dropped.info.first_seq = queue->dropped_first_seq;
        dropped.info.last_seq = queue->dropped_last_seq;
        queue->dropped_pending = 0;
        spin_unlock_irqrestore(&queue->lock, irq_flags);

        ret = write(ctx, &dropped, sizeof(dropped));
        if (ret) {
            spin_lock_irqsave(&queue->lock, irq_flags);
            if (!queue->dropped_pending)
                queue->dropped_last_seq = dropped.info.last_seq;
            queue->dropped_first_seq = dropped.info.first_seq;
            queue->dropped_pending += dropped.info.dropped;
            spin_unlock_irqrestore(&queue->lock, irq_flags);
        }
        return ret ? ret : 1;
    }

    if (list_empty(&queue->pending)) {
        spin_unlock_irqrestore(&queue->lock, irq_flags);
        return 0;
    }
    node = list_first_entry(&queue->pending, struct ksu_event_queue_node, list);
    spin_unlock_irqrestore(&queue->lock, irq_flags);

    ret = write(ctx, &node->hdr, ksu_event_queue_record_size(node->hdr.len));
    if (ret)
        return ret;

    spin_lock_irqsave(&queue->lock, irq_flags);
    list_del(&node->list);
    queue->queued--;
    spin_unlock_irqrestore(&queue->lock, irq_flags);
    kfree(node);
    return 1;
}
