/* Optional A11 existing-slot prototype. Build separately with the matched QNX
 * GNU C++ toolchain; never compile the by-value string call as a char* ABI. */
#include "locale_bridge.h"
#include <cstring>
#include <string>
#if defined(__QNXNTO__)
#if !defined(_GLIBCXX_USE_CXX11_ABI) || _GLIBCXX_USE_CXX11_ABI != 1
#error QNX GNU C++11 string ABI is required
#endif
#if !defined(__aarch64__) || __GNUC__ != 5 || __GNUC_MINOR__ != 4
#error The retained target requires the QNX GCC 5.4 AArch64 profile
#endif
static_assert(sizeof(std::string) == 32, "Retained GNU string ABI differs");
#endif
namespace {
using SetScreenLocale = void (*)(std::string);
static const VbcLocaleHostV1 *locale_host;
static SetScreenLocale        set_locale;
static uint64_t               saved_screen;
static char                   saved_locale[VBC_LOCALE_NAME_BYTES];
static char                   pending_locale[VBC_LOCALE_NAME_BYTES];
static bool                   restoring;
static bool                   stale;
static bool                   mutated;
static void                   reset_session() {
    saved_screen      = 0;
    saved_locale[0]   = 0;
    pending_locale[0] = 0;
    restoring         = false;
}
static int initialize(const VbcHostV2 *host) {
    // Only a completed restoration or a new owner lifetime may discard state.
    if (saved_screen) {
        return 1;
    }
    locale_host = nullptr;
    set_locale  = nullptr;
    reset_session();
    if (!host || host->abi != VBC_HOST_ABI_V2 || host->size < sizeof(*host) || !host->resolve) {
        return 1;
    }
    auto entry =
            reinterpret_cast<VbcLocaleHostEntryV1>(host->resolve(nullptr, "vbc_locale_host_v1"));
    const VbcLocaleHostV1 *api = entry ? entry() : nullptr;
    if (!api || api->abi != 1 || api->size < sizeof(*api) || !api->observe || !api->prepare) {
        return 1;
    }
    auto setter = reinterpret_cast<SetScreenLocale>(host->resolve(
            nullptr, "_Z15setScreenLocaleNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEE"));
    if (!setter) {
        return 1;
    }
    VbcLocaleResultV1 prepared = api->prepare(VBC_LOCALE_GAUGE);
    if (prepared != VBC_LOCALE_OK && prepared != VBC_LOCALE_WAITING_IDENTITY) {
        return 1;
    }
    locale_host = api;
    set_locale  = setter;
    return 0;
}
static VbcCppLocaleResultV1 read(VbcLocaleObservationV1 &observed) {
    if (!locale_host || !set_locale) {
        return VBC_CPP_LOCALE_UNSUPPORTED;
    }
    if (stale) {
        return VBC_CPP_LOCALE_STALE_SCREEN;
    }
    observed                 = {};
    observed.size            = sizeof(observed);
    VbcLocaleResultV1 result = locale_host->observe(VBC_LOCALE_GAUGE, &observed);
    if (result == VBC_LOCALE_WAITING_IDENTITY) {
        return VBC_CPP_LOCALE_WAITING_IDENTITY;
    }
    if (result == VBC_LOCALE_WAITING_UI) {
        return VBC_CPP_LOCALE_WAITING_UI;
    }
    if (result != VBC_LOCALE_OK || !(observed.capabilities & VBC_LOCALE_CAN_OBSERVE) ||
        !observed.screen_identity) {
        return VBC_CPP_LOCALE_UNSUPPORTED;
    }
    if (!std::memchr(observed.locale, 0, sizeof(observed.locale)) || !observed.locale[0]) {
        return VBC_CPP_LOCALE_FAILED;
    }
    if (saved_screen && saved_screen != observed.screen_identity) {
        stale = true;
        return VBC_CPP_LOCALE_STALE_SCREEN;
    }
    return VBC_CPP_LOCALE_OBSERVED;
}
static VbcCppLocaleResultV1 begin() {
    VbcLocaleObservationV1 observed;
    VbcCppLocaleResultV1   result = read(observed);
    if (result != VBC_CPP_LOCALE_OBSERVED) {
        return result;
    }
    if (!saved_screen) {
        // Unknown OEM names follow the English fallback policy. Stock ZH/EN/RU
        // remain byte-for-byte intact; enabling never selects Russian itself.
        const char *name = std::strcmp(observed.locale, "chinese") == 0   ? "chinese"
                           : std::strcmp(observed.locale, "russian") == 0 ? "russian"
                                                                          : "english";
        std::strcpy(saved_locale, name);
        saved_screen = observed.screen_identity;
    }
    return VBC_CPP_LOCALE_OBSERVED;
}
static VbcCppLocaleResultV1 submit(const char *name, bool restore) {
    try {
        mutated = true;
        set_locale(std::string(name));
        std::strcpy(pending_locale, name);
        restoring = restore;
        return VBC_CPP_LOCALE_QUEUED;
    } catch (...) {
        return VBC_CPP_LOCALE_FAILED;
    }
}
static VbcCppLocaleResultV1 poll();
static VbcCppLocaleResultV1 select_existing(VbcCppLocaleV1 locale) {
    const char *name = locale == VBC_CPP_LOCALE_EN   ? "english"
                       : locale == VBC_CPP_LOCALE_ZH ? "chinese"
                       : locale == VBC_CPP_LOCALE_RU ? "russian"
                                                     : nullptr;
    if (!name) {
        return VBC_CPP_LOCALE_UNSUPPORTED;
    }
    // Only explicit poll/restore may consume a restoration acknowledgement.
    // Otherwise poll could clear the baseline and this select would mutate a
    // locale without preserving any state for the next disable.
    VbcCppLocaleResultV1 result = begin();
    if (result != VBC_CPP_LOCALE_OBSERVED) {
        return result;
    }
    if (restoring) {
        return VBC_CPP_LOCALE_WAITING_READBACK;
    }
    if (pending_locale[0]) {
        result = poll();
        if (result != VBC_CPP_LOCALE_OBSERVED) {
            return result;
        }
    }
    return submit(name, false);
}
static VbcCppLocaleResultV1 poll() {
    VbcLocaleObservationV1 observed;
    VbcCppLocaleResultV1   result = read(observed);
    if (result != VBC_CPP_LOCALE_OBSERVED) {
        return result;
    }
    if (!pending_locale[0]) {
        return VBC_CPP_LOCALE_OBSERVED;
    }
    if (std::strcmp(observed.locale, pending_locale) != 0) {
        return VBC_CPP_LOCALE_WAITING_READBACK;
    }
    pending_locale[0] = 0;
    if (restoring) {
        reset_session();
    }
    return VBC_CPP_LOCALE_OBSERVED;
}
static VbcCppLocaleResultV1 restore() {
    VbcLocaleObservationV1 observed;
    VbcCppLocaleResultV1   result = read(observed);
    if (result != VBC_CPP_LOCALE_OBSERVED) {
        return result;
    }
    if (!saved_screen) {
        return VBC_CPP_LOCALE_OBSERVED;
    }
    if (pending_locale[0]) {
        result = poll();
        if (result != VBC_CPP_LOCALE_OBSERVED || !saved_screen) {
            return result;
        }
    }
    // Queue even when readback already equals the baseline: an earlier queued
    // locale change may still be waiting in the OEM dispatcher ahead of us.
    return submit(saved_locale, true);
}
static VbcStopOutcomeV2 stop() {
    // Readback cannot certify that earlier OEM dispatcher work has drained.
    if (mutated || stale) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    reset_session();
    return VBC_STOP_RESTORED;
}

} // namespace
extern "C" const VbcLocaleCppBridgeV1 *vbc_locale_cpp_bridge_v1() {
    static const VbcLocaleCppBridgeV1 api = {
            1,   sizeof(VbcLocaleCppBridgeV1), initialize, select_existing, begin, poll, restore,
            stop};
    return &api;
}
