#ifndef VBC_PW_OWNER_HOST_H
#define VBC_PW_OWNER_HOST_H
#include "lifecycle.h"
#define VBC_PW_OWNER_HOST_PATH "voboost.pw.owner.v1"
#define VBC_PW_OWNER_HOST_SYMBOL "host"
/* Offline integration contract: publish only following actual structural
 * method-owner admission and verified startup hook installation. No truth setter.
 * Snapshot/layout canonical definition remains lifecycle.h, shared by producer
 * and consumer; it is not copied into an unrelated wire schema. */
typedef struct {
    uint32_t abi, size;
    int (*ui_frame)(void);
    uint64_t (*process_identity)(void);
    int (*lifecycle_snapshot)(VbcPwLifecycle *);
} VbcPwOwnerHostV1;
typedef const VbcPwOwnerHostV1 *(*VbcPwOwnerHostEntryV1)(void);
#endif
