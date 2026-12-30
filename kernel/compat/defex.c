#include "compat/jailbreak.h"

#ifdef KSU_SAMSUNG_LATELOAD_COMPAT
#include "infra/symbol_resolver.h"
#include "klog.h"

static void *defex_enforce_fn;
static bool defex_patched;
static int defex_allow(void)
{
    return 0;
}

void defex_jb_init(void)
{
    void *new_fn = defex_allow;

    defex_enforce_fn = (void *)ksu_resolve_symbol_for_functable_hook("task_defex_enforce");
    if (!defex_enforce_fn)
        return;

    if (ksu_rkp_branch_patch(&defex_enforce_fn, &new_fn)) {
        pr_warn("KSU: DEFEX patch failed\n");
        return;
    }
    defex_patched = true;
    pr_info("KSU: Samsung DEFEX detected\n");
}

void defex_jb_exit(void)
{
    if (defex_patched) {
        if (ksu_rkp_branch_patch(&defex_enforce_fn, &defex_enforce_fn))
            pr_err("KSU: DEFEX restore failed\n");
        else
            defex_patched = false;
    }
}
#endif /* KSU_SAMSUNG_LATELOAD_COMPAT */
