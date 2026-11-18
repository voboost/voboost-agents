#include "loader_bridge.h"
#if defined(VOBOOST_LOCALE_SCALAR_ONLY)
// Only the exact OEM callback pointer type is declared. No string object is
// constructed, inspected, destroyed or called across this adapter boundary.
namespace std {
template <class> struct char_traits;
template <class> class allocator;
inline namespace __cxx11 {
template <class, class, class> class basic_string;
}
} // namespace std
using OemLocaleString =
        std::__cxx11::basic_string<char, std::char_traits<char>, std::allocator<char>>;
#else
#include <string>
using OemLocaleString = std::string;
#endif
#if defined(__QNXNTO__) && !defined(VOBOOST_LOCALE_SCALAR_ONLY)
#if !defined(_GLIBCXX_USE_CXX11_ABI) || _GLIBCXX_USE_CXX11_ABI != 1
#error QNX GNU C++11 string ABI is required
#endif
static_assert(sizeof(std::string) == 32, "Retained GNU string ABI differs");
#endif
namespace {
using Callback      = void (*)(OemLocaleString);
using InitializeMap = void (*)(const char *);
using LoadPackage   = void (*)(char *, Callback);
using LoadBuiltin   = void (*)(char *, const char *, Callback);
static const VbcHostV2               *host;
static const VbcLocaleResourceHostV1 *resources;
static uint64_t                       operation, screen;
static bool                           attempted, stale;
static char                           application_name[16];
static VbcLocaleLoaderResultV1        last_result = VBC_LOADER_ATTEMPTED;
static int                            initialize(const VbcHostV2 *candidate) {
    if (attempted || stale) {
        return 1;
    }
    host      = nullptr;
    resources = nullptr;
    if (!candidate || candidate->abi != VBC_HOST_ABI_V2 || candidate->size < sizeof(*candidate) ||
        !candidate->resolve) {
        return 1;
    }
    auto entry = reinterpret_cast<VbcLocaleResourceHostEntryV1>(
            candidate->resolve(nullptr, "vbc_locale_resource_host_v1"));
    auto api = entry ? entry() : nullptr;
    if (!api || api->abi != 1 || api->size < sizeof(*api) || !api->admit || !api->current) {
        return 1;
    }
    host      = candidate;
    resources = api;
    return 0;
}
static bool same(const char *a, const char *b) {
    while (*a && *a == *b) {
        ++a;
        ++b;
    }
    return *a == *b;
}
static bool application(const char *name) {
    unsigned n = 0;
    while (n < 16 && name[n]) {
        ++n;
    }
    return n < 16 && (same(name, "gauge") || same(name, "point") || same(name, "light"));
}
static VbcLocaleLoaderResultV1 load_on_ui_frame() {
    if (stale) {
        return VBC_LOADER_STALE;
    }
    if (!host || !resources) {
        return VBC_LOADER_UNSUPPORTED;
    }
    if (attempted) {
        if (!resources->current(operation, screen)) {
            stale = true;
            return VBC_LOADER_STALE;
        }
        return last_result;
    }
    VbcLocaleResourceAdmissionV1 admission = {};
    admission.size                         = sizeof(admission);
    auto result                            = resources->admit(&admission);
    if (result != VBC_LOADER_ATTEMPTED) {
        return result;
    }
    if (admission.size != sizeof(admission) || !admission.operation || !admission.screen ||
        admission.identity_verified != 1 || admission.resource_inputs_verified != 1 ||
        admission.on_ui_frame != 1 || !application(admission.application) ||
        (admission.profile != VBC_LOCALE_PROFILE_A9 &&
         admission.profile != VBC_LOCALE_PROFILE_A11)) {
        return VBC_LOADER_UNSUPPORTED;
    }
    auto map = reinterpret_cast<InitializeMap>(
            host->resolve("/lib64/liblanguagepkg.so.0.1", "_Z15initlanguagemapPKc"));
    auto        package  = reinterpret_cast<LoadPackage>(host->resolve(
            "/lib64/liblanguagepkg.so.0.1",
            "_Z15loadlanguagepkgPcPFvNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEEE"));
    auto        callback = reinterpret_cast<Callback>(host->resolve(
            nullptr,
            "_Z21loadlocalizationKzbCbNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEE"));
    LoadBuiltin builtin  = nullptr;
    if (admission.profile == VBC_LOCALE_PROFILE_A11) {
        builtin = reinterpret_cast<LoadBuiltin>(host->resolve(
                "/lib64/liblanguagepkg.so.0.1", "_Z23loadlanguagepkg_builtinPcPKcPFvNSt7__"
                                                "cxx1112basic_stringIcSt11char_traitsIcESaIcEEEE"));
    }
    // Resolve the complete profile before the first mutation. A9 has no builtin.
    if (!map || !package || !callback ||
        (admission.profile == VBC_LOCALE_PROFILE_A11 && !builtin)) {
        return VBC_LOADER_UNSUPPORTED;
    }
    if (!resources->current(admission.operation, admission.screen)) {
        return VBC_LOADER_STALE;
    }
    operation = admission.operation;
    screen    = admission.screen;
    attempted = true;
    for (unsigned i = 0; i < sizeof(application_name); ++i) {
        application_name[i] = admission.application[i];
    }
    try {
        map("/usr/share/theme/common/languageconf");
        if (builtin) {
            builtin(application_name, "/usr/share/theme/common/", callback);
        }
        package(application_name, callback);
    } catch (...) {
        last_result = VBC_LOADER_FAILED;
        return last_result;
    }
    return VBC_LOADER_ATTEMPTED;
}
static VbcStopOutcomeV2 stop() {
    // No supported ResourceManager unload or global map teardown is proven.
    return attempted || stale ? VBC_STOP_RELOAD_REQUIRED : VBC_STOP_RESTORED;
}
} // namespace
extern "C" const VbcLocaleLoaderBridgeV1 *vbc_locale_cpp_loader_v1() {
    static const VbcLocaleLoaderBridgeV1 api = {1, sizeof(api), initialize, load_on_ui_frame, stop};
    return &api;
}
