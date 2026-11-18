#ifndef VOBOOST_LOCALE_CPP_BRIDGE_V1_H
#define VOBOOST_LOCALE_CPP_BRIDGE_V1_H
#include "voboost_cluster_v2.h"
#include "voboost_locale_host_v1.h"
#ifdef __cplusplus
extern "C" {
#endif
typedef enum {
    VBC_CPP_LOCALE_EN = 1,
    VBC_CPP_LOCALE_ZH = 2,
    VBC_CPP_LOCALE_RU = 3
} VbcCppLocaleV1;
typedef enum {
    VBC_CPP_LOCALE_QUEUED           = 0,
    VBC_CPP_LOCALE_UNSUPPORTED      = 1,
    VBC_CPP_LOCALE_WAITING_UI       = 2,
    VBC_CPP_LOCALE_FAILED           = 3,
    VBC_CPP_LOCALE_WAITING_IDENTITY = 4,
    VBC_CPP_LOCALE_OBSERVED         = 5,
    VBC_CPP_LOCALE_WAITING_READBACK = 6,
    VBC_CPP_LOCALE_STALE_SCREEN     = 7
} VbcCppLocaleResultV1;
typedef struct {
    uint32_t abi, size;
    int (*initialize)(const VbcHostV2 *);
    /* QUEUED acknowledges only the original OEM queue submission. The caller
     * must obtain fresh Node.Locale readback; this is not a queue barrier.
     * Existing stock slots only; no file path/resource registration interface. */
    VbcCppLocaleResultV1 (*select_existing)(VbcCppLocaleV1);
    /* Optional size-gated lifecycle tail. begin captures the current locale and
     * never selects Russian. OBSERVED means matching fresh Node.Locale only,
     * not dictionary readiness or dispatcher completion. A restored baseline
     * can still precede older queued OEM work: stop therefore requires an owner
     * restart after any submitted mutation, even after observed restoration.
     * STALE_SCREEN is latched until the owner exits. initialize cannot clear
     * an active/stale session. No resource files are written. */
    VbcCppLocaleResultV1 (*begin)();
    VbcCppLocaleResultV1 (*poll)();
    VbcCppLocaleResultV1 (*restore)();
    VbcStopOutcomeV2 (*stop)();
} VbcLocaleCppBridgeV1;
typedef const VbcLocaleCppBridgeV1 *(*VbcLocaleCppBridgeEntryV1)(void);
#ifdef __cplusplus
}
#endif
#endif
