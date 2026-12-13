#ifndef __KSU_H_MANAGER_IDENTITY
#define __KSU_H_MANAGER_IDENTITY

#include <linux/cred.h>
#include <linux/types.h>

#include "compat/kernel_compat.h"

struct kernelsu_state;

#define KSU_SIGNATURE_INDEX_DYNAMIC_MANAGER 255
#define KSU_SIGNATURE_INDEX_KSU_DEBUG 254
#define KSU_SIGNATURE_INDEX_KSU_TOOLKIT 253

#ifdef CONFIG_KSU_DISABLE_MANAGER
static inline void ksu_mark_manager(u32 uid)
{
}

static inline u16 ksu_get_last_manager_appid(void)
{
    return 0;
}

static inline bool is_manager(void)
{
    return ksu_get_uid_t(current_uid()) == 0;
}

static inline bool ksu_is_manager_appid(u16 appid)
{
    return appid == 0;
}

static inline bool ksu_is_manager_uid_in_state(struct kernelsu_state *state, u32 uid)
{
    return state && uid == 0;
}

static inline bool ksu_is_manager_uid(u32 uid)
{
    return uid == 0;
}

static inline bool ksu_register_manager(u32 uid, u8 signature_index)
{
    return true;
}

static inline bool ksu_unregister_manager(u32 uid)
{
    return true;
}

static inline void ksu_unregister_manager_by_signature_index(u8 signature_index)
{
}

static inline int ksu_get_manager_signature_index_by_appid(u16 appid)
{
    return -EOPNOTSUPP;
}

static inline bool ksu_has_manager(void)
{
    return true;
}

static inline void ksu_manager_clear_state(struct kernelsu_state *state)
{
    (void)state;
}
#else
#define PER_USER_RANGE 100000
#define KSU_INVALID_APPID -1

extern void ksu_mark_manager(u32 uid);
extern u16 ksu_get_last_manager_appid(void);
extern bool is_manager(void);
bool ksu_is_manager_appid(u16 appid);
bool ksu_is_manager_uid_in_state(struct kernelsu_state *state, u32 uid);
extern bool ksu_is_manager_uid(u32 uid);
extern void ksu_register_manager(u32 uid, u8 signature_index);
extern void ksu_unregister_manager(u32 uid);
extern void ksu_unregister_manager_by_signature_index(u8 signature_index);
extern void ksu_unregister_all_manager(void);
extern int ksu_get_manager_signature_index_by_appid(u16 appid);
extern bool ksu_has_manager(void);
extern void ksu_manager_clear_state(struct kernelsu_state *state);
#endif

#endif
