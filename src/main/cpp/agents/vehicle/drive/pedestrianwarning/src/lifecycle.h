#ifndef VBC_PW_LIFECYCLE_H
#define VBC_PW_LIFECYCLE_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {
    VBC_PW_DELAY_OPEN      = 1,
    VBC_PW_OPERATION_OPEN  = 2,
    VBC_PW_OPERATION_CLOSE = 3,
    VBC_PW_SOUND_READ      = 4
};
enum {
    VBC_PW_LIFECYCLE_A9_STATE  = 1,
    VBC_PW_LIFECYCLE_A11_POWER = 2
};
typedef struct {
    uint32_t size, valid;
    uint64_t epoch, context;
    int32_t  power, autocheck;
    uint32_t family, normal_operation;
} VbcPwLifecycle;
int vbc_pw_lifecycle_family(uint32_t family);
/* Called only around actual named OEM methods; never from desired config. */
void vbc_pw_lifecycle_reset(const void *context);
/* Named init/exit boundaries retain identity but invalidate every learned value. */
void vbc_pw_lifecycle_epoch(void);
/* Untyped bulk mutation has no proven value representation. */
void vbc_pw_lifecycle_unknown(const void *context);
void vbc_pw_lifecycle_begin(uint32_t marker, uint64_t thread);
void vbc_pw_lifecycle_end(uint32_t marker, uint64_t thread);
void vbc_pw_lifecycle_integer(const void *context, uint32_t key, int32_t value, uint64_t thread);
void vbc_pw_lifecycle_other_type(const void *context, uint32_t key);
void vbc_pw_lifecycle_read(const void *context, uint32_t key, uint64_t thread);
/* Separate successful typed getter result. An observed write/call never proves
 * the stored value: a void OEM update may fail its internal mutex silently. */
void vbc_pw_lifecycle_readback(const void *context, uint32_t key, uint32_t valid, int32_t value,
                               uint64_t thread);
int  vbc_pw_lifecycle_integer_key(const void *context, uint32_t key);
void vbc_pw_lifecycle_pending(const void *context, uint32_t key);
int  vbc_pw_lifecycle_snapshot(VbcPwLifecycle *out);
#ifdef __cplusplus
}
#endif
#endif
