#include "dictionary_reader.h"
#include "voboost_locale_object_host_v1.h"
namespace {
struct View {
    const char *data;
    size_t      size;
};
struct Shared {
    void *object, *owner;
    ~Shared() {}
};
struct BorrowedShared {
    void *object, *owner;
};
using Screen            = Shared (*)();
using Release           = void (*)(void *);
using AcquireDictionary = Shared (*)(void *);
using FindDictionary    = Shared (*)(const void *, View);
using Cast              = void *(*)(const void *, const void *, const void *, ptrdiff_t);
using FinalValue        = const void *(*)(const void *, void *);
using Manager           = void *(*)(const void *);
using AcquireResource   = Shared (*)(void *, View);
using Loaded            = bool (*)(const void *);
using Entry             = const VbcLocaleHostV1 *(*)();
static const VbcHostV2             *host;
static const VbcLocaleHostV1       *observer;
static const VbcLocaleObjectHostV1 *objects;
static Screen                       screen;
static Release                      release;
static AcquireDictionary            acquire_dictionary;
static FindDictionary               find_dictionary;
static Cast                         cast;
static FinalValue                   final_value;
static Manager                      manager;
static AcquireResource              acquire_resource;
static Loaded                       loaded;
static const void                  *dictionary_type, *selector_type, *resource_type;
static void                       **selected_property;
static void                         release_owner(void *owner) noexcept {
    if (owner) {
        release(owner);
    }
}
struct Guard {
    void *owner;
    ~Guard() {
        release_owner(owner);
    }
};
static bool same(const char *a, const char *b) {
    if (!a || !b) {
        return false;
    }
    while (*a && *a == *b) {
        ++a;
        ++b;
    }
    return *a == *b;
}
static void clear(VbcLocaleDictionaryObservationV1 *out) {
    auto bytes = reinterpret_cast<unsigned char *>(out);
    for (size_t i = 0; i < sizeof(*out); ++i) {
        bytes[i] = 0;
    }
    out->size = sizeof(*out);
}
static int initialize(const VbcHostV2 *candidate) {
    host     = nullptr;
    observer = nullptr;
    if (!candidate || candidate->abi != VBC_HOST_ABI_V2 || candidate->size < sizeof(*candidate) ||
        !candidate->resolve || !candidate->ui_ready) {
        return 1;
    }
    auto resolve = candidate->resolve;
    auto entry   = reinterpret_cast<Entry>(resolve(nullptr, "vbc_locale_host_v1"));
    auto api     = entry ? entry() : nullptr;
    if (!api || api->abi != 1 || api->size < sizeof(*api) || !api->observe || !api->prepare) {
        return 1;
    }
    auto object_entry = reinterpret_cast<VbcLocaleObjectHostEntryV1>(
            candidate->resolve(nullptr, "vbc_locale_object_host_v1"));
    objects = object_entry ? object_entry() : nullptr;
    if (!objects || objects->abi != 1 || objects->size < sizeof(*objects) ||
        !objects->property_object || !objects->property_descriptor || !objects->ui_ready ||
        !objects->prepare_current || !objects->current_owner) {
        return 1;
    }
    if (objects->prepare_current() == 0) {
        return 1;
    }
    const char *ui     = "/lib64/libkzcoreui.so";
    screen             = reinterpret_cast<Screen>(resolve(nullptr, "_Z20getApplicationScreenv"));
    release            = reinterpret_cast<Release>(resolve(
            nullptr, "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv"));
    acquire_dictionary = reinterpret_cast<AcquireDictionary>(
            resolve(ui, "_ZN5kanzi4Node25acquireResourceDictionaryEv"));
    find_dictionary = reinterpret_cast<FindDictionary>(
            resolve(ui, "_ZNK5kanzi18ResourceDictionary14findDictionaryEN5boost17basic_string_"
                        "viewIcSt11char_traitsIcEEE"));
    cast        = reinterpret_cast<Cast>(resolve(nullptr, "__dynamic_cast"));
    final_value = reinterpret_cast<FinalValue>(
            resolve("/lib64/libkzcore.so", "_ZNK5kanzi14PropertyObject19getFinalValueSourceERNS_"
                                           "30AbstractPropertyTypeDescriptorE"));
    manager = reinterpret_cast<Manager>(resolve(ui, "_ZNK5kanzi6Object18getResourceManagerEv"));
    acquire_resource = reinterpret_cast<AcquireResource>(
            resolve(ui, "_ZN5kanzi15ResourceManager18tryAcquireResourceEN5boost17basic_string_"
                        "viewIcSt11char_traitsIcEEE"));
    loaded            = reinterpret_cast<Loaded>(resolve(ui, "_ZNK5kanzi8Resource8isLoadedEv"));
    dictionary_type   = resolve(ui, "_ZTIN5kanzi18ResourceDictionaryE");
    selector_type     = resolve(ui, "_ZTIN5kanzi26ResourceDictionarySelectorE");
    resource_type     = resolve(ui, "_ZTIN5kanzi8ResourceE");
    selected_property = reinterpret_cast<void **>(
            resolve(ui, "_ZN5kanzi26ResourceDictionarySelector26SelectedDictionaryPropertyE"));
    if (!screen || !release || !acquire_dictionary || !find_dictionary || !cast || !final_value ||
        !manager || !acquire_resource || !loaded || !dictionary_type || !selector_type ||
        !resource_type || !selected_property || !*selected_property) {
        return 1;
    }
    host     = candidate;
    observer = api;
    return 0;
}
static VbcLocaleResultV1 read(VbcViewLocaleV1 locale, const char *uri,
                              VbcLocaleDictionaryObservationV1 *out, bool selected_required) {
    if (!out || out->size < sizeof(*out)) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    clear(out);
    const char *name = locale == VBC_VIEW_LOCALE_EN   ? "english"
                       : locale == VBC_VIEW_LOCALE_ZH ? "chinese"
                       : locale == VBC_VIEW_LOCALE_RU ? "russian"
                                                      : nullptr;
    if (!host || !observer || !name || !uri) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    size_t n = 0;
    while (n < VBC_LOCALE_RESOURCE_URI_BYTES && uri[n]) {
        if (static_cast<unsigned char>(uri[n]) < 32) {
            return VBC_LOCALE_UNSUPPORTED;
        }
        ++n;
    }
    if (n >= VBC_LOCALE_RESOURCE_URI_BYTES || n < 7) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    const char prefix[] = "kzb://";
    for (unsigned i = 0; i < 6; ++i) {
        if (uri[i] != prefix[i]) {
            return VBC_LOCALE_UNSUPPORTED;
        }
    }
    const char *tail = uri;
    for (size_t i = 0; i < n; ++i) {
        if (uri[i] == '/') {
            tail = uri + i + 1;
        }
    }
    if (!same(tail, name)) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    if (!objects->ui_ready()) {
        return VBC_LOCALE_WAITING_UI;
    }
    VbcLocaleObservationV1 observed = {};
    observed.size                   = sizeof(observed);
    auto owner                      = objects->current_owner();
    if (!owner) {
        return VBC_LOCALE_WAITING_IDENTITY;
    }
    auto result = observer->observe(static_cast<VbcLocaleOwnerV1>(owner), &observed);
    if (result != VBC_LOCALE_OK) {
        return result;
    }
    bool terminated = false;
    for (unsigned i = 0; i < sizeof(observed.locale); ++i) {
        if (!observed.locale[i]) {
            terminated = true;
            break;
        }
    }
    if (!terminated || !(observed.capabilities & VBC_LOCALE_CAN_OBSERVE) ||
        !observed.screen_identity || (selected_required && !same(observed.locale, name))) {
        return VBC_LOCALE_READBACK_FAILED;
    }
    try {
        Shared current = screen();
        Guard  screen_guard{current.owner};
        if (!current.object || !current.owner ||
            reinterpret_cast<uintptr_t>(current.object) != observed.screen_identity) {
            return VBC_LOCALE_WAITING_UI;
        }
        void *resource_manager = manager(current.object);
        if (!resource_manager) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        Shared expected = acquire_resource(resource_manager, {uri, n});
        Guard  expected_guard{expected.owner};
        if (!expected.object || !expected.owner || !loaded(expected.object)) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        void *expected_dictionary = cast(expected.object, resource_type, dictionary_type, 0);
        if (!expected_dictionary) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        if (!selected_required) {
            return VBC_LOCALE_OK;
        }
        Shared root = acquire_dictionary(current.object);
        Guard  root_guard{root.owner};
        if (!root.object || !root.owner) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        Shared locales = find_dictionary(root.object, {"Locales", 7});
        Guard  locales_guard{locales.owner};
        if (!locales.object || !locales.owner) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        void *selector = cast(locales.object, dictionary_type, selector_type, 0);
        if (!selector) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        void *object = objects->property_object(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT, selector);
        const void *property = objects->property_descriptor(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT);
        if (!object || !property) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        const auto selected = static_cast<const BorrowedShared *>(
                final_value(object, *static_cast<void *const *>(property)));

        if (!selected || !selected->object || !selected->owner) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        void *selected_dictionary = cast(selected->object, resource_type, dictionary_type, 0);
        if (!selected_dictionary || selected_dictionary != expected_dictionary) {
            return VBC_LOCALE_READBACK_FAILED;
        }
        out->dictionary_verified = 1;
        out->screen_identity     = observed.screen_identity;
        out->dictionary_identity = reinterpret_cast<uintptr_t>(selected_dictionary);
        for (size_t i = 0; name[i]; ++i) {
            out->locale[i] = name[i];
        }
        for (size_t i = 0; i < n; ++i) {
            out->resource_uri[i] = uri[i];
        }
        return VBC_LOCALE_OK;
    } catch (...) {
        clear(out);
        return VBC_LOCALE_READBACK_FAILED;
    }
}
static VbcLocaleResultV1 observe(VbcViewLocaleV1 locale, const char *uri,
                                 VbcLocaleDictionaryObservationV1 *out) {
    return read(locale, uri, out, true);
}
static VbcLocaleResultV1 resources_ready(VbcViewLocaleV1 locale, const char *uri) {
    VbcLocaleDictionaryObservationV1 out;
    out.size = sizeof(out);
    return read(locale, uri, &out, false);
}

} // namespace
extern "C" const VbcLocaleDictionaryReaderV1 *vbc_locale_dictionary_reader_v1() {
    static const VbcLocaleDictionaryReaderV1 api = {1, sizeof(api), initialize, observe,
                                                    resources_ready};
    return &api;
}
