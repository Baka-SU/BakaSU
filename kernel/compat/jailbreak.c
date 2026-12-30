#include "compat/jailbreak.h"

#ifdef KSU_SAMSUNG_LATELOAD_COMPAT
#include <linux/jump_label.h>


void kdp_jb_init(void);
void kdp_jb_exit(void);
void rkp_jb_init(void);
void rkp_jb_exit(void);
void defex_jb_init(void);
void defex_jb_exit(void);

int init_jailbreak(void)
{
    kdp_jb_init();
    rkp_jb_init();
    defex_jb_init();
    return 0;
}

void exit_jailbreak(void)
{
    defex_jb_exit();
    kdp_jb_exit();
    rkp_jb_exit();
}
#endif /* KSU_SAMSUNG_LATELOAD_COMPAT */
