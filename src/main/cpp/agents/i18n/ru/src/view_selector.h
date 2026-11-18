#ifndef VOBOOST_LOCALE_VIEW_SELECTOR_V1_H
#define VOBOOST_LOCALE_VIEW_SELECTOR_V1_H
#include "voboost_cluster_v2.h"
#include "voboost_locale_host_v1.h"
#ifdef __cplusplus
extern "C" {
#endif
/* Scalar-only adapter: original OEM setter owns every GNU string operation.
 * OBSERVED is property readback, never a translated dictionary/string receipt. */
typedef enum {
    VBC_VIEW_LOCALE_EN = 1,
    VBC_VIEW_LOCALE_ZH = 2,
    VBC_VIEW_LOCALE_RU = 3
} VbcViewLocaleV1;
typedef struct {
    uint32_t abi, size;
    int (*initialize)(const VbcHostV2 *);
    VbcLocaleResultV1 (*begin)(void);
    VbcLocaleResultV1 (*select)(VbcViewLocaleV1);
    VbcStopOutcomeV2 (*stop)(void);
    /* After coherent root EN/ZH selection, detach without undoing that actual
     * user choice. Agent-owned RU cannot be retained through this operation. */
    VbcStopOutcomeV2 (*detach)(void);
} VbcLocaleViewSelectorV1;
#ifdef __cplusplus
}
#endif
#endif
