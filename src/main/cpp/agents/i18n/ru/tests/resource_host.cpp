#include "../src/resource_host.h"
#include "voboost_locale_object_host_v1.h"
#include <atomic>
#include <cassert>
#include <cstring>
#include <stdexcept>
#include <thread>

extern "C" const VbcLocaleViewSelectorV1 *vbc_locale_view_selector_v1();

namespace {
struct View {
    const void *data;
    size_t      size;
};
struct Shared {
    void *object, *owner;
    ~Shared() {}
};
struct Borrowed {
    void *object, *owner;
};
static int screen_object, manager_object, root_object, selector_object, stock_dictionary,
        chinese_dictionary, private_dictionary, owner_object;
static int                   resource_type, dictionary_type, selector_type, property_type;
static void                 *descriptor   = &property_type;
static void                 *locale_property = &property_type;
static Borrowed              selected     = {&stock_dictionary, &owner_object};
static uint64_t              active_token = 1;
static const char           *locale       = "english";
static unsigned              adds, retains, reads, releases, borrows;
static bool                  retained, retire_in_probe, cross_stop, builtin_stuck, builtin_stale;
static bool                  builtin_uri_known = true, builtin_uri_mismatch, builtin_rebind;
static uint32_t              owner_role        = 1;
static std::atomic<unsigned> barrier;
static bool authority_live = true, pin_allowed = true, is_loaded = true, compatible = true,
            bad_content, throw_load, select_ok = true, selected_matches = true, wrong_locale,
            stale_read;
static unsigned                          candidates = 1;
static const VbcPrivateLocaleResourceV1 *api;
static bool                     cancel_compatible, cancel_begin, cancel_retain, recursive_apply;
static VbcStopOutcomeV2         cancellation_result = VBC_STOP_FAILED;
static VbcPrivateLocaleResultV1 nested_result       = VBC_PRIVATE_LOCALE_APPLIED;
static const unsigned char      pack[16]            = {'K', 'Z', 'B', 'F', 3};
static const char               uri[] = "kzb://voboost-localization/Locales/voboost-ru-gauge";
static const VbcPrivateLocaleEntryV1 entries[] = {
        {{"speed", 5}, {"Скорость", sizeof("Скорость") - 1}},
        {{"power", 5}, {"Мощность", sizeof("Мощность") - 1}}};
static uint32_t count() {
    return candidates;
}
static int snapshot(uint32_t index, VbcPrivateLocaleLeaseV1 *out) {
    if (index >= candidates)
        return 0;
    ++borrows;
    *out = {sizeof(*out),
            VBC_LOCALE_GAUGE,
            active_token + index,
            pack,
            sizeof(pack),
            {uri, sizeof(uri) - 1},
            entries,
            2};
    return 1;
}
static void release_snapshot(uint64_t) {
    assert(borrows);
    --borrows;
}
static int current(uint64_t token) {
    return authority_live && token >= active_token && token < active_token + candidates;
}
static int retain(uint64_t token) {
    assert(current(token));
    ++retains;
    assert(borrows);
    retained = pin_allowed;
    if (cancel_retain) {
        cancel_retain       = false;
        cancellation_result = api->stop_on_ui_frame();
    }
    return pin_allowed;
}
static int contract(const void *dictionary, const VbcPrivateLocaleEntryV1 *values, size_t n) {
    assert(dictionary == &stock_dictionary);
    assert(values == entries && n == 2 && borrows);
    if (retire_in_probe) {
        authority_live = false;
        assert(borrows);
    }
    if (cross_stop) {
        barrier.store(1);
        while (barrier.load() != 2) {
            std::this_thread::yield();
        }
    }
    if (cancel_compatible) {
        cancel_compatible   = false;
        cancellation_result = api->stop_on_ui_frame();
    }
    if (recursive_apply) {
        recursive_apply                   = false;
        VbcPrivateLocaleReceiptV1 receipt = {};
        receipt.size                      = sizeof(receipt);
        nested_result                     = api->apply_on_ui_frame(&receipt);
    }
    return compatible;
}
static int read_value(const void *dictionary, VbcPrivateLocaleTextV1 key,
                      VbcPrivateLocaleTextV1 *out) {
    assert(dictionary == &private_dictionary && borrows && retained);
    ++reads;
    if (stale_read && reads == 2)
        authority_live = false;
    if (bad_content) {
        *out = {"wrong", 5};
        return 1;
    }
    for (const auto &entry : entries)
        if (entry.key.size == key.size && !std::memcmp(entry.key.data, key.data, key.size)) {
            *out = entry.value;
            return 1;
        }
    return 0;
}
static Shared screen() {
    return {&screen_object, &owner_object};
}
static void release(void *owner) {
    assert(owner == &owner_object);
    ++releases;
}
static void *manager(const void *screen) {
    assert(screen == &screen_object);
    return &manager_object;
}
static void add(void *rm, View bytes) {
    assert(rm == &manager_object && bytes.data == pack && bytes.size == sizeof(pack));
    ++adds;
    if (throw_load)
        throw std::runtime_error("load");
}
static Shared acquire(void *rm, View value) {
    assert(rm == &manager_object);
    std::string uri(static_cast<const char *>(value.data), value.size);
    if (uri == ::uri)
        return adds ? Shared{&private_dictionary, &owner_object} : Shared{nullptr, nullptr};
    if (builtin_uri_known && (uri == "kzb://gauge_normal/Locales/english" ||
                              uri == "kzb://gauge_normal/Locales/chinese")) {
        if (builtin_rebind)
            selected = {&private_dictionary, &owner_object};
        return {builtin_uri_mismatch                          ? &private_dictionary
                : uri == "kzb://gauge_normal/Locales/chinese" ? &chinese_dictionary
                                                              : &stock_dictionary,
                &owner_object};
    }
    return {nullptr, nullptr};
}
static bool loaded(const void *resource) {
    assert(resource == &private_dictionary || resource == &stock_dictionary ||
           resource == &chinese_dictionary);
    return is_loaded;
}
static Shared root(void *screen) {
    assert(screen == &screen_object);
    return {&root_object, &owner_object};
}
static Shared find(const void *dictionary, View name) {
    assert(dictionary == &root_object && name.size == 7 && !std::memcmp(name.data, "Locales", 7));
    return {&selector_object, &owner_object};
}
static void *cast(const void *object, const void *, const void *to, ptrdiff_t) {
    if (to == &selector_type && object == &selector_object)
        return &selector_object;
    if (to == &dictionary_type && (object == &stock_dictionary || object == &private_dictionary ||
                                   object == &chinese_dictionary))
        return const_cast<void *>(object);
    return nullptr;
}
static const void *final_value(const void *object, void *property) {
    assert(object == &selector_object && property == &property_type);
    return &selected;
}
static bool select_dictionary(void *selector, View full_uri) {
    assert(selector == &selector_object && full_uri.size == sizeof(uri) - 1 &&
           !std::memcmp(full_uri.data, uri, full_uri.size));
    if (selected_matches)
        selected = {&private_dictionary, &owner_object};
    return select_ok;
}
static int ui_ready() {
    return 1;
}
static VbcLocaleResultV1 prepare(VbcLocaleOwnerV1 owner) {
    assert(owner == VBC_LOCALE_GAUGE);
    return VBC_LOCALE_OK;
}
static VbcLocaleResultV1 observe(VbcLocaleOwnerV1 owner, VbcLocaleObservationV1 *out) {
    assert(owner == VBC_LOCALE_GAUGE);
    *out                 = {};
    out->size            = sizeof(*out);
    out->owner           = owner;
    out->capabilities    = VBC_LOCALE_CAN_OBSERVE;
    out->screen_identity = reinterpret_cast<uintptr_t>(&screen_object);
    std::strcpy(out->locale, locale);
    return VBC_LOCALE_OK;
}
static void *property_object(VbcLocaleObjectKindV1 kind, void *object) {
    if (kind == VBC_LOCALE_SCREEN_OBJECT && object == &screen_object) {
        return object;
    }
    assert(kind == VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT && object == &selector_object);
    return object;
}
static const void *property_descriptor(VbcLocaleObjectKindV1 kind) {
    if (kind == VBC_LOCALE_SCREEN_OBJECT) {
        return &locale_property;
    }
    assert(kind == VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT);
    return &descriptor;
}
static uint32_t current_owner() {
    return owner_role;
}
static int prepare_current() {
    return 1;
}
static void set_locale(void *object, const void *property, View value) {
    assert(object == &screen_object && property == &locale_property);
    bool english = value.size == 7 && !std::memcmp(value.data, "english", 7);
    bool chinese = value.size == 7 && !std::memcmp(value.data, "chinese", 7);
    assert(english || chinese);
    locale = english ? "english" : "chinese";
    selected = {english ? &stock_dictionary : &chinese_dictionary, &owner_object};
}
static const VbcLocaleObjectHostV1 *objects() {
    static const VbcLocaleObjectHostV1 api = {
            1, sizeof(api), property_object, property_descriptor, prepare_current, current_owner,
            ui_ready};
    return &api;
}
static const VbcLocaleHostV1 *observation() {
    static const VbcLocaleHostV1 api = {1, sizeof(api), observe, prepare};
    return &api;
}
static void *resolve(const char *, const char *name) {
#define MAP(symbol, fn)                                                                            \
    if (!std::strcmp(name, symbol))                                                                \
    return reinterpret_cast<void *>(fn)
    MAP("vbc_locale_object_host_v1", objects);
    MAP("vbc_locale_host_v1", observation);
    MAP("_ZN5kanzi14PropertyObject11setPropertyINSt7__cxx1112basic_stringIcSt11char_"
        "traitsIcESaIcEEEEEvRKNS_12PropertyTypeIT_vEENSA_6Traits13ParameterTypeE", set_locale);
    MAP("_ZN5kanzi4Node14LocalePropertyB5cxx11E", &locale_property);
    MAP("_Z20getApplicationScreenv", screen);
    MAP("_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv", release);
    MAP("_ZNK5kanzi6Object18getResourceManagerEv", manager);
    MAP("_ZN5kanzi15ResourceManager10addKzbFileEN5boost17basic_string_viewIKhSt11char_traitsIS3_"
        "EEE",
        add);
    MAP("_ZN5kanzi15ResourceManager18tryAcquireResourceEN5boost17basic_string_viewIcSt11char_"
        "traitsIcEEE",
        acquire);
    MAP("_ZNK5kanzi8Resource8isLoadedEv", loaded);
    MAP("_ZN5kanzi4Node25acquireResourceDictionaryEv", root);
    MAP("_ZNK5kanzi18ResourceDictionary14findDictionaryEN5boost17basic_string_viewIcSt11char_"
        "traitsIcEEE",
        find);
    MAP("__dynamic_cast", cast);
    MAP("_ZNK5kanzi14PropertyObject19getFinalValueSourceERNS_30AbstractPropertyTypeDescriptorE",
        final_value);
    MAP("_ZN5kanzi26ResourceDictionarySelector16selectDictionaryEN5boost17basic_string_"
        "viewIcSt11char_traitsIcEEE",
        select_dictionary);
    MAP("_ZTIN5kanzi8ResourceE", &resource_type);
    MAP("_ZTIN5kanzi18ResourceDictionaryE", &dictionary_type);
    MAP("_ZTIN5kanzi26ResourceDictionarySelectorE", &selector_type);
#undef MAP
    return nullptr;
}
static int selector_initialize(const VbcHostV2 *) {
    return 0;
}
static VbcLocaleResultV1 begin() {
    if (cancel_begin) {
        cancel_begin        = false;
        cancellation_result = api->stop_on_ui_frame();
    }
    return VBC_LOCALE_OK;
}
static VbcLocaleResultV1 choose(VbcViewLocaleV1 value) {
    locale = value == VBC_VIEW_LOCALE_EN   ? "english"
             : value == VBC_VIEW_LOCALE_ZH ? "chinese"
             : wrong_locale                ? "english"
                                           : "russian";
    if (value != VBC_VIEW_LOCALE_RU && !builtin_stuck)
        selected = {value == VBC_VIEW_LOCALE_ZH ? &chinese_dictionary : &stock_dictionary,
                    &owner_object};
    if (builtin_stale)
        authority_live = false;
    return VBC_LOCALE_OK;
}
static VbcStopOutcomeV2 stop() {
    locale   = "english";
    selected = {&stock_dictionary, &owner_object};
    return VBC_STOP_RESTORED;
}
} // namespace
int main(int argc, char **argv) {
    assert(argc == 2);
    const char *test                      = argv[1];
    VbcHostV2   host                      = {};
    host.abi                              = VBC_HOST_ABI_V2;
    host.size                             = sizeof(host);
    host.resolve                          = resolve;
    host.ui_ready                         = ui_ready;
    VbcPrivateLocaleAuthorityV1 authority = {1,      sizeof(authority), count, snapshot, current,
                                             retain, release_snapshot};
    VbcPrivateLocaleContentV1   content   = {1, sizeof(content), contract, read_value};
    VbcLocaleViewSelectorV1     selector  = {
            1, sizeof(selector), selector_initialize, begin, choose, stop, stop};
    api = vbc_private_locale_resource_v1();
    assert(api->abi == 1);
    if (!std::strcmp(test, "builtin-off-on") || !std::strcmp(test, "builtin-detach-denied")) {
        // Exercise both real components: selecting EN/ZH latches the selector even
        // when no private pack has reached addKzbFile yet.
        auto real_selector = vbc_locale_view_selector_v1();
        assert(!real_selector->initialize(&host));
        assert(!api->initialize(&host, &authority, &content, real_selector));
        for (auto choice : {VBC_VIEW_LOCALE_EN, VBC_VIEW_LOCALE_ZH}) {
            VbcPrivateLocaleReceiptV1 receipt = {};
            receipt.size = sizeof(receipt);
            assert(api->select_builtin_on_ui_frame(choice, &receipt) ==
                   VBC_PRIVATE_LOCALE_APPLIED);
            assert(adds == 0 && retains == 0);
            if (!std::strcmp(test, "builtin-detach-denied")) {
                locale = "russian";
                assert(api->stop_on_ui_frame() == VBC_STOP_RELOAD_REQUIRED);
                return 0;
            }
            assert(api->stop_on_ui_frame() == VBC_STOP_RESTORED);
            assert(!std::strcmp(locale, choice == VBC_VIEW_LOCALE_EN ? "english" : "chinese"));
            assert(!real_selector->initialize(&host));
            assert(!api->initialize(&host, &authority, &content, real_selector));
        }
        assert(api->stop_on_ui_frame() == VBC_STOP_RESTORED);
        return 0;
    }
    if (!std::strcmp(test, "missing-authority")) {
        assert(api->initialize(&host, nullptr, &content, &selector));
        return 0;
    }
    if (!std::strcmp(test, "missing-content")) {
        assert(api->initialize(&host, &authority, nullptr, &selector));
        return 0;
    }
    assert(!api->initialize(&host, &authority, &content, &selector));
    if (!std::strcmp(test, "retire-during-probe"))
        retire_in_probe = true;
    if (!std::strcmp(test, "cross-thread-stop"))
        cross_stop = true;
    if (!std::strcmp(test, "stop-compatible"))
        cancel_compatible = true;
    if (!std::strcmp(test, "stop-begin"))
        cancel_begin = true;
    if (!std::strcmp(test, "stop-retain"))
        cancel_retain = true;
    if (!std::strcmp(test, "recursive-apply"))
        recursive_apply = true;
    if (!std::strcmp(test, "none")) {
        candidates = 0;
    }
    if (!std::strcmp(test, "ambiguous")) {
        candidates = 2;
    }
    if (!std::strcmp(test, "incompatible")) {
        compatible = false;
    }
    if (!std::strcmp(test, "retain-denied")) {
        pin_allowed = false;
    }
    if (!std::strcmp(test, "unloaded")) {
        is_loaded = false;
    }
    if (!std::strcmp(test, "wrong-content")) {
        bad_content = true;
    }
    if (!std::strcmp(test, "throw-load")) {
        throw_load = true;
    }
    if (!std::strcmp(test, "wrong-selection")) {
        selected_matches = false;
    }
    if (!std::strcmp(test, "wrong-locale")) {
        wrong_locale = true;
    }
    if (!std::strcmp(test, "stale-during-read")) {
        stale_read = true;
    }
    std::thread stopper;
    if (cross_stop)
        stopper = std::thread([] {
            while (barrier.load() != 1) {
                std::this_thread::yield();
            }
            cancellation_result = api->stop_on_ui_frame();
            barrier.store(2);
        });
    VbcPrivateLocaleReceiptV1 receipt = {};
    receipt.size                      = sizeof(receipt);
    auto result                       = api->apply_on_ui_frame(&receipt);
    if (stopper.joinable())
        stopper.join();
    assert(borrows == 0);
    if (!std::strcmp(test, "cross-thread-stop") || !std::strncmp(test, "stop-", 5)) {
        assert(cancellation_result == VBC_STOP_RELOAD_REQUIRED);
        assert(adds == 0 && receipt.verified_entries == 0 && result != VBC_PRIVATE_LOCALE_APPLIED);
        return 0;
    }
    if (!std::strcmp(test, "recursive-apply"))
        assert(nested_result == VBC_PRIVATE_LOCALE_UNSUPPORTED);
    if (!std::strcmp(test, "none")) {
        assert(result == VBC_PRIVATE_LOCALE_WAITING_PACK && adds == 0);
        assert(api->stop_on_ui_frame() == VBC_STOP_RESTORED);
    } else if (!std::strcmp(test, "ambiguous") || !std::strcmp(test, "incompatible")) {
        assert(result == VBC_PRIVATE_LOCALE_UNSUPPORTED && adds == 0);
    } else if (!std::strcmp(test, "retire-during-probe")) {
        assert(result != VBC_PRIVATE_LOCALE_APPLIED && adds == 0);
    } else if (!std::strcmp(test, "retain-denied")) {
        assert(result == VBC_PRIVATE_LOCALE_WAITING_PACK && adds == 0);
    } else if (!std::strcmp(test, "unloaded")) {
        assert(result == VBC_PRIVATE_LOCALE_WAITING_PACK && adds == 1 &&
               receipt.verified_entries == 0);
        assert(api->stop_on_ui_frame() == VBC_STOP_RELOAD_REQUIRED);
    } else if (!std::strcmp(test, "throw-load") || !std::strcmp(test, "stale-during-read")) {
        assert(result == VBC_PRIVATE_LOCALE_RELOAD_REQUIRED && adds == 1 &&
               receipt.verified_entries == 0);
        assert(api->stop_on_ui_frame() == VBC_STOP_RELOAD_REQUIRED);
    } else if (!std::strcmp(test, "wrong-content") || !std::strcmp(test, "wrong-selection") ||
               !std::strcmp(test, "wrong-locale")) {
        assert(result == VBC_PRIVATE_LOCALE_READBACK_FAILED && receipt.verified_entries == 0);
        assert(api->stop_on_ui_frame() == VBC_STOP_RELOAD_REQUIRED);
    } else {
        assert(result == VBC_PRIVATE_LOCALE_APPLIED && receipt.verified_entries == 2 &&
               receipt.dictionary == reinterpret_cast<uintptr_t>(&private_dictionary) &&
               adds == 1 && retains == 1 && reads == 2);
        if (!std::strcmp(test, "generation-change")) {
            active_token = 5;
            receipt.size = sizeof(receipt);
            assert(api->apply_on_ui_frame(&receipt) == VBC_PRIVATE_LOCALE_RELOAD_REQUIRED &&
                   adds == 1);
        }
        if (std::strcmp(test, "generation-change")) {
            VbcPrivateLocaleReceiptV1 builtin = {};
            builtin.size                      = sizeof(builtin);
            builtin_stuck                     = true;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                   VBC_PRIVATE_LOCALE_READBACK_FAILED);
            builtin_stuck     = false;
            builtin_uri_known = false;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                   VBC_PRIVATE_LOCALE_READBACK_FAILED);
            builtin_uri_known    = true;
            builtin_uri_mismatch = true;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                   VBC_PRIVATE_LOCALE_READBACK_FAILED);
            builtin_uri_mismatch = false;
            builtin_rebind       = true;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                   VBC_PRIVATE_LOCALE_READBACK_FAILED);
            builtin_rebind = false;
            owner_role     = 0;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                   VBC_PRIVATE_LOCALE_READBACK_FAILED);
            owner_role = 1;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                           VBC_PRIVATE_LOCALE_APPLIED &&
                   builtin.dictionary == reinterpret_cast<uintptr_t>(&stock_dictionary) &&
                   !std::strcmp(locale, "english"));
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_ZH, &builtin) ==
                           VBC_PRIVATE_LOCALE_APPLIED &&
                   builtin.dictionary == reinterpret_cast<uintptr_t>(&chinese_dictionary) &&
                   !std::strcmp(locale, "chinese"));
            builtin_stale = true;
            assert(api->select_builtin_on_ui_frame(VBC_VIEW_LOCALE_EN, &builtin) ==
                   VBC_PRIVATE_LOCALE_RELOAD_REQUIRED);
        }
        assert(api->stop_on_ui_frame() == VBC_STOP_RELOAD_REQUIRED);
        assert(!std::strcmp(locale, "english"));
    }
    assert(releases > 0 || adds == 0);
}
