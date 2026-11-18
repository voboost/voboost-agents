#ifndef VBC_PW_READBACK_LIFECYCLE_H
#define VBC_PW_READBACK_LIFECYCLE_H
#include "readback.h"
#ifdef __cplusplus
extern "C" {
#endif
typedef struct {
    uint32_t size;
    void    *probe_user;
    int (*probe)(void *, const char *, const char *, const char *, VbcPwTypeField *);
    uint64_t (*thread_identity)(void);
} VbcPwReadbackLifecycle;
/* Bridge storage and its trusted probe owner must outlive the installed getter.
 * It never fabricates lifecycle values from desired config or typed writes. */
int vbc_pw_readback_lifecycle(VbcPwReadbackLifecycle *, uint64_t (*thread_identity)(void),
                              const VbcPwReadbackApi *structural, VbcPwReadbackApi *out);
#ifdef __cplusplus
}
#endif
#endif
