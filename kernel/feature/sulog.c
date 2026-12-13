#include <linux/cache.h>
#include <linux/version.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(4, 14, 0)
#include <linux/compiler_types.h>
#endif

#include "feature/sulog.h"
#include "infra/ksu_state.h"
#include "klog.h" // IWYU pragma: keep
#include "policy/feature.h"
#include "sulog/fd.h"

static int sulog_feature_get(u64 *value)
{
    struct kernelsu_state *state = ksu_current_state();

    if (!state)
        return -EPERM;

    *value = READ_ONCE(state->sulog_enabled) ? 1 : 0;
    return 0;
}

static int sulog_feature_set(u64 value)
{
    struct kernelsu_state *state = ksu_current_state();
    bool enable = value != 0;

    if (!state)
        return -EPERM;

    WRITE_ONCE(state->sulog_enabled, enable);
    pr_info("sulog: set to %d\n", enable);
    return 0;
}

static const struct ksu_feature_handler sulog_handler = {
    .feature_id = KSU_FEATURE_SULOG,
    .name = "sulog",
    .get_handler = sulog_feature_get,
    .set_handler = sulog_feature_set,
};

bool ksu_sulog_is_enabled(void)
{
    struct kernelsu_state *state = ksu_current_state();

    return state && READ_ONCE(state->sulog_enabled);
}

void __init ksu_sulog_init(void)
{
    int ret;

    ksu_sulog_fd_init();

    ret = ksu_register_feature_handler(&sulog_handler);
    if (ret)
        pr_err("Failed to register sulog feature handler\n");
}

void __exit ksu_sulog_exit(void)
{
    ksu_unregister_feature_handler(KSU_FEATURE_SULOG);
}
