#ifndef __KSU_STATIC_CALL_H
#define __KSU_STATIC_CALL_H

#include <linux/compiler.h>
#include <linux/version.h>

#ifdef CONFIG_HAVE_STATIC_CALL
#include <linux/static_call.h>

#define KSU_DEFINE_STATIC_CALL(name, ret, ...)                                                                         \
    extern ret __ksu_sc_proto_##name(__VA_ARGS__);                                                                     \
    DEFINE_STATIC_CALL_NULL(name, __ksu_sc_proto_##name)

#define ksu_static_call_update(name, fn) static_call_update(name, (typeof(&STATIC_CALL_TRAMP(name)))(fn))
#ifdef static_call_query
#define ksu_static_call_query(name) static_call_query(name)
#else
#define ksu_static_call_query(name) READ_ONCE(STATIC_CALL_KEY(name).func)
#endif
#define ksu_static_call_ready(name) (ksu_static_call_query(name) != NULL)
#define ksu_static_call(name) static_call(name)
#define ksu_static_call_cond(name, ...) static_call_cond(name)(__VA_ARGS__)

#else /* !CONFIG_HAVE_STATIC_CALL */

#define KSU_DEFINE_STATIC_CALL(name, ret, ...) static ret (*__ksu_sc_fn_##name)(__VA_ARGS__) = NULL

#define ksu_static_call_update(name, fn) WRITE_ONCE(__ksu_sc_fn_##name, (typeof(__ksu_sc_fn_##name))(fn))
#define ksu_static_call_query(name) READ_ONCE(__ksu_sc_fn_##name)
#define ksu_static_call_ready(name) (READ_ONCE(__ksu_sc_fn_##name) != NULL)
#define ksu_static_call(name) (__ksu_sc_fn_##name)
#define ksu_static_call_cond(name, ...)                                                                                \
    do {                                                                                                               \
        typeof(__ksu_sc_fn_##name) __ksu_fn = READ_ONCE(__ksu_sc_fn_##name);                                           \
        if (__ksu_fn)                                                                                                  \
            __ksu_fn(__VA_ARGS__);                                                                                     \
    } while (0)

#endif /* CONFIG_HAVE_STATIC_CALL */

#endif /* __KSU_STATIC_CALL_H */
