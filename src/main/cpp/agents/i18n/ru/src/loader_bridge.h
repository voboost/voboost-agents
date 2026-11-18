#ifndef VOBOOST_LOCALE_LOADER_BRIDGE_V1_H
#define VOBOOST_LOCALE_LOADER_BRIDGE_V1_H
#include "voboost_cluster_v2.h"
#ifdef __cplusplus
extern "C" {
#endif
/* Optional prototype capability. Absence never permits calling an OEM loader.
 * Admission belongs to the signed generation/identity host, not this module. */
typedef enum {
    VBC_LOCALE_PROFILE_A9  = 1,
    VBC_LOCALE_PROFILE_A11 = 2
} VbcLocaleProfileV1;
typedef enum {
    VBC_LOADER_UNSUPPORTED = 1,
    VBC_LOADER_WAITING_UI  = 2,
    VBC_LOADER_ATTEMPTED   = 3,
    VBC_LOADER_FAILED      = 4,
    VBC_LOADER_STALE       = 5
} VbcLocaleLoaderResultV1;
typedef struct {
    uint32_t size, profile;
    uint64_t operation, screen;
    /* Must independently cover exact owner/library identity, every path the
     * stock loader can consume (including PPS), and the current OEM UI frame. */
    uint32_t identity_verified, resource_inputs_verified, on_ui_frame;
    char     application[16];
} VbcLocaleResourceAdmissionV1;
typedef struct {
    uint32_t abi, size;
    VbcLocaleLoaderResultV1 (*admit)(VbcLocaleResourceAdmissionV1 *);
    int (*current)(uint64_t operation, uint64_t screen);
} VbcLocaleResourceHostV1;
typedef const VbcLocaleResourceHostV1 *(*VbcLocaleResourceHostEntryV1)(void);
typedef struct {
    uint32_t abi, size;
    int (*initialize)(const VbcHostV2 *);
    /* ATTEMPTED is not a resource/string readback receipt. Never selects RU. */
    VbcLocaleLoaderResultV1 (*load_on_ui_frame)(void);
    VbcStopOutcomeV2 (*stop)(void);
} VbcLocaleLoaderBridgeV1;
#ifdef __cplusplus
}
#endif
#endif
