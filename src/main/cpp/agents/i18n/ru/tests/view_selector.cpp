#include "view_selector.h"
#include "voboost_locale_object_host_v1.h"
#include <cassert>
#include <cstring>
#include <stdexcept>
#include <string>
extern "C" const VbcLocaleViewSelectorV1 *vbc_locale_view_selector_v1();
namespace {
struct View {
    const char *data;
    size_t      size;
};
struct ScreenReference {
    void *object, *owner;
    ~ScreenReference() {}
};
static unsigned char first[80], second[80];
static void         *current = first, *owner = first;
static void         *descriptor = second;
static std::string   locale     = "chinese";
static unsigned      setters, releases, prepares;
static uint32_t      current_role = 1;
static int           prepare_current() {
    ++prepares;
    return 1;
}
static uint32_t current_owner() {
    return current_role;
}
static bool              ready = true, missing, apply = true, switched, malformed, throwing;
static VbcLocaleResultV1 status = VBC_LOCALE_OK;
static ScreenReference   screen() {
    return {switched ? second : current, owner};
}
static void release(void *value) {
    assert(value == owner);
    ++releases;
}
static int ui_ready() {
    return ready;
}
static VbcLocaleResultV1 prepare(VbcLocaleOwnerV1 value) {
    assert(value == current_role);
    ++prepares;
    return status;
}
static VbcLocaleResultV1 observe(VbcLocaleOwnerV1 value, VbcLocaleObservationV1 *out) {
    assert(value == current_role && out->size == sizeof(*out));
    out->screen_identity = reinterpret_cast<uintptr_t>(current);
    out->capabilities    = VBC_LOCALE_CAN_OBSERVE;
    if (malformed)
        std::memset(out->locale, 'x', sizeof(out->locale));
    else
        std::strcpy(out->locale, locale.c_str());
    return status;
}
static const VbcLocaleHostV1 *entry() {
    static VbcLocaleHostV1 api = {1, sizeof(api), observe, prepare};
    return &api;
}
static void setter(void *object, const void *property, View value) {
    assert(object == static_cast<unsigned char *>(current) + 32);
    assert(property == &descriptor && value.size < 16 && value.data[value.size] == 0);
    ++setters;
    if (throwing)
        throw std::runtime_error("OEM allocation failed");
    if (apply)
        locale.assign(value.data, value.size);
}
static void *property_object(VbcLocaleObjectKindV1 kind, void *p) {
    assert(kind == VBC_LOCALE_SCREEN_OBJECT && p == current);
    return static_cast<unsigned char *>(p) + 32;
}
static const void *property_descriptor(VbcLocaleObjectKindV1) {
    return &descriptor;
}
static const VbcLocaleObjectHostV1 *object_entry() {
    static const VbcLocaleObjectHostV1 a = {1,
                                            sizeof(a),
                                            property_object,
                                            property_descriptor,
                                            prepare_current,
                                            current_owner,
                                            ui_ready};
    return &a;
}
static void *resolve(const char *, const char *name) {
    if (missing)
        return nullptr;
    if (!std::strcmp(name, "vbc_locale_object_host_v1"))
        return (void *)object_entry;
    if (std::strcmp(name, "vbc_locale_host_v1") == 0)
        return (void *)entry;
    if (std::strcmp(name, "_Z20getApplicationScreenv") == 0)
        return (void *)screen;
    if (std::strcmp(name, "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv") ==
        0)
        return (void *)release;
    if (std::strcmp(name, "_ZN5kanzi4Node14LocalePropertyB5cxx11E") == 0)
        return &descriptor;
    assert(std::strcmp(name,
                       "_ZN5kanzi14PropertyObject11setPropertyINSt7__cxx1112basic_stringIcSt11char_"
                       "traitsIcESaIcEEEEEvRKNS_12PropertyTypeIT_vEENSA_6Traits13ParameterTypeE") ==
           0);
    return (void *)setter;
}
} // namespace
int main(int argc, char **argv) {
    assert(argc == 2);
    const auto *api  = vbc_locale_view_selector_v1();
    VbcHostV2   host = {};
    host.abi         = VBC_HOST_ABI_V2;
    host.size        = sizeof(host);
    host.resolve     = resolve;
    host.ui_ready    = ui_ready;
    assert(api->initialize(nullptr));
    assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_UNSUPPORTED);
    missing = true;
    assert(api->initialize(&host));
    missing = false;
    if (!std::strcmp(argv[1], "point"))
        current_role = 2;
    if (!std::strcmp(argv[1], "light"))
        current_role = 3;
    assert(!api->initialize(&host) && prepares == 1);
    ready = false;
    assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_WAITING_UI && setters == 0);
    ready  = true;
    status = VBC_LOCALE_WAITING_IDENTITY;
    assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_WAITING_IDENTITY && setters == 0);
    status    = VBC_LOCALE_OK;
    malformed = true;
    assert(api->begin() == VBC_LOCALE_READBACK_FAILED);
    malformed = false;
    std::string scenario(argv[1]);
    if (scenario == "unknown")
        locale = "unknown";
    assert(api->begin() == VBC_LOCALE_OK && setters == 0);
    assert(api->initialize(&host));
    if (scenario == "stale") {
        current = second;
        assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_UNSUPPORTED);
        current = first;
        assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_UNSUPPORTED);
        assert(api->stop() == VBC_STOP_RELOAD_REQUIRED && setters == 0);
        return 0;
    }
    if (scenario == "switch-during-acquire") {
        switched = true;
        assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_UNSUPPORTED);
        assert(setters == 0 && releases == 1 && api->stop() == VBC_STOP_RELOAD_REQUIRED);
        return 0;
    }
    if (scenario == "detach") {
        assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_OK);
        assert(api->detach() == VBC_STOP_RELOAD_REQUIRED);
        assert(api->select(VBC_VIEW_LOCALE_EN) == VBC_LOCALE_OK);
        assert(api->detach() == VBC_STOP_RESTORED && locale == "english");
        assert(!api->initialize(&host));
        return 0;
    }
    if (scenario == "throw") {
        throwing = true;
        try {
            assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_READBACK_FAILED);
            assert(setters == 1 && releases == 1);
            assert(api->stop() == VBC_STOP_RELOAD_REQUIRED && releases == 2);
        } catch (...) {
            return 42;
        }
        return 0;
    }
    if (scenario == "readback") {
        apply = false;
        assert(api->select(VBC_VIEW_LOCALE_RU) == VBC_LOCALE_READBACK_FAILED);
        assert(setters == 1 && releases == 1);
        ready = false;
        assert(api->stop() == VBC_STOP_RELOAD_REQUIRED && setters == 1);
        return 0;
    }
    for (auto value : {VBC_VIEW_LOCALE_EN, VBC_VIEW_LOCALE_ZH, VBC_VIEW_LOCALE_RU})
        assert(api->select(value) == VBC_LOCALE_OK);
    assert(locale == "russian" && setters == 3 && releases == 3 && prepares == 1);
    assert(api->select((VbcViewLocaleV1)0) == VBC_LOCALE_UNSUPPORTED && setters == 3);
    assert(api->stop() == VBC_STOP_RESTORED && releases == 4);
    assert(locale == (scenario == "unknown" ? "english" : "chinese"));
    assert(api->stop() == VBC_STOP_RESTORED && setters == 4);
    assert(!api->initialize(&host));
}
