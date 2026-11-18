#include "dictionary_reader.h"
#include "exception_forward.h"
#include "loader_bridge.h"
#include "resource_content.h"
#include "stock_resources.h"
#include "system_locale_host.h"
#include "voboost_cluster_agent_v3.h"
#include "voboost_locale_object_host_v1.h"
extern "C" const VbcStockLocaleReaderV1      *vbc_stock_locale_reader_v1();
extern "C" const VbcLocaleViewSelectorV1     *vbc_locale_view_selector_v1();
extern "C" const VbcLocaleLoaderBridgeV1     *vbc_locale_cpp_loader_v1();
extern "C" const VbcLocaleDictionaryReaderV1 *vbc_locale_dictionary_reader_v1();
namespace {
static const VbcNativeAgentContextV3     *context;
static const VbcSystemLocaleHostV1       *system_locale;
static const VbcLocaleHostV1             *observer;
static const VbcLocaleObjectHostV1       *objects;
static const VbcLocaleViewSelectorV1     *selector;
static const VbcLocaleLoaderBridgeV1     *loader;
static const VbcLocaleDictionaryReaderV1 *dictionary;
static const char                        *uris[3];
static const VbcStockLocaleReaderV1      *stock;
static bool                               stock_only;
static const VbcPrivateLocaleResourceV1  *private_resources;
static bool                               private_expected;
static VbcHostV2                          private_host;
using AuthorityEntry = const VbcPrivateLocaleAuthorityV1 *(*)();
using ProofEntry     = const VbcResourceContentProofV1 *(*)();
static AuthorityEntry               private_authority_entry;
static ProofEntry                   private_proof_entry;
static bool                         private_init_attempted;
static VbcSystemLocaleObservationV1 last;
static VbcModuleStateV2             last_state;
static const char                  *last_reason;
static bool                         initialized, loaded, ready;
static bool                         same(const char *a, const char *b) {
    if (!a || !b) {
        return false;
    }
    while (*a && *a == *b) {
        ++a;
        ++b;
    }
    return *a == *b;
}
static void report(VbcModuleStateV2 state, const char *reason) {
    if (!context || (last_state == state && same(last_reason, reason))) {
        return;
    }
    last_state  = state;
    last_reason = reason;
    context->report(context->report_user, state, reason);
}
static bool confirmed(VbcSystemLocaleObservationV1 &out) {
    out      = {};
    out.size = sizeof(out);
    if (!system_locale || system_locale->observe(&out) != VBC_SYSTEM_LOCALE_CONFIRMED ||
        out.size != sizeof(out) || out.locale < VBC_SYSTEM_LOCALE_EN ||
        out.locale > VBC_SYSTEM_LOCALE_RU || !out.revision || !out.endpoint_identity ||
        !out.lifecycle_generation) {
        return false;
    }
    if (out.lifecycle_generation < last.lifecycle_generation) {
        return false;
    }
    if (last.lifecycle_generation == out.lifecycle_generation &&
        (out.endpoint_identity != last.endpoint_identity || out.revision < last.revision ||
         (out.revision == last.revision && out.locale != last.locale))) {
        return false;
    }
    return true;
}
static bool initialize_private() {
    if (private_resources) {
        return true;
    }
    if (private_init_attempted || !context || !private_expected || !private_authority_entry ||
        !private_proof_entry || !objects || !objects->prepare_current || !objects->current_owner ||
        !private_host.ui_ready) {
        return false;
    }
    int owner_ready = objects->prepare_current();
    if (owner_ready == 0) {
        private_init_attempted = true;
        return false;
    }
    if (owner_ready != 1 || !objects->current_owner() || !private_host.ui_ready()) {
        return false;
    }
    // Factories/query use the immutable off-UI worker result; null means pending.
    // No ELF reading, waits or filesystem work is performed on this path.
    auto authority = private_authority_entry();
    auto proof     = private_proof_entry();
    if (!authority || !proof || vbc_i18n_exception_prepare(private_host.resolve) != 0) {
        return false;
    }
    private_init_attempted = true;
    if (!selector || selector->abi != 1 || selector->size < sizeof(*selector) ||
        !selector->initialize || !selector->select || !selector->stop ||
        selector->initialize(&private_host) != 0) {
        return false;
    }
    auto resource = vbc_private_locale_resource_v1();
    if (vbc_resource_content_initialize(&private_host, proof) != 1 || !resource ||
        resource->abi != 1 || resource->size < sizeof(*resource) || !resource->initialize ||
        !resource->apply_on_ui_frame || !resource->stop_on_ui_frame ||
        resource->initialize(&private_host, authority, vbc_resource_content_v1(), selector) != 0) {
        return false;
    }
    private_resources = resource;
    return true;
}
static int start(const VbcNativeAgentContextV3 *candidate) {
    if (context || !candidate || candidate->abi != VBC_AGENT_ABI_V3 ||
        candidate->size < sizeof(*candidate) || !same(candidate->id, "i18n-ru") ||
        !same(candidate->domain, "cluster") || !candidate->report || !candidate->host ||
        candidate->host->abi != VBC_HOST_ABI_V2 ||
        candidate->host->size < sizeof(*candidate->host) || !candidate->host->resolve ||
        candidate->configuration_count > 16 ||
        (candidate->configuration_count && !candidate->configuration)) {
        return 1;
    }
    context                 = candidate;
    ready                   = false;
    initialized             = false;
    loaded                  = false;
    private_resources       = nullptr;
    private_expected        = false;
    private_init_attempted  = false;
    private_authority_entry = nullptr;
    private_proof_entry     = nullptr;
    last_reason             = nullptr;
    last_state              = VBC_MODULE_WAITING_UI;
    stock_only              = false;
    stock                   = nullptr;
    for (auto &uri : uris) {
        uri = nullptr;
    }
    for (uint32_t i = 0; i < candidate->configuration_count; ++i) {
        const auto &value = candidate->configuration[i];
        if (same(value.key, "resource-mode")) {
            if (stock_only || !same(value.value, "stock-only")) {
                report(VBC_MODULE_FAILED, "unsupported resource mode");
                return 0;
            }
            stock_only = true;
        }
        int index = same(value.key, "dictionary-en")   ? 0
                    : same(value.key, "dictionary-zh") ? 1
                    : same(value.key, "dictionary-ru") ? 2
                                                       : -1;
        if (index < 0 && !same(value.key, "resource-mode")) {
            report(VBC_MODULE_FAILED, "unsupported resource configuration");
            return 0;
        }
        if (index >= 0) {
            if (uris[index] || !value.value || !*value.value) {
                report(VBC_MODULE_FAILED, "invalid dictionary binding");
                return 0;
            }
            uris[index] = value.value;
        }
    }
    const bool any_binding = uris[0] || uris[1] || uris[2];
    // Catalog normalization may provide no options. Default to the readonly
    // stock route; initialize below still requires the actual host capability.
    // Never convert partial or mixed explicit configuration into that route.
    if (!any_binding) {
        stock_only = true;
    } else if (stock_only || !uris[0] || !uris[1] || !uris[2]) {
        report(VBC_MODULE_FAILED, "invalid dictionary binding");
        return 0;
    }
    auto entry = reinterpret_cast<VbcSystemLocaleHostEntryV1>(
            candidate->host->resolve(nullptr, "vbc_system_locale_host_v1"));
    system_locale     = entry ? entry() : nullptr;
    auto object_entry = reinterpret_cast<VbcLocaleObjectHostEntryV1>(
            candidate->host->resolve(nullptr, "vbc_locale_object_host_v1"));
    objects = object_entry ? object_entry() : nullptr;
    if (!objects || objects->abi != 1 || objects->size < sizeof(*objects) ||
        !objects->prepare_current || !objects->current_owner || objects->prepare_current() == 0) {
        report(VBC_MODULE_FAILED, "locale owner capability unavailable");
        return 0;
    }
    auto observation_entry = reinterpret_cast<VbcLocaleHostEntryV1>(
            candidate->host->resolve(nullptr, "vbc_locale_host_v1"));
    observer = observation_entry ? observation_entry() : nullptr;
    if (!system_locale || system_locale->abi != 1 || system_locale->size < sizeof(*system_locale) ||
        !system_locale->observe || !observer || observer->abi != 1 ||
        observer->size < sizeof(*observer) || !observer->observe) {
        report(VBC_MODULE_FAILED, "confirmed locale capability unavailable");
        return 0;
    }
    selector   = vbc_locale_view_selector_v1();
    loader     = stock_only ? nullptr : vbc_locale_cpp_loader_v1();
    stock      = stock_only ? vbc_stock_locale_reader_v1() : nullptr;
    dictionary = vbc_locale_dictionary_reader_v1();
    // Capabilities carry verified generation bytes and proven OEM ABI; no path
    // from module configuration can authorize a private resource load.
    private_authority_entry = reinterpret_cast<AuthorityEntry>(
            candidate->host->resolve(nullptr, "vbc_private_locale_authority_v1"));
    private_proof_entry = reinterpret_cast<ProofEntry>(
            candidate->host->resolve(nullptr, "vbc_resource_content_proof_v1"));
    private_expected      = private_authority_entry != nullptr;
    private_host          = *candidate->host;
    private_host.ui_ready = objects->ui_ready;
    if (private_expected) {
        initialize_private();
    }
    if (!private_expected &&
        (!selector || selector->abi != 1 || selector->size < sizeof(*selector) ||
         !selector->initialize || !selector->select || !selector->detach ||
         (!stock_only && (!loader || loader->abi != 1 || loader->size < sizeof(*loader) ||
                          !loader->initialize || !loader->load_on_ui_frame || !loader->stop)) ||
         (stock_only && (!stock || stock->abi != 1 || stock->size < sizeof(*stock) ||
                         !stock->initialize || !stock->observe || !stock->current)) ||
         !dictionary || dictionary->abi != 1 || dictionary->size < sizeof(*dictionary) ||
         !dictionary->initialize || !dictionary->observe || !dictionary->resources_ready ||
         selector->initialize(candidate->host) ||
         (stock_only ? stock->initialize(candidate->host) : loader->initialize(candidate->host)) ||
         dictionary->initialize(candidate->host))) {
        report(VBC_MODULE_FAILED, "locale resources capability unsupported");
        return 0;
    }
    initialized = true;
    report(VBC_MODULE_WAITING_UI, "awaiting confirmed system locale");
    return 0;
}
static void engine_ready() {
    ready = true;
}
static void frame() {
    if (!context || !initialized || !ready) {
        return;
    }
    VbcSystemLocaleObservationV1 snapshot;
    if (!confirmed(snapshot)) {
        report(VBC_MODULE_WAITING_UI, "awaiting confirmed system locale");
        return;
    }
    // Admit the watermark before any deferred work, so an older snapshot cannot
    // become authoritative again while resource/property readback is pending.
    last = snapshot;
    if (private_expected && !private_resources) {
        initialize_private();
    }
    if (private_expected && private_init_attempted && !private_resources) {
        report(VBC_MODULE_FAILED, "private Russian resource capability rejected");
        return;
    }
    if (!objects->ui_ready || !objects->ui_ready() ||
        vbc_i18n_exception_prepare(context->host->resolve) != 0) {
        report(VBC_MODULE_WAITING_UI, "original exception provider pending");
        return;
    }
    if (snapshot.locale == VBC_SYSTEM_LOCALE_RU && private_expected) {
        if (!private_resources) {
            report(VBC_MODULE_WAITING_UI, "private Russian resource capability pending");
            return;
        }
        VbcPrivateLocaleReceiptV1 receipt = {};
        receipt.size                      = sizeof(receipt);
        auto result                       = private_resources->apply_on_ui_frame(&receipt);
        if (result != VBC_PRIVATE_LOCALE_APPLIED) {
            report(result == VBC_PRIVATE_LOCALE_RELOAD_REQUIRED ? VBC_MODULE_RELOAD_REQUIRED
                                                                : VBC_MODULE_WAITING_UI,
                   result == VBC_PRIVATE_LOCALE_READBACK_FAILED
                           ? "private Russian dictionary readback pending"
                   : result == VBC_PRIVATE_LOCALE_RELOAD_REQUIRED
                           ? "private Russian resources require owner restart"
                           : "private Russian resource admission pending");
            return;
        }
        // A bool load result is insufficient: require the host's full content
        // receipt, then fence the authoritative system locale once more.
        if (receipt.size != sizeof(receipt) || !receipt.verified_entries || !receipt.lease ||
            !receipt.screen || !receipt.manager || !receipt.dictionary) {
            report(VBC_MODULE_WAITING_UI, "private Russian dictionary receipt incomplete");
            return;
        }
        loaded = true;
        VbcSystemLocaleObservationV1 after;
        if (!confirmed(after) || after.locale != snapshot.locale ||
            after.revision != snapshot.revision ||
            after.endpoint_identity != snapshot.endpoint_identity ||
            after.lifecycle_generation != snapshot.lifecycle_generation) {
            report(VBC_MODULE_WAITING_UI,
                   "system locale changed during private dictionary readback");
            return;
        }
        report(VBC_MODULE_APPLIED, "confirmed Russian locale and selected dictionary");
        return;
    }
    if (private_expected) {
        if (!private_resources || !private_resources->select_builtin_on_ui_frame) {
            report(VBC_MODULE_WAITING_UI, "builtin locale capability pending");
            return;
        }
        VbcPrivateLocaleReceiptV1 receipt = {};
        receipt.size                      = sizeof(receipt);
        auto result                       = private_resources->select_builtin_on_ui_frame(
                static_cast<VbcViewLocaleV1>(snapshot.locale), &receipt);
        VbcSystemLocaleObservationV1 after;
        if (result != VBC_PRIVATE_LOCALE_APPLIED || !receipt.screen || !receipt.manager ||
            !receipt.dictionary || !confirmed(after) || after.locale != snapshot.locale ||
            after.revision != snapshot.revision ||
            after.endpoint_identity != snapshot.endpoint_identity ||
            after.lifecycle_generation != snapshot.lifecycle_generation) {
            report(result == VBC_PRIVATE_LOCALE_RELOAD_REQUIRED ? VBC_MODULE_RELOAD_REQUIRED
                                                                : VBC_MODULE_WAITING_UI,
                   "builtin locale selected dictionary readback pending");
            return;
        }
        report(VBC_MODULE_APPLIED, after.locale == VBC_SYSTEM_LOCALE_EN
                                           ? "confirmed English locale and selected dictionary"
                                           : "confirmed Chinese locale and selected dictionary");
        return;
    }
    VbcStockLocaleSnapshotV2 stock_snapshot;
    stock_snapshot.size = sizeof(stock_snapshot);
    auto stock_result   = stock_only ? stock->observe(&stock_snapshot) : VBC_LOCALE_OK;
    if (stock_only && stock_result != VBC_LOCALE_OK) {
        report(VBC_MODULE_WAITING_UI, "verified stock resources pending");
        return;
    }
    const char *bindings[3];
    for (unsigned i = 0; i < 3; ++i) {
        bindings[i] = stock_only ? stock_snapshot.dictionary_uri[i] : uris[i];
    }
    auto resource_result = stock_only ? VBC_LOADER_ATTEMPTED : loader->load_on_ui_frame();
    if (resource_result != VBC_LOADER_ATTEMPTED) {
        report(resource_result == VBC_LOADER_WAITING_UI ? VBC_MODULE_WAITING_UI
                                                        : VBC_MODULE_RELOAD_REQUIRED,
               "locale resource admission pending");
        return;
    }
    loaded                        = !stock_only;
    VbcLocaleObservationV1 actual = {};
    actual.size                   = sizeof(actual);
    const char *name              = snapshot.locale == VBC_SYSTEM_LOCALE_EN   ? "english"
                                    : snapshot.locale == VBC_SYSTEM_LOCALE_ZH ? "chinese"
                                                                              : "russian";
    auto        owner             = objects->current_owner();
    if (!owner) {
        report(VBC_MODULE_WAITING_UI, "actual locale owner pending");
        return;
    }
    auto observed   = observer->observe(static_cast<VbcLocaleOwnerV1>(owner), &actual);
    bool terminated = false;
    for (unsigned i = 0; i < sizeof(actual.locale); ++i) {
        if (!actual.locale[i]) {
            terminated = true;
            break;
        }
    }
    if (snapshot.locale == VBC_SYSTEM_LOCALE_RU &&
        dictionary->resources_ready(VBC_VIEW_LOCALE_RU, bindings[2]) != VBC_LOCALE_OK) {
        bool english = observed == VBC_LOCALE_OK && terminated && same(actual.locale, "english");
        if (!english) {
            english = selector->select(VBC_VIEW_LOCALE_EN) == VBC_LOCALE_OK;
        }
        VbcLocaleDictionaryObservationV1 fallback;
        fallback.size                = sizeof(fallback);
        fallback.dictionary_verified = 0;
        fallback.dictionary_identity = 0;
        fallback.screen_identity     = 0;
        bool verified                = english &&
                        dictionary->observe(VBC_VIEW_LOCALE_EN, bindings[0], &fallback) ==
                                VBC_LOCALE_OK &&
                        fallback.dictionary_verified == 1 && fallback.dictionary_identity &&
                        fallback.screen_identity &&
                        (!stock_only ||
                         (fallback.screen_identity == stock_snapshot.screen_identity &&
                          fallback.dictionary_identity == stock_snapshot.dictionary_identity[0] &&
                          stock->current(&stock_snapshot)));
        report(VBC_MODULE_WAITING_UI,
               verified ? "Russian resources pending; English fallback verified"
                        : "Russian resources pending; English readback pending");
        return;
    }
    if (observed != VBC_LOCALE_OK || !terminated || !same(actual.locale, name)) {
        auto result = selector->select(static_cast<VbcViewLocaleV1>(snapshot.locale));
        if (result != VBC_LOCALE_OK) {
            report(VBC_MODULE_WAITING_UI, "locale property readback pending");
            return;
        }
    }
    VbcLocaleDictionaryObservationV1 receipt;
    receipt.size                = sizeof(receipt);
    receipt.dictionary_verified = 0;
    receipt.dictionary_identity = 0;
    receipt.screen_identity     = 0;
    if (dictionary->observe(static_cast<VbcViewLocaleV1>(snapshot.locale),
                            bindings[snapshot.locale - 1], &receipt) != VBC_LOCALE_OK ||
        receipt.dictionary_verified != 1 || !receipt.dictionary_identity ||
        !receipt.screen_identity ||
        (stock_only && (receipt.screen_identity != stock_snapshot.screen_identity ||
                        receipt.dictionary_identity !=
                                stock_snapshot.dictionary_identity[snapshot.locale - 1]))) {
        if (snapshot.locale == VBC_SYSTEM_LOCALE_RU) {
            // Screen otherwise falls back to neutral, which may be Chinese.
            // Keep RU pending and select English through the genuine property
            // path until its signed Russian dictionary becomes available.
            if (selector->select(VBC_VIEW_LOCALE_EN) == VBC_LOCALE_OK) {
                VbcLocaleDictionaryObservationV1 fallback;
                fallback.size                = sizeof(fallback);
                fallback.dictionary_verified = 0;
                fallback.dictionary_identity = 0;
                fallback.screen_identity     = 0;
                bool verified =
                        dictionary->observe(VBC_VIEW_LOCALE_EN, bindings[0], &fallback) ==
                                VBC_LOCALE_OK &&
                        fallback.dictionary_verified == 1 && fallback.dictionary_identity &&
                        fallback.screen_identity &&
                        (!stock_only ||
                         (fallback.screen_identity == stock_snapshot.screen_identity &&
                          fallback.dictionary_identity == stock_snapshot.dictionary_identity[0] &&
                          stock->current(&stock_snapshot)));
                report(VBC_MODULE_WAITING_UI,
                       verified ? "Russian dictionary pending; English fallback verified"
                                : "Russian dictionary pending; English readback pending");
                return;
            }
        }
        report(VBC_MODULE_WAITING_UI, "selected dictionary readback pending");
        return;
    }
    if (stock_only ? !stock->current(&stock_snapshot)
                   : loader->load_on_ui_frame() != VBC_LOADER_ATTEMPTED) {
        report(VBC_MODULE_RELOAD_REQUIRED, "resource lifetime changed during dictionary readback");
        return;
    }
    VbcSystemLocaleObservationV1 after;
    bool                         current = confirmed(after);
    if (!current || after.locale != snapshot.locale || after.revision != snapshot.revision ||
        after.endpoint_identity != snapshot.endpoint_identity ||
        after.lifecycle_generation != snapshot.lifecycle_generation) {
        if (current) {
            last = after;
        }
        report(VBC_MODULE_WAITING_UI, "system locale changed during dictionary readback");
        return;
    }
    report(VBC_MODULE_APPLIED, after.locale == VBC_SYSTEM_LOCALE_EN
                                       ? "confirmed English locale and selected dictionary"
                               : after.locale == VBC_SYSTEM_LOCALE_ZH
                                       ? "confirmed Chinese locale and selected dictionary"
                                       : "confirmed Russian locale and selected dictionary");
}
static void             data(const void *, uint32_t) {}
static VbcStopOutcomeV2 stop() {
    if (!context) {
        return VBC_STOP_RESTORED;
    }
    VbcStopOutcomeV2 result = VBC_STOP_RESTORED;
    if (private_resources && private_resources->stop_on_ui_frame() != VBC_STOP_RESTORED) {
        result = VBC_STOP_RELOAD_REQUIRED;
        report(VBC_MODULE_RELOAD_REQUIRED, "private locale resource stop requires owner restart");
    }
    if (initialized && !private_expected) {
        VbcSystemLocaleObservationV1 snapshot;
        if (!confirmed(snapshot) || snapshot.locale == VBC_SYSTEM_LOCALE_RU ||
            selector->select(static_cast<VbcViewLocaleV1>(snapshot.locale)) != VBC_LOCALE_OK) {
            result = VBC_STOP_RELOAD_REQUIRED;
        } else {
            last = snapshot;
            VbcSystemLocaleObservationV1 after;
            if (!confirmed(after) || after.locale != snapshot.locale ||
                after.revision != snapshot.revision ||
                after.endpoint_identity != snapshot.endpoint_identity ||
                after.lifecycle_generation != snapshot.lifecycle_generation ||
                selector->detach() != VBC_STOP_RESTORED) {
                result = VBC_STOP_RELOAD_REQUIRED;
            }
        }
        if ((!stock_only && loader->stop() != VBC_STOP_RESTORED) || loaded) {
            result = VBC_STOP_RELOAD_REQUIRED;
        }
    }
    context     = nullptr;
    initialized = false;
    ready       = false;
    return result;
}
} // namespace
extern "C" const VbcNativeAgentV3 *vbc_native_agent_v3() {
    static const VbcNativeAgentV3 api = {VBC_AGENT_ABI_V3, sizeof(api), "i18n-ru", "cluster", start,
                                         engine_ready,     frame,       data,      stop};
    return &api;
}
