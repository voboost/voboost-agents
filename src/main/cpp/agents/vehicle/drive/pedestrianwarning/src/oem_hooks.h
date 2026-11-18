#ifndef VBC_PW_OEM_HOOKS_H
#define VBC_PW_OEM_HOOKS_H
#include "readback.h"
#ifdef __cplusplus
extern "C" {
#endif
#define VBC_PW_RETURN_VOID 9u
typedef struct {
    const char *method;
    void       *entry;
} VbcPwOemHook;
/* bind must structurally prove the method's ABI and pin the actual mapped OEM
 * owner, returning its original address. It must not use firmware hashes or an
 * address detached from that owner. Missing/stripped/unsupported => reject.
 * This table is offline only: no mangled OEM exports or live patching here. */
typedef int (*VbcPwBindOriginal)(void *user, const char *method, uint32_t return_kind,
                                 void **original);
int                 vbc_pw_oem_hooks_prepare(uint32_t family, VbcPwBindOriginal, void *user,
                                             uint64_t (*thread_identity)(void));
const VbcPwOemHook *vbc_pw_oem_hooks(uint32_t *count);
#ifdef __cplusplus
}
#endif
#endif
