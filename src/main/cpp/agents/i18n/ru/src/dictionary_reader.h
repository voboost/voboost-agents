#ifndef VOBOOST_LOCALE_DICTIONARY_READER_V1_H
#define VOBOOST_LOCALE_DICTIONARY_READER_V1_H
#include "view_selector.h"
#ifdef __cplusplus
extern "C" {
#endif
#define VBC_LOCALE_RESOURCE_URI_BYTES 256u
typedef struct {
    uint32_t size, dictionary_verified;
    uint64_t screen_identity, dictionary_identity;
    char     locale[VBC_LOCALE_NAME_BYTES];
    char     resource_uri[VBC_LOCALE_RESOURCE_URI_BYTES];
} VbcLocaleDictionaryObservationV1;
/* Exact selected resource identity is stronger than Node.Locale but is not a
 * visible-text readback. Caller must bind expected_uri to the signed resource
 * generation/owner/theme and its verified Russian/English-completed ledger. */
typedef struct {
    uint32_t abi, size;
    int (*initialize)(const VbcHostV2 *);
    VbcLocaleResultV1 (*observe)(VbcViewLocaleV1, const char *expected_uri,
                                 VbcLocaleDictionaryObservationV1 *);
    /* Loaded resource preflight only; does not claim selected/visible text. */
    VbcLocaleResultV1 (*resources_ready)(VbcViewLocaleV1, const char *expected_uri);
} VbcLocaleDictionaryReaderV1;
#ifdef __cplusplus
}
#endif
#endif
