#ifndef VOBOOST_PRIVATE_LOCALE_RESOURCE_HOST_V1_H
#define VOBOOST_PRIVATE_LOCALE_RESOURCE_HOST_V1_H
#include "view_selector.h"
#include <stddef.h>
#include <stdint.h>

/* Signed authority is prepared off the UI thread by the existing controller.
 * It retains immutable OwnedPack bytes/ledger in the active storage generation.
 * None of these fields may be synthesized from module configuration strings. */
struct VbcPrivateLocaleTextV1 {
    const char *data;
    size_t      size;
};
struct VbcPrivateLocaleEntryV1 {
    VbcPrivateLocaleTextV1 key, value;
};
struct VbcPrivateLocaleLeaseV1 {
    uint32_t                       size, owner;
    uint64_t                       token;
    const unsigned char           *pack;
    size_t                         pack_size;
    VbcPrivateLocaleTextV1         dictionary_uri;
    const VbcPrivateLocaleEntryV1 *entries;
    size_t                         entry_count;
};
struct VbcPrivateLocaleAuthorityV1 {
    uint32_t abi, size;
    /* Successful snapshot pins ALL bytes, URI and entries until release_snapshot.
     * Generation replacement cannot free or replace that memory while held.
     * token changes for storage_id changes even if catalog/desired are equal. */
    uint32_t (*count)(void);
    int (*snapshot)(uint32_t index, VbcPrivateLocaleLeaseV1 *);
    int (*current)(uint64_t token);
    /* Must retain the entire pack, URI and entries until the actual OEM owner process is restarted.
     * Returning false forbids calling addKzbFile. This is not engine admission. */
    int (*retain_until_owner_restart)(uint64_t token);
    /* Releases only a frame borrow; never revokes an attempted-load retention. */
    void (*release_snapshot)(uint64_t token);
};
struct VbcPrivateLocaleContentV1 {
    uint32_t abi, size;
    /* Structural probe of every signed key/type/format against the live stock dictionary;
     * signed source completeness is verified off UI. No full engine enumeration
     * or firmware profile is implied. Multiple compatible candidates reject. */
    int (*compatible)(const void *stock_dictionary, const VbcPrivateLocaleEntryV1 *, size_t);
    /* Read the real live dictionary entry using proven OEM ABI. Never decode
     * the staged pack or return expected ledger bytes as an engine readback.
     * Result/data are borrowed for this UI frame; zero means unavailable. */
    int (*read_value)(const void *dictionary, VbcPrivateLocaleTextV1 key,
                      VbcPrivateLocaleTextV1 *actual);
};
enum VbcPrivateLocaleResultV1 {
    VBC_PRIVATE_LOCALE_UNSUPPORTED     = 1,
    VBC_PRIVATE_LOCALE_WAITING_UI      = 2,
    VBC_PRIVATE_LOCALE_WAITING_PACK    = 3,
    VBC_PRIVATE_LOCALE_READBACK_FAILED = 4,
    VBC_PRIVATE_LOCALE_APPLIED         = 5,
    VBC_PRIVATE_LOCALE_RELOAD_REQUIRED = 6
};
struct VbcPrivateLocaleReceiptV1 {
    uint32_t size, verified_entries;
    uint64_t lease, screen, manager, dictionary;
};
struct VbcPrivateLocaleResourceV1 {
    uint32_t abi, size;
    int (*initialize)(const VbcHostV2 *, const VbcPrivateLocaleAuthorityV1 *,
                      const VbcPrivateLocaleContentV1 *, const VbcLocaleViewSelectorV1 *);
    VbcPrivateLocaleResultV1 (*apply_on_ui_frame)(VbcPrivateLocaleReceiptV1 *);
    /* Once any pack load is attempted, stop always requests a real owner
     * restart. A successful Node.Locale restore never claims pack unloading. */
    VbcStopOutcomeV2 (*stop_on_ui_frame)(void);
    /* Genuine EN/ZH selection must match a loaded typed dictionary acquired
     * through an audited source-derived URI in the current ResourceManager.
     * This proves OEM selection, not translation completeness or unloading. */
    VbcPrivateLocaleResultV1 (*select_builtin_on_ui_frame)(VbcViewLocaleV1,
                                                           VbcPrivateLocaleReceiptV1 *);
};
extern "C" const VbcPrivateLocaleResourceV1 *vbc_private_locale_resource_v1();
#endif
