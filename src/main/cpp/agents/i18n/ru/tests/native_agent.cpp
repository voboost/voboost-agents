#include "dictionary_reader.h"
#include "exception_forward.h"
#include "loader_bridge.h"
#include "resource_content.h"
#include "stock_resources.h"
#include "system_locale_host.h"
#include "voboost_cluster_agent_v3.h"
#include "voboost_locale_object_host_v1.h"
#include <cassert>
#include <cstring>
#include <string>
extern "C" const VbcNativeAgentV3 *vbc_native_agent_v3();
namespace {
static bool available, dictionary_ready, missing_cap, race_snapshot;
static bool private_mode, private_proof = true, private_incomplete, private_race;
static bool worker_ready = true, proof_pending, content_supported = true, owner_rejected,
            exception_ready = true, builtin_snapshot_race, builtin_mismatch;
static unsigned                     content_initializations;
static unsigned                     private_calls, private_stops;
static VbcPrivateLocaleResultV1     private_result = VBC_PRIVATE_LOCALE_APPLIED;
static VbcSystemLocaleObservationV1 snapshot = {sizeof(snapshot), VBC_SYSTEM_LOCALE_RU, 2, 1, 1};
static std::string                  actual   = "chinese", last_reason;
static unsigned selections, initializations, detachments, baseline_restores, applied_reports,
        load_calls;
static bool                     resources_attempted, stock_current = true;
static VbcStockLocaleSnapshotV2 stock_snapshot;
static VbcModuleStateV2         last_state      = VBC_MODULE_WAITING_UI;
static VbcLocaleLoaderResultV1  resource_result = VBC_LOADER_ATTEMPTED;
static int                      initialize(const VbcHostV2 *) {
    ++initializations;
    return 0;
}
static VbcLocaleResultV1 begin() {
    return VBC_LOCALE_OK;
}
static VbcLocaleResultV1 select(VbcViewLocaleV1 locale) {
    ++selections;
    actual = locale == VBC_VIEW_LOCALE_EN   ? "english"
             : locale == VBC_VIEW_LOCALE_ZH ? "chinese"
                                            : "russian";
    return VBC_LOCALE_OK;
}
static VbcStopOutcomeV2 restore_baseline() {
    ++baseline_restores;
    actual = "chinese";
    return VBC_STOP_RESTORED;
}
static VbcStopOutcomeV2 detach() {
    ++detachments;
    assert(actual != "russian");
    return VBC_STOP_RESTORED;
}
static VbcLocaleLoaderResultV1 load() {
    ++load_calls;
    if (resource_result == VBC_LOADER_ATTEMPTED)
        resources_attempted = true;
    return resource_result;
}
static VbcStopOutcomeV2 unload() {
    return resources_attempted ? VBC_STOP_RELOAD_REQUIRED : VBC_STOP_RESTORED;
}
static VbcLocaleResultV1 resources_ready(VbcViewLocaleV1, const char *) {
    return dictionary_ready ? VBC_LOCALE_OK : VBC_LOCALE_READBACK_FAILED;
}
static VbcLocaleResultV1 dictionary(VbcViewLocaleV1 locale, const char *uri,
                                    VbcLocaleDictionaryObservationV1 *out) {
    assert(locale >= VBC_VIEW_LOCALE_EN && locale <= VBC_VIEW_LOCALE_RU);
    std::string expected = "kzb://gauge/Locales/" + actual;
    assert(expected == uri);
    if (race_snapshot) {
        ++snapshot.revision;
        snapshot.locale = VBC_SYSTEM_LOCALE_EN;
        race_snapshot   = false;
    }
    out->dictionary_verified = dictionary_ready;
    out->screen_identity     = dictionary_ready ? 20 : 0;
    out->dictionary_identity = dictionary_ready ? 30 : 0;
    return dictionary_ready ? VBC_LOCALE_OK : VBC_LOCALE_READBACK_FAILED;
}
static VbcSystemLocaleResultV1 system_observe(VbcSystemLocaleObservationV1 *out) {
    if (!available) {
        *out = {sizeof(*out), 0, 0, 0, 0};
        return VBC_SYSTEM_LOCALE_UNAVAILABLE;
    }
    *out = snapshot;
    return VBC_SYSTEM_LOCALE_CONFIRMED;
}
static uint32_t          current_role = 1;
static VbcLocaleResultV1 observe(VbcLocaleOwnerV1 owner, VbcLocaleObservationV1 *out) {
    assert(owner == current_role);
    std::strcpy(out->locale, actual.c_str());
    out->capabilities    = VBC_LOCALE_CAN_OBSERVE;
    out->screen_identity = 20;
    return VBC_LOCALE_OK;
}
static VbcLocaleResultV1 prepare(VbcLocaleOwnerV1) {
    return VBC_LOCALE_OK;
}
static const VbcSystemLocaleHostV1 *system_entry() {
    static VbcSystemLocaleHostV1 api = {1, sizeof(api), system_observe};
    return &api;
}
static const VbcLocaleHostV1 *locale_entry() {
    static VbcLocaleHostV1 api = {1, sizeof(api), observe, prepare};
    return &api;
}
static int fixture_ui() {
    return worker_ready ? 1 : 0;
}
static int prepare_current() {
    return owner_rejected ? 0 : worker_ready ? 1 : -1;
}
static uint32_t current_owner() {
    return current_role;
}
static const VbcLocaleObjectHostV1 *object_entry() {
    static const VbcLocaleObjectHostV1 a = {
            1, sizeof(a), nullptr, nullptr, prepare_current, current_owner, fixture_ui};
    return &a;
}
static void *resolve(const char *, const char *name) {
    if (missing_cap)
        return nullptr;
    if (!std::strcmp(name, "vbc_private_locale_authority_v1"))
        return private_mode ? (void *)+[]()->const VbcPrivateLocaleAuthorityV1* {static VbcPrivateLocaleAuthorityV1 a={};return &a;} : nullptr;
    if (!std::strcmp(name, "vbc_resource_content_proof_v1"))
        return private_mode && private_proof ? (void *)+[]()->const VbcResourceContentProofV1* {static VbcResourceContentProofV1 p={};return worker_ready&&!proof_pending?&p:nullptr;} : nullptr;
    if (!std::strcmp(name, "vbc_locale_object_host_v1"))
        return (void *)object_entry;
    if (std::strcmp(name, "vbc_system_locale_host_v1") == 0)
        return (void *)system_entry;
    assert(std::strcmp(name, "vbc_locale_host_v1") == 0);
    return (void *)locale_entry;
}
static void report(void *, VbcModuleStateV2 state, const char *reason) {
    last_state  = state;
    last_reason = reason;
    if (state == VBC_MODULE_APPLIED)
        ++applied_reports;
}
} // namespace
static VbcLocaleResultV1 stock_observe(VbcStockLocaleSnapshotV2 *out) {
    *out = stock_snapshot;
    return VBC_LOCALE_OK;
}
static int stock_check(const VbcStockLocaleSnapshotV2 *) {
    return stock_current;
}
extern "C" const VbcStockLocaleReaderV1 *vbc_stock_locale_reader_v1() {
    static VbcStockLocaleReaderV1 api = {1, sizeof(api), initialize, stock_observe, stock_check};
    return &api;
}
extern "C" const VbcLocaleViewSelectorV1 *vbc_locale_view_selector_v1() {
    static VbcLocaleViewSelectorV1 api = {1,      sizeof(api),      initialize, begin,
                                          select, restore_baseline, detach};
    return &api;
}
extern "C" const VbcLocaleLoaderBridgeV1 *vbc_locale_cpp_loader_v1() {
    static VbcLocaleLoaderBridgeV1 api = {1, sizeof(api), initialize, load, unload};
    return &api;
}
extern "C" const VbcLocaleDictionaryReaderV1 *vbc_locale_dictionary_reader_v1() {
    static VbcLocaleDictionaryReaderV1 api = {1, sizeof(api), initialize, dictionary,
                                              resources_ready};
    return &api;
}
int vbc_i18n_exception_prepare(VbcI18nResolve) {
    return exception_ready ? 0 : -1;
}
extern "C" int vbc_resource_content_initialize(const VbcHostV2 *,
                                               const VbcResourceContentProofV1 *proof) {
    ++content_initializations;
    return proof && content_supported ? 1 : 0;
}
extern "C" const VbcPrivateLocaleContentV1 *vbc_resource_content_v1() {
    static VbcPrivateLocaleContentV1 c = {};
    return &c;
}
static int private_initialize(const VbcHostV2 *, const VbcPrivateLocaleAuthorityV1 *,
                              const VbcPrivateLocaleContentV1 *, const VbcLocaleViewSelectorV1 *) {
    return 0;
}
static VbcPrivateLocaleResultV1 private_apply(VbcPrivateLocaleReceiptV1 *out) {
    ++private_calls;
    if (private_result == VBC_PRIVATE_LOCALE_APPLIED) {
        *out   = {sizeof(*out), private_incomplete ? 0u : 2u, 11, 20, 21, 30};
        actual = "russian";
    }
    if (private_race) {
        ++snapshot.revision;
        snapshot.locale = VBC_SYSTEM_LOCALE_EN;
    }
    return private_result;
}
static VbcStopOutcomeV2 private_stop() {
    ++private_stops;
    actual = "english";
    return private_calls ? VBC_STOP_RELOAD_REQUIRED : VBC_STOP_RESTORED;
}
static VbcPrivateLocaleResultV1 private_builtin(VbcViewLocaleV1            locale,
                                                VbcPrivateLocaleReceiptV1 *out) {
    if (builtin_mismatch)
        return VBC_PRIVATE_LOCALE_READBACK_FAILED;
    select(locale);
    if (builtin_snapshot_race) {
        ++snapshot.revision;
        snapshot.locale = VBC_SYSTEM_LOCALE_ZH;
    }
    *out = {sizeof(*out), 0, 0, 20, 21, locale == VBC_VIEW_LOCALE_ZH ? 31u : 30u};
    return VBC_PRIVATE_LOCALE_APPLIED;
}
extern "C" const VbcPrivateLocaleResourceV1 *vbc_private_locale_resource_v1() {
    static VbcPrivateLocaleResourceV1 a = {
            1, sizeof(a), private_initialize, private_apply, private_stop, private_builtin};
    return &a;
}
int main(int argc, char **argv) {
    assert(argc == 2);
    const auto *api                         = vbc_native_agent_v3();
    VbcHostV2   host                        = {};
    host.abi                                = 2;
    host.size                               = sizeof(host);
    host.resolve                            = resolve;
    VbcKeyValueV2           configuration[] = {{"dictionary-en", "kzb://gauge/Locales/english"},
                                               {"dictionary-zh", "kzb://gauge/Locales/chinese"},
                                               {"dictionary-ru", "kzb://gauge/Locales/russian"}};
    VbcNativeAgentContextV3 context         = {
            3, sizeof(context), &host, "i18n-ru", "cluster", configuration, 3, nullptr, report};
    assert(api->start(nullptr));
    std::string scenario(argv[1]);
    if (scenario.rfind("private-", 0) == 0) {
        if (scenario == "private-worker-late" || scenario == "private-owner-rejected")
            worker_ready = false;
        if (scenario == "private-proof-late")
            proof_pending = true;
        if (scenario == "private-provider-late")
            exception_ready = false;
        if (scenario == "private-init-rejected")
            content_supported = false;
        private_mode                = true;
        context.configuration       = nullptr;
        context.configuration_count = 0;
        available                   = true;
        dictionary_ready            = true;
        if (scenario == "private-no-proof")
            private_proof = false;
        if (scenario == "private-incomplete")
            private_incomplete = true;
        if (scenario == "private-race")
            private_race = true;
        if (scenario == "private-wait")
            private_result = VBC_PRIVATE_LOCALE_WAITING_PACK;
        if (scenario == "private-bad-content")
            private_result = VBC_PRIVATE_LOCALE_READBACK_FAILED;
        if (scenario == "private-reload")
            private_result = VBC_PRIVATE_LOCALE_RELOAD_REQUIRED;
        assert(api->start(&context) == 0);
        api->engine_ready();
        api->frame();
        assert(load_calls == 0);
        if (scenario == "private-owner-rejected") {
            assert(private_calls == 0 && initializations == 0 && content_initializations == 0);
            owner_rejected = true;
            api->frame();
            assert(last_state == VBC_MODULE_FAILED && private_calls == 0 &&
                   content_initializations == 0);
            assert(api->stop() == VBC_STOP_RESTORED);
            return 0;
        }
        if (scenario == "private-worker-late") {
            assert(private_calls == 0 && applied_reports == 0 && initializations == 0 &&
                   content_initializations == 0 && last_state == VBC_MODULE_WAITING_UI);
            worker_ready = true;
            api->frame();
            assert(private_calls == 1 && applied_reports == 1);
            assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
            return 0;
        }
        if (scenario == "private-provider-late") {
            assert(private_calls == 0 && initializations == 0 && content_initializations == 0);
            exception_ready = true;
            api->frame();
            assert(private_calls == 1 && applied_reports == 1 && content_initializations == 1);
            assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
            return 0;
        }
        if (scenario == "private-proof-late") {
            assert(private_calls == 0 && applied_reports == 0 && initializations == 0 &&
                   content_initializations == 0);
            proof_pending = false;
            api->frame();
            assert(private_calls == 1 && applied_reports == 1 && initializations == 1 &&
                   content_initializations == 1);
            assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
            return 0;
        }
        if (scenario == "private-init-rejected") {
            for (unsigned n = 0; n < 5; ++n)
                api->frame();
            assert(private_calls == 0 && applied_reports == 0 && initializations == 1 &&
                   content_initializations == 1 && last_state == VBC_MODULE_FAILED);
            assert(api->stop() == VBC_STOP_RESTORED);
            return 0;
        }
        if (scenario == "private-builtin-race" || scenario == "private-builtin-mismatch") {
            assert(applied_reports == 1);
            snapshot.locale = VBC_SYSTEM_LOCALE_EN;
            ++snapshot.revision;
            builtin_snapshot_race = scenario == "private-builtin-race";
            builtin_mismatch      = scenario == "private-builtin-mismatch";
            api->frame();
            assert(applied_reports == 1 && last_state == VBC_MODULE_WAITING_UI &&
                   last_reason != "confirmed English locale and selected dictionary" &&
                   last_reason != "confirmed Chinese locale and selected dictionary");
            assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
            return 0;
        }
        if (scenario == "private-applied") {
            assert(applied_reports == 1 && actual == "russian" && initializations == 1 &&
                   last_reason == "confirmed Russian locale and selected dictionary");
            snapshot.locale = VBC_SYSTEM_LOCALE_EN;
            ++snapshot.revision;
            api->frame();
            assert(applied_reports == 2 && actual == "english" &&
                   last_reason == "confirmed English locale and selected dictionary");
            snapshot.locale = VBC_SYSTEM_LOCALE_ZH;
            ++snapshot.revision;
            api->frame();
            assert(applied_reports == 3 && actual == "chinese" &&
                   last_reason == "confirmed Chinese locale and selected dictionary");
            snapshot.locale = VBC_SYSTEM_LOCALE_RU;
            ++snapshot.revision;
            api->frame();
            assert(applied_reports == 4 && actual == "russian" &&
                   last_reason == "confirmed Russian locale and selected dictionary");
        } else
            assert(applied_reports == 0);
        if (scenario == "private-no-proof")
            assert(private_calls == 0 && last_state == VBC_MODULE_WAITING_UI);
        if (scenario == "private-reload")
            assert(last_state == VBC_MODULE_RELOAD_REQUIRED);
        auto stopped = api->stop();
        assert(stopped == (private_calls ? VBC_STOP_RELOAD_REQUIRED : VBC_STOP_RESTORED));
        assert(private_stops == (private_proof ? 1u : 0u));
        if (private_calls)
            assert(last_state == VBC_MODULE_RELOAD_REQUIRED &&
                   last_reason == "private locale resource stop requires owner restart");
        return 0;
    }
    if (scenario == "point")
        current_role = 2;
    if (scenario == "light")
        current_role = 3;
    if (scenario == "stock-only" || scenario == "stock-mismatch" || scenario == "default-stock") {
        VbcKeyValueV2 mode          = {"resource-mode", "stock-only"};
        context.configuration       = &mode;
        context.configuration_count = 1;
        if (scenario == "default-stock") {
            context.configuration       = nullptr;
            context.configuration_count = 0;
        }
        stock_snapshot.size            = sizeof(stock_snapshot);
        stock_snapshot.screen_identity = 20;
        for (unsigned i = 0; i < 3; ++i) {
            std::strcpy(stock_snapshot.dictionary_uri[i], configuration[i].value);
            stock_snapshot.dictionary_identity[i] = 30;
        }
        assert(api->start(&context) == 0);
        api->engine_ready();
        available        = true;
        dictionary_ready = true;
        if (scenario == "stock-mismatch") {
            stock_snapshot.dictionary_identity[0] = 999;
            stock_snapshot.dictionary_identity[2] = 999;
            api->frame();
            assert(applied_reports == 0 && load_calls == 0 && actual == "english");
            assert(last_reason == "Russian dictionary pending; English readback pending");
            return 0;
        }
        api->frame();
        assert(applied_reports == 1 && actual == "russian" && load_calls == 0 &&
               !resources_attempted);
        stock_current = false;
        api->frame();
        assert(last_state == VBC_MODULE_RELOAD_REQUIRED && load_calls == 0);
        snapshot.locale = VBC_SYSTEM_LOCALE_EN;
        ++snapshot.revision;
        assert(api->stop() == VBC_STOP_RESTORED && detachments == 1 && load_calls == 0);
        return 0;
    }
    if (scenario == "unknown-config") {
        VbcKeyValueV2 unknown       = {"resource-path", "/not-an-authorized-pack.kzb"};
        context.configuration       = &unknown;
        context.configuration_count = 1;
        assert(api->start(&context) == 0 && last_state == VBC_MODULE_FAILED);
        assert(last_reason == "unsupported resource configuration" && initializations == 0 &&
               selections == 0 && load_calls == 0);
        assert(api->stop() == VBC_STOP_RESTORED);
        return 0;
    }
    if (scenario == "mixed-stock-binding") {
        VbcKeyValueV2 mixed[]       = {{"resource-mode", "stock-only"},
                                       {"dictionary-en", "kzb://gauge/Locales/english"}};
        context.configuration       = mixed;
        context.configuration_count = 2;
        assert(api->start(&context) == 0);
        assert(last_state == VBC_MODULE_FAILED);
        assert(last_reason == "invalid dictionary binding" && selections == 0 && load_calls == 0);
        assert(api->stop() == VBC_STOP_RESTORED);
        return 0;
    }
    if (scenario == "missing-binding") {
        context.configuration_count = 2;
        assert(api->start(&context) == 0);
        api->engine_ready();
        api->frame();
        assert(last_state == VBC_MODULE_FAILED && selections == 0);
        assert(api->stop() == VBC_STOP_RESTORED);
        return 0;
    }
    if (scenario == "missing-capability")
        missing_cap = true;
    assert(api->start(&context) == 0 && selections == 0); // Enable never chooses Russian.
    api->engine_ready();
    api->frame();
    if (missing_cap) {
        assert(last_state == VBC_MODULE_FAILED && applied_reports == 0);
        assert(api->stop() == VBC_STOP_RESTORED);
        return 0;
    }
    assert(last_state == VBC_MODULE_WAITING_UI && selections == 0);
    available = true;
    if (scenario == "watermark-restart") {
        snapshot.lifecycle_generation = 10;
        snapshot.revision             = 10;
        snapshot.locale               = VBC_SYSTEM_LOCALE_EN;
        resource_result               = VBC_LOADER_WAITING_UI;
        api->frame();
        assert(api->stop() == VBC_STOP_RESTORED && !resources_attempted);
        snapshot.lifecycle_generation = 9;
        snapshot.revision             = 99;
        assert(api->start(&context) == 0);
        api->engine_ready();
        const auto calls = load_calls;
        api->frame();
        assert(load_calls == calls && applied_reports == 0 && last_state == VBC_MODULE_WAITING_UI);
        return 0;
    }
    resource_result = VBC_LOADER_WAITING_UI;
    api->frame();
    assert(selections == 0);
    resource_result = VBC_LOADER_ATTEMPTED;
    api->frame();
    assert(actual == "english" && selections == 1 && applied_reports == 0);
    assert(last_reason == "Russian resources pending; English readback pending");
    dictionary_ready = true;
    if (scenario == "snapshot-race") {
        race_snapshot = true;
        api->frame();
        assert(applied_reports == 0 && last_state == VBC_MODULE_WAITING_UI);
        api->frame();
        assert(actual == "english" && applied_reports == 1);
        return 0;
    }
    api->frame();
    assert(applied_reports == 1 && initializations == 3);
    api->frame();
    assert(applied_reports == 1 && selections == 2);
    actual = "english";
    api->frame();
    assert(selections == 3 && actual == "russian");
    snapshot.locale = VBC_SYSTEM_LOCALE_EN; // Same revision with a new locale is invalid.
    api->frame();
    assert(actual == "russian" && selections == 3);
    snapshot.revision = 1;
    api->frame();
    assert(selections == 3);
    snapshot.revision          = 3;
    snapshot.endpoint_identity = 2;
    api->frame();
    assert(selections == 3);
    snapshot.lifecycle_generation = 2;
    snapshot.revision             = 1;
    api->frame();
    assert(actual == "english" && selections == 4 &&
           initializations == 3); // No halt/restart on language change.
    snapshot.lifecycle_generation = 1;
    snapshot.revision             = 99;
    snapshot.locale               = VBC_SYSTEM_LOCALE_RU;
    api->frame();
    assert(actual == "english" && selections == 4); // Retired lifecycle cannot return.
    snapshot.lifecycle_generation = 2;
    snapshot.revision             = 2;
    snapshot.locale               = VBC_SYSTEM_LOCALE_EN;
    assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
    assert(actual == "english" && detachments == 1 && baseline_restores == 0);
}
