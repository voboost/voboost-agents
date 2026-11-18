#ifndef VBC_PW_READBACK_FORWARD_H
#define VBC_PW_READBACK_FORWARD_H
#include "readback.h"
#ifdef __cplusplus
extern "C" {
#endif
/* Call before installing the named interposition. Original ownership/symbol
 * mapping and structural adapter preparation must both have succeeded. */
int   vbc_pw_readback_forward_configure(void *original, VbcPwReadback *);
void *vbc_pw_readback_forward_entry(void);
#ifdef __cplusplus
}
#endif
#endif
