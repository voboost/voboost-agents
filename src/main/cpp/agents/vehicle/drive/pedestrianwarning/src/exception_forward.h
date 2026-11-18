#ifndef VBC_PW_EXCEPTION_FORWARD_H
#define VBC_PW_EXCEPTION_FORWARD_H
#include "backend.h"
#include "voboost_gnu_exception_host_v1.h"
/* Actual common-service pinned GNU target only. Missing => no throwing OEM
 * call. This is forwarding to the original runtime, not an unwind substitute. */
int vbc_pw_exception_prepare(VbcPwResolve);
#endif
