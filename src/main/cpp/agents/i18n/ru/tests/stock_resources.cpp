#include "stock_resources.h"
#include "voboost_locale_object_host_v1.h"
#include <cassert>
#include <cstring>
extern "C" const VbcStockLocaleReaderV1 *vbc_stock_locale_reader_v1();
namespace {
static VbcStockLocaleSnapshotV2 value;
static bool                     ready = true, missing;
static unsigned                 reads;
static int                      ui() {
    return ready;
}
static VbcLocaleResultV1 prepare(VbcLocaleOwnerV1 owner) {
    assert(owner == VBC_LOCALE_LIGHT);
    return VBC_LOCALE_OK;
}
static VbcLocaleResultV1 observe(VbcStockLocaleSnapshotV2 *out) {
    ++reads;
    *out = value;
    return VBC_LOCALE_OK;
}
static const VbcStockLocaleHostV2 *entry() {
    static VbcStockLocaleHostV2 api = {2, sizeof(api), prepare, observe};
    return &api;
}
static int prepare_current() {
    return 1;
}
static uint32_t current_owner() {
    return VBC_LOCALE_LIGHT;
}
static const VbcLocaleObjectHostV1 *object_entry() {
    static const VbcLocaleObjectHostV1 a = {
            1, sizeof(a), nullptr, nullptr, prepare_current, current_owner, ui};
    return &a;
}
static void *resolve(const char *path, const char *name) {
    if (!std::strcmp(name, "vbc_locale_object_host_v1"))
        return (void *)object_entry;
    assert(!path && std::strcmp(name, "vbc_stock_locale_host_v2") == 0);
    return missing ? nullptr : (void *)entry;
}
} // namespace
int main() {
    const auto *api  = vbc_stock_locale_reader_v1();
    VbcHostV2   host = {};
    host.abi         = 2;
    host.size        = sizeof(host);
    host.resolve     = resolve;
    host.ui_ready    = ui;
    missing          = true;
    assert(api->initialize(&host));
    missing = false;
    assert(!api->initialize(&host));
    value.size               = sizeof(value);
    value.owner              = VBC_LOCALE_LIGHT;
    value.project_epoch      = 2;
    value.resource_epoch     = 3;
    value.screen_identity    = 4;
    value.origin_kind        = 1;
    value.manager_identity   = 10;
    value.directory_identity = 11;
    value.english_entries    = 3;
    value.russian_entries    = 4;
    value.matched_entries    = 3;
    const char *names[]      = {"english", "chinese", "russian"};
    for (unsigned i = 0; i < 3; ++i) {
        std::strcpy(value.dictionary_uri[i], "kzb://gauge_normal/Locales/");
        std::strcat(value.dictionary_uri[i], names[i]);
        value.dictionary_identity[i] = 20 + i;
    }
    VbcStockLocaleSnapshotV2 out = {};
    out.size                     = sizeof(out);
    ready                        = false;
    assert(api->observe(&out) == VBC_LOCALE_WAITING_UI && reads == 0);
    ready       = true;
    value.owner = VBC_LOCALE_GAUGE;
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED);
    value.owner           = VBC_LOCALE_LIGHT;
    value.matched_entries = 2;
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED);
    value.matched_entries = 3;
    assert(api->observe(&out) == VBC_LOCALE_OK);
    const auto saved = out;
    assert(api->current(&saved));
    value.dictionary_identity[2] = 99;
    assert(!api->current(&saved));
    ++value.resource_epoch;
    assert(api->observe(&out) == VBC_LOCALE_OK);
    assert(!api->current(&saved));
    value.screen_identity = 8;
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED);
    ++value.project_epoch;
    --value.resource_epoch;
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED);
    ++value.resource_epoch;
    assert(api->observe(&out) == VBC_LOCALE_OK);
    --value.project_epoch;
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED);
    ++value.project_epoch;
    value.dictionary_uri[0][0] = 'f';
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED && out.dictionary_identity[0] == 0);
    assert(!api->initialize(&host));
    --value.project_epoch;
    assert(api->observe(&out) == VBC_LOCALE_UNSUPPORTED);
}
