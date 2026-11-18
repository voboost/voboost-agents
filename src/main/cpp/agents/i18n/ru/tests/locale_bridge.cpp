#include "locale_bridge.h"
#include <cassert>
#include <cstring>
#include <stdexcept>
#include <string>
#include <vector>
extern "C" const VbcLocaleCppBridgeV1 *vbc_locale_cpp_bridge_v1();
static VbcLocaleResultV1               observed_result = VBC_LOCALE_OK;
static bool                            missing, fail, malformed, missing_prepare, short_capability;
static unsigned                        preparations;
static std::string                     current_locale  = "chinese";
static uint64_t                        current_screen  = 71;
static VbcLocaleResultV1               prepared_result = VBC_LOCALE_WAITING_IDENTITY;
static VbcLocaleResultV1               prepare(VbcLocaleOwnerV1 owner) {
    assert(owner == VBC_LOCALE_GAUGE);
    ++preparations;
    return prepared_result;
}
static std::vector<std::string> queue;
static VbcLocaleResultV1        observe(VbcLocaleOwnerV1 owner, VbcLocaleObservationV1 *out) {
    assert(owner == VBC_LOCALE_GAUGE);
    out->capabilities    = malformed ? 0 : VBC_LOCALE_CAN_OBSERVE;
    out->screen_identity = current_screen;
    std::strcpy(out->locale, current_locale.c_str());
    return observed_result;
}
static void set_locale(std::string value) {
    if (fail)
        throw std::runtime_error("OEM queue failed");
    queue.push_back(value);
    value.assign("original parameter owns its own object");
}
static const VbcLocaleHostV1 *entry() {
    static VbcLocaleHostV1 api = {1, sizeof(api), observe, prepare};
    api.size    = short_capability ? offsetof(VbcLocaleHostV1, prepare) : sizeof(api);
    api.prepare = missing_prepare ? nullptr : prepare;
    return &api;
}
static void *resolve(const char *, const char *name) {
    if (missing)
        return nullptr;
    if (std::strcmp(name, "vbc_locale_host_v1") == 0)
        return (void *)entry;
    if (std::strcmp(name,
                    "_Z15setScreenLocaleNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEEE") == 0)
        return (void *)set_locale;
    assert(false);
    return nullptr;
}
int main() {
    const auto *api  = vbc_locale_cpp_bridge_v1();
    VbcHostV2   host = {};
    host.abi         = 2;
    host.size        = sizeof(host);
    host.resolve     = resolve;
    assert(api->abi == 1 && api->size == sizeof(*api));
    assert(api->initialize(nullptr));
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_UNSUPPORTED);
    host.size = 1;
    assert(api->initialize(&host));
    host.size = sizeof(host);
    missing   = true;
    assert(api->initialize(&host));
    missing          = false;
    short_capability = true;
    assert(api->initialize(&host));
    short_capability = false;
    missing_prepare  = true;
    assert(api->initialize(&host));
    missing_prepare = false;
    assert(preparations == 0 && queue.empty());
    prepared_result = VBC_LOCALE_UNSUPPORTED;
    assert(api->initialize(&host));
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_UNSUPPORTED && queue.empty());
    prepared_result = VBC_LOCALE_WAITING_IDENTITY;
    assert(!api->initialize(&host));
    assert(preparations == 2 && queue.empty());
    observed_result = VBC_LOCALE_WAITING_IDENTITY;
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_WAITING_IDENTITY &&
           queue.empty());
    assert(preparations == 2); // Selection never starts another identity worker.
    observed_result = VBC_LOCALE_WAITING_UI;
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_WAITING_UI && queue.empty());
    observed_result = VBC_LOCALE_OK;
    malformed       = true;
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_UNSUPPORTED && queue.empty());
    malformed = false;
    assert(api->select_existing((VbcCppLocaleV1)0) == VBC_CPP_LOCALE_UNSUPPORTED && queue.empty());
    assert(api->begin() == VBC_CPP_LOCALE_OBSERVED && queue.empty());
    assert(api->stop() == VBC_STOP_RESTORED && queue.empty());
    assert(api->begin() == VBC_CPP_LOCALE_OBSERVED);
    for (auto value : {VBC_CPP_LOCALE_EN, VBC_CPP_LOCALE_ZH, VBC_CPP_LOCALE_RU}) {
        assert(api->select_existing(value) == VBC_CPP_LOCALE_QUEUED);
        assert(api->poll() == VBC_CPP_LOCALE_WAITING_READBACK);
        current_locale = queue.back();
        assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    }
    assert((queue == std::vector<std::string>{"english", "chinese", "russian"}));
    // Queue data remains owned after all temporary by-value strings are gone.
    fail = true;
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_FAILED);
    assert(queue.size() == 3);
    fail = false;
    assert(api->restore() == VBC_CPP_LOCALE_QUEUED && queue.back() == "chinese");
    assert(api->restore() == VBC_CPP_LOCALE_WAITING_READBACK && queue.size() == 4);
    current_locale = "chinese";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    assert(api->restore() == VBC_CPP_LOCALE_OBSERVED && queue.size() == 4);
    // Disable cannot acknowledge the old baseline while RU is still queued.
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_QUEUED);
    assert(api->restore() == VBC_CPP_LOCALE_WAITING_READBACK && queue.size() == 5);
    current_locale = "russian";
    assert(api->restore() == VBC_CPP_LOCALE_QUEUED && queue.back() == "chinese");
    current_locale = "chinese";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    // A selection cannot consume the completion of an in-flight restore.
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_QUEUED);
    current_locale = "russian";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    assert(api->restore() == VBC_CPP_LOCALE_QUEUED);
    current_locale             = "chinese";
    const auto restoring_count = queue.size();
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_WAITING_READBACK);
    assert(queue.size() == restoring_count);
    assert(api->restore() == VBC_CPP_LOCALE_OBSERVED);
    // Completion observed by an explicit poll also permits a fresh safe session.
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_QUEUED);
    current_locale = "russian";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    assert(api->restore() == VBC_CPP_LOCALE_QUEUED && queue.back() == "chinese");
    current_locale = "chinese";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    // A new Screen after completed restoration admits its own baseline.
    current_screen = 72;
    current_locale = "unknown";
    assert(api->begin() == VBC_CPP_LOCALE_OBSERVED);
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_QUEUED);
    current_locale = "russian";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    assert(api->restore() == VBC_CPP_LOCALE_QUEUED && queue.back() == "english");
    current_locale = "english";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    // No resource-file API exists in this bridge; unsupported input never queues.
    const auto count = queue.size();
    assert(api->select_existing((VbcCppLocaleV1)0) == VBC_CPP_LOCALE_UNSUPPORTED);
    assert(queue.size() == count);
    // begin is idempotent and never replaces the original baseline.
    current_locale = "english";
    assert(api->begin() == VBC_CPP_LOCALE_OBSERVED);
    current_locale = "russian";
    assert(api->begin() == VBC_CPP_LOCALE_OBSERVED);
    fail = true;
    assert(api->select_existing(VBC_CPP_LOCALE_ZH) == VBC_CPP_LOCALE_FAILED);
    fail = false;
    assert(api->restore() == VBC_CPP_LOCALE_QUEUED && queue.back() == "english");
    current_locale = "english";
    assert(api->poll() == VBC_CPP_LOCALE_OBSERVED);
    assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
    // Stale Screen is terminal for this owner lifetime. Initialization must not
    // silently discard a baseline or queued work to escape the fence.
    assert(api->begin() == VBC_CPP_LOCALE_OBSERVED);
    current_screen         = 73;
    const auto stale_count = queue.size();
    assert(api->restore() == VBC_CPP_LOCALE_STALE_SCREEN);
    assert(api->begin() == VBC_CPP_LOCALE_STALE_SCREEN);
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_STALE_SCREEN);
    assert(api->initialize(&host));
    assert(api->poll() == VBC_CPP_LOCALE_STALE_SCREEN && queue.size() == stale_count);
    current_screen = 72;
    assert(api->begin() == VBC_CPP_LOCALE_STALE_SCREEN);
    assert(api->restore() == VBC_CPP_LOCALE_STALE_SCREEN);
    assert(api->select_existing(VBC_CPP_LOCALE_RU) == VBC_CPP_LOCALE_STALE_SCREEN);
    assert(api->poll() == VBC_CPP_LOCALE_STALE_SCREEN && queue.size() == stale_count);
}
