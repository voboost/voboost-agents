#include "view_selector.h"
#include "voboost_locale_object_host_v1.h"
namespace {
/* These borrowed ABI views match existing locale_observer/preload adapters.
 * Retained A9 and A11 setter disassembly separately proves x2=data,x3=size.
 * No GNU string storage, constructor, destructor or by-value call exists here. */
struct View {
    const char *data;
    size_t      size;
};
struct ScreenReference {
    void *object, *owner;
    ~ScreenReference() {}
};
using Screen  = ScreenReference (*)();
using Release = void (*)(void *);
using Setter  = void (*)(void *, const void *, View);
using Entry   = const VbcLocaleHostV1 *(*)();
static const VbcHostV2             *host;
static const VbcLocaleHostV1       *observer;
static const VbcLocaleObjectHostV1 *objects;
static Screen                       screen;
static Release                      release;
static Setter                       setter;
static void                         release_owner(void *owner) noexcept {
    release(owner);
}
static void      **property;
static uint64_t    saved_screen;
static const char *saved_locale;
static bool        mutated, stale;
static bool        same(const char *a, const char *b) {
    if (!a || !b) {
        return false;
    }
    while (*a && *a == *b) {
        ++a;
        ++b;
    }
    return *a == *b;
}
static View view(const char *name) {
    size_t n = 0;
    while (name[n]) {
        ++n;
    }
    return {name, n};
}
static VbcLocaleResultV1 read(VbcLocaleObservationV1 &value) {
    if (!observer || !host) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    if (!objects->ui_ready()) {
        return VBC_LOCALE_WAITING_UI;
    }
    if (stale) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    value      = {};
    value.size = sizeof(value);
    auto owner = objects->current_owner();
    if (!owner) {
        return VBC_LOCALE_WAITING_IDENTITY;
    }
    auto result = observer->observe(static_cast<VbcLocaleOwnerV1>(owner), &value);
    if (result != VBC_LOCALE_OK) {
        return result;
    }
    if (!(value.capabilities & VBC_LOCALE_CAN_OBSERVE) || !value.screen_identity) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    bool terminated = false;
    for (unsigned i = 0; i < sizeof(value.locale); ++i) {
        if (!value.locale[i]) {
            terminated = true;
            break;
        }
    }
    if (!terminated || !value.locale[0]) {
        return VBC_LOCALE_READBACK_FAILED;
    }
    if (saved_screen && value.screen_identity != saved_screen) {
        stale = true;
        return VBC_LOCALE_UNSUPPORTED;
    }
    return VBC_LOCALE_OK;
}
static int initialize(const VbcHostV2 *candidate) {
    if (saved_screen || mutated || stale) {
        return 1;
    }
    host     = nullptr;
    observer = nullptr;
    screen   = nullptr;
    release  = nullptr;
    setter   = nullptr;
    property = nullptr;
    if (!candidate || candidate->abi != VBC_HOST_ABI_V2 || candidate->size < sizeof(*candidate) ||
        !candidate->resolve || !candidate->ui_ready) {
        return 1;
    }
    auto entry = reinterpret_cast<Entry>(candidate->resolve(nullptr, "vbc_locale_host_v1"));
    auto api   = entry ? entry() : nullptr;
    if (!api || api->abi != 1 || api->size < sizeof(*api) || !api->prepare || !api->observe) {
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
    screen   = reinterpret_cast<Screen>(candidate->resolve(nullptr, "_Z20getApplicationScreenv"));
    release  = reinterpret_cast<Release>(candidate->resolve(
            nullptr, "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv"));
    setter   = reinterpret_cast<Setter>(candidate->resolve(
            "/lib64/libkzcoreui.so",
            "_ZN5kanzi14PropertyObject11setPropertyINSt7__cxx1112basic_stringIcSt11char_"
              "traitsIcESaIcEEEEEvRKNS_12PropertyTypeIT_vEENSA_6Traits13ParameterTypeE"));
    property = reinterpret_cast<void **>(
            candidate->resolve("/lib64/libkzcoreui.so", "_ZN5kanzi4Node14LocalePropertyB5cxx11E"));
    if (!screen || !release || !setter || !property || !*property) {
        return 1;
    }
    host     = candidate;
    observer = api;
    return 0;
}
static VbcLocaleResultV1 begin() {
    VbcLocaleObservationV1 observed;
    auto                   result = read(observed);
    if (result != VBC_LOCALE_OK) {
        return result;
    }
    if (!saved_screen) {
        saved_screen = observed.screen_identity;
        saved_locale = same(observed.locale, "chinese")   ? "chinese"
                       : same(observed.locale, "russian") ? "russian"
                                                          : "english";
    }
    return VBC_LOCALE_OK;
}
static VbcLocaleResultV1 write(const char *name) {
    VbcLocaleObservationV1 observed;
    auto                   result = read(observed);
    if (result != VBC_LOCALE_OK) {
        return result;
    }
    ScreenReference current = screen();
    if (!current.object || !current.owner) {
        if (current.owner) {
            release_owner(current.owner);
        }
        return VBC_LOCALE_WAITING_UI;
    }
    if (reinterpret_cast<uintptr_t>(current.object) != saved_screen) {
        release_owner(current.owner);
        stale = true;
        return VBC_LOCALE_UNSUPPORTED;
    }
    mutated                    = true;
    void       *object         = objects->property_object(VBC_LOCALE_SCREEN_OBJECT, current.object);
    const void *typed_property = objects->property_descriptor(VBC_LOCALE_SCREEN_OBJECT);
    if (!object || !typed_property) {
        release_owner(current.owner);
        return VBC_LOCALE_UNSUPPORTED;
    }
    try {
        setter(object, typed_property, view(name));
    } catch (...) {
        release_owner(current.owner);
        return VBC_LOCALE_READBACK_FAILED;
    }
    release_owner(current.owner);
    result = read(observed);
    if (result != VBC_LOCALE_OK) {
        return result;
    }
    return same(observed.locale, name) ? VBC_LOCALE_OK : VBC_LOCALE_READBACK_FAILED;
}
static VbcLocaleResultV1 select(VbcViewLocaleV1 locale) {
    const char *name = locale == VBC_VIEW_LOCALE_EN   ? "english"
                       : locale == VBC_VIEW_LOCALE_ZH ? "chinese"
                       : locale == VBC_VIEW_LOCALE_RU ? "russian"
                                                      : nullptr;
    if (!name) {
        return VBC_LOCALE_UNSUPPORTED;
    }
    auto result = begin();
    return result == VBC_LOCALE_OK ? write(name) : result;
}
static VbcStopOutcomeV2 stop() {
    if (stale) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    if (mutated && (!saved_locale || write(saved_locale) != VBC_LOCALE_OK)) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    saved_screen = 0;
    saved_locale = nullptr;
    mutated      = false;
    return VBC_STOP_RESTORED;
}
static VbcStopOutcomeV2 detach() {
    if (stale) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    if (mutated) {
        VbcLocaleObservationV1 observed;
        if (read(observed) != VBC_LOCALE_OK ||
            (!same(observed.locale, "english") && !same(observed.locale, "chinese"))) {
            return VBC_STOP_RELOAD_REQUIRED;
        }
    }
    saved_screen = 0;
    saved_locale = nullptr;
    mutated      = false;
    return VBC_STOP_RESTORED;
}

} // namespace
extern "C" const VbcLocaleViewSelectorV1 *vbc_locale_view_selector_v1() {
    static const VbcLocaleViewSelectorV1 api = {1,      sizeof(api), initialize, begin,
                                                select, stop,        detach};
    return &api;
}
