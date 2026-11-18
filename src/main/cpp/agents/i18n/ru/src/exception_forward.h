#ifndef VBC_I18N_EXCEPTION_FORWARD_H
#define VBC_I18N_EXCEPTION_FORWARD_H
#include "voboost_gnu_exception_host_v1.h"
using VbcI18nResolve = void *(*)(const char *, const char *);
/* Called only after consumer admission. Missing original provider means no
 * throwing OEM call; this does not load or implement an exception runtime. */
int vbc_i18n_exception_prepare(VbcI18nResolve);
#endif
