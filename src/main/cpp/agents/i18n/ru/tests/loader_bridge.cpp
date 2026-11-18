#include "loader_bridge.h"
#include <cassert>
#include <cstring>
#include <stdexcept>
#include <string>
#include <vector>
extern "C" const VbcLocaleLoaderBridgeV1 *vbc_locale_cpp_loader_v1();
static unsigned                           profile = VBC_LOCALE_PROFILE_A9;
static bool                     missing, expired, throwing, resources_verified = true, on_ui = true;
static VbcLocaleLoaderResultV1  admission_result = VBC_LOADER_ATTEMPTED;
static std::vector<std::string> calls;
static void                     callback(std::string) {
    assert(false);
}
static void map(const char *path) {
    assert(std::strcmp(path, "/usr/share/theme/common/languageconf") == 0);
    calls.push_back("map");
    if (throwing)
        throw std::runtime_error("loader failed");
}
static void package(char *name, void (*cb)(std::string)) {
    assert(std::strcmp(name, "gauge") == 0 && cb == callback);
    calls.push_back("package");
}
static void builtin(char *name, const char *path, void (*cb)(std::string)) {
    assert(std::strcmp(name, "gauge") == 0 && cb == callback);
    assert(std::strcmp(path, "/usr/share/theme/common/") == 0);
    calls.push_back("builtin");
}
static VbcLocaleLoaderResultV1 admit(VbcLocaleResourceAdmissionV1 *out) {
    assert(out->size == sizeof(*out));
    out->profile                  = profile;
    out->operation                = 21;
    out->screen                   = 81;
    out->identity_verified        = 1;
    out->resource_inputs_verified = resources_verified;
    out->on_ui_frame              = on_ui;
    std::strcpy(out->application, "gauge");
    return admission_result;
}
static int current(uint64_t operation, uint64_t screen) {
    assert(operation == 21 && screen == 81);
    return !expired;
}
static const VbcLocaleResourceHostV1 *entry() {
    static VbcLocaleResourceHostV1 api = {1, sizeof(api), admit, current};
    return &api;
}
static void *resolve(const char *path, const char *name) {
    if (std::strcmp(name, "vbc_locale_resource_host_v1") == 0)
        return (void *)entry;
    if (std::strcmp(name, "_Z15initlanguagemapPKc") == 0)
        return (void *)map;
    if (std::strcmp(
                name,
                "_Z15loadlanguagepkgPcPFvNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEEE") ==
        0)
        return (void *)package;
    if (std::strcmp(
                name,
                "_Z21loadlocalizationKzbCbNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEE") ==
        0) {
        assert(!path);
        return (void *)callback;
    }
    assert(std::strcmp(name, "_Z23loadlanguagepkg_builtinPcPKcPFvNSt7__cxx1112basic_"
                             "stringIcSt11char_traitsIcESaIcEEEE") == 0);
    assert(profile == VBC_LOCALE_PROFILE_A11);
    return missing ? nullptr : (void *)builtin;
}
int main(int argc, char **argv) {
    assert(argc == 2);
    const auto *api  = vbc_locale_cpp_loader_v1();
    VbcHostV2   host = {};
    host.abi         = VBC_HOST_ABI_V2;
    host.size        = sizeof(host);
    host.resolve     = resolve;
    assert(api->initialize(nullptr));
    assert(api->load_on_ui_frame() == VBC_LOADER_UNSUPPORTED);
    host.size = 1;
    assert(api->initialize(&host));
    host.size = sizeof(host);
    assert(!api->initialize(&host));
    assert(api->stop() == VBC_STOP_RESTORED);
    admission_result = VBC_LOADER_WAITING_UI;
    assert(api->load_on_ui_frame() == VBC_LOADER_WAITING_UI && calls.empty());
    admission_result   = VBC_LOADER_ATTEMPTED;
    resources_verified = false;
    assert(api->load_on_ui_frame() == VBC_LOADER_UNSUPPORTED && calls.empty());
    resources_verified = true;
    on_ui              = false;
    assert(api->load_on_ui_frame() == VBC_LOADER_UNSUPPORTED && calls.empty());
    on_ui = true;
    std::string scenario(argv[1]);
    if (scenario == "a11" || scenario == "missing")
        profile = VBC_LOCALE_PROFILE_A11;
    if (scenario == "missing") {
        missing = true;
        assert(api->load_on_ui_frame() == VBC_LOADER_UNSUPPORTED && calls.empty());
        assert(api->stop() == VBC_STOP_RESTORED);
        return 0;
    }
    if (scenario == "exception") {
        throwing = true;
        assert(api->load_on_ui_frame() == VBC_LOADER_FAILED);
        assert(calls == std::vector<std::string>{"map"});
        assert(api->load_on_ui_frame() == VBC_LOADER_FAILED);
        assert(calls.size() == 1);
        assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
        return 0;
    }
    assert(api->load_on_ui_frame() == VBC_LOADER_ATTEMPTED);
    assert(calls == (profile == VBC_LOCALE_PROFILE_A9
                             ? std::vector<std::string>{"map", "package"}
                             : std::vector<std::string>{"map", "builtin", "package"}));
    const auto count = calls.size();
    assert(api->load_on_ui_frame() == VBC_LOADER_ATTEMPTED);
    assert(calls.size() == count && api->stop() == VBC_STOP_RELOAD_REQUIRED);
    assert(api->initialize(&host));
    expired = true;
    assert(api->load_on_ui_frame() == VBC_LOADER_STALE);
    expired = false;
    assert(api->load_on_ui_frame() == VBC_LOADER_STALE && calls.size() == count);
}
