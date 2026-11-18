#include "stock_resources.h"
#include "voboost_locale_object_host_v1.h"
namespace {
static const VbcLocaleObjectHostV1 *objects;
static const VbcHostV2             *host;
static const VbcStockLocaleHostV2  *authority;
static VbcStockLocaleSnapshotV2     last;
static void                         clear(VbcStockLocaleSnapshotV2 &out) {
    volatile unsigned char *bytes = reinterpret_cast<volatile unsigned char *>(&out);
    for (size_t i = 0; i < sizeof(out); ++i) {
        bytes[i] = 0;
    }
    out.size = sizeof(out);
}
static void copy(VbcStockLocaleSnapshotV2 &out, const VbcStockLocaleSnapshotV2 &in) {
    volatile unsigned char       *destination = reinterpret_cast<volatile unsigned char *>(&out);
    const volatile unsigned char *source = reinterpret_cast<const volatile unsigned char *>(&in);
    for (size_t i = 0; i < sizeof(out); ++i) {
        destination[i] = source[i];
    }
}
static bool same(const char *a, const char *b) {
    while (*a && *a == *b) {
        ++a;
        ++b;
    }
    return *a == *b;
}
static bool uri(const char *text, unsigned locale) {
    unsigned n = 0;
    while (n < VBC_LOCALE_RESOURCE_URI_BYTES && text[n]) {
        if (static_cast<unsigned char>(text[n]) < 32) {
            return false;
        }
        ++n;
    }
    if (n < 7 || n >= VBC_LOCALE_RESOURCE_URI_BYTES) {
        return false;
    }
    const char *prefix = "kzb://";
    for (unsigned i = 0; i < 6; ++i) {
        if (text[i] != prefix[i]) {
            return false;
        }
    }
    const char *tail = text;
    for (unsigned i = 0; i < n; ++i) {
        if (text[i] == '/') {
            tail = text + i + 1;
        }
    }
    return same(tail, locale == 0 ? "english" : locale == 1 ? "chinese" : "russian");
}
static bool equal(const VbcStockLocaleSnapshotV2 &a, const VbcStockLocaleSnapshotV2 &b) {
    if (a.owner != b.owner || a.origin_kind != b.origin_kind ||
        a.project_epoch != b.project_epoch || a.resource_epoch != b.resource_epoch ||
        a.screen_identity != b.screen_identity || a.manager_identity != b.manager_identity ||
        a.directory_identity != b.directory_identity || a.english_entries != b.english_entries ||
        a.russian_entries != b.russian_entries || a.matched_entries != b.matched_entries) {
        return false;
    }
    for (unsigned i = 0; i < 3; ++i) {
        if (a.dictionary_identity[i] != b.dictionary_identity[i] ||
            !same(a.dictionary_uri[i], b.dictionary_uri[i])) {
            return false;
        }
    }
    return true;
}
static bool valid(const VbcStockLocaleSnapshotV2 &value) {
    if (value.size != sizeof(value) ||
        (!objects || !objects->current_owner() || value.owner != objects->current_owner()) ||
        (value.origin_kind != 1 && value.origin_kind != 2) || !value.project_epoch ||
        !value.resource_epoch || !value.screen_identity || !value.manager_identity ||
        !value.directory_identity || !value.english_entries ||
        value.matched_entries != value.english_entries ||
        value.russian_entries < value.english_entries) {
        return false;
    }
    for (unsigned i = 0; i < 3; ++i) {
        if (!value.dictionary_identity[i] || !uri(value.dictionary_uri[i], i)) {
            return false;
        }
    }
    if (value.project_epoch < last.project_epoch || value.resource_epoch < last.resource_epoch) {
        return false;
    }
    if (value.project_epoch == last.project_epoch && last.project_epoch &&
        (value.screen_identity != last.screen_identity ||
         value.manager_identity != last.manager_identity ||
         value.directory_identity != last.directory_identity)) {
        return false;
    }
    return value.project_epoch != last.project_epoch ||
           value.resource_epoch != last.resource_epoch || equal(value, last);
}
static int initialize(const VbcHostV2 *candidate) {
    host      = nullptr;
    authority = nullptr;
    if (!candidate || candidate->abi != VBC_HOST_ABI_V2 || candidate->size < sizeof(*candidate) ||
        !candidate->resolve || !candidate->ui_ready) {
        return 1;
    }
    auto entry = reinterpret_cast<VbcStockLocaleHostEntryV2>(
            candidate->resolve(nullptr, "vbc_stock_locale_host_v2"));
    auto api = entry ? entry() : nullptr;
    if (!api || api->abi != VBC_STOCK_LOCALE_HOST_ABI_V2 || api->size < sizeof(*api) ||
        !api->prepare || !api->observe) {
        return 1;
    }
    auto object_entry = reinterpret_cast<VbcLocaleObjectHostEntryV1>(
            candidate->resolve(nullptr, "vbc_locale_object_host_v1"));
    objects = object_entry ? object_entry() : nullptr;
    if (!objects || objects->abi != 1 || objects->size < sizeof(*objects) || !objects->ui_ready ||
        !objects->prepare_current || !objects->current_owner || objects->prepare_current() == 0) {
        return 1;
    }

    host      = candidate;
    authority = api;
    return 0;
}
static VbcLocaleResultV1 observe(VbcStockLocaleSnapshotV2 *out) {
    if (!out || out->size < sizeof(*out)) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    clear(*out);
    if (!host || !authority) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    if (!objects->ui_ready()) {
        return VBC_LOCALE_WAITING_UI;
    }
    auto owner = objects->current_owner();
    if (!owner) {
        return VBC_LOCALE_WAITING_IDENTITY;
    }
    auto prepared = authority->prepare(static_cast<VbcLocaleOwnerV1>(owner));
    if (prepared != VBC_LOCALE_OK) {
        return prepared;
    }
    VbcStockLocaleSnapshotV2 value;
    clear(value);
    auto result = authority->observe(&value);
    if (result != VBC_LOCALE_OK) {
        return result;
    }
    if (!valid(value)) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    copy(last, value);
    copy(*out, value);
    return VBC_LOCALE_OK;
}
static int current(const VbcStockLocaleSnapshotV2 *expected) {
    if (!expected || !valid(*expected)) {
        return 0;
    }
    VbcStockLocaleSnapshotV2 actual;
    actual.size = sizeof(actual);
    return observe(&actual) == VBC_LOCALE_OK && equal(actual, *expected);
}
} // namespace
extern "C" const VbcStockLocaleReaderV1 *vbc_stock_locale_reader_v1() {
    static const VbcStockLocaleReaderV1 api = {1, sizeof(api), initialize, observe, current};
    return &api;
}
