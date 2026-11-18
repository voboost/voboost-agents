#ifndef VBC_PW_UI_PROBE_OEM_H
#define VBC_PW_UI_PROBE_OEM_H
#include "backend.h"
#include "ui_probe.h"
/* Preparation resolves original named methods only. No engine/state hooks,
 * global traversal, writes, allocation or callbacks are installed. */
int  vbc_pw_ui_oem_prepare(VbcPwResolve, int (*read)(const void *, void *, uint32_t));
const char *vbc_pw_ui_oem_failure(void *current_screen, void *pinned_node,
                                 VbcPwUiNodes *result = nullptr);
inline bool vbc_pw_ui_oem_probe(void *screen, void *node) {
    return vbc_pw_ui_oem_failure(screen, node) == nullptr;
}
#endif
