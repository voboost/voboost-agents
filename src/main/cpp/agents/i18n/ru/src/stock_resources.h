#ifndef VOBOOST_STOCK_LOCALE_READER_V1_H
#define VOBOOST_STOCK_LOCALE_READER_V1_H
#include "dictionary_reader.h"
#include "voboost_stock_locale_host_v2.h"
#ifdef __cplusplus
extern "C" {
#endif
typedef struct {
    uint32_t abi, size;
    int (*initialize)(const VbcHostV2 *);
    VbcLocaleResultV1 (*observe)(VbcStockLocaleSnapshotV2 *);
    int (*current)(const VbcStockLocaleSnapshotV2 *);
} VbcStockLocaleReaderV1;
#ifdef __cplusplus
}
#endif
#endif
