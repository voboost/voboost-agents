#ifndef VBC_PW_BACKEND_H
#define VBC_PW_BACKEND_H
#include "mask.h"
#ifdef __cplusplus
extern "C" {
#endif
typedef void *(*VbcPwResolve)(const char *, const char *);
/* Optional preload seam: root calls on admitted owner's UI frame after OEM
 * update. No digest admission. Missing symbols/types/owner/node deny mutation. */
int vbc_pw_backend_prepare(VbcPwResolve, int (*on_ui_thread)(void));
const char *vbc_pw_backend_reason(void);
int vbc_pw_backend_frame(const VbcPwMaskFrame *);
/* Screen identity is obtained inside the GNU exception boundary from the
 * currently pinned OEM owner. Caller must not reconstruct Shared C++ ABI. */
int vbc_pw_backend_owner_tick(const VbcPwMaskFrame *owner);
int vbc_pw_backend_stop(void);
#ifdef VBC_PW_HOST_TEST
void vbc_pw_backend_test_reader(int (*reader)(const void *, void *, uint32_t));
#endif
#ifdef __cplusplus
}
#endif
#endif
