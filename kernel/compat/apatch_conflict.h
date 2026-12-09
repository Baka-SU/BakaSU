#include "uapi/supercall.h"

extern u8 kernel_patch_type;
extern void ksu_stop_apatch_conflict_check(void);
void ksu_start_apatch_conflict_check(void);
