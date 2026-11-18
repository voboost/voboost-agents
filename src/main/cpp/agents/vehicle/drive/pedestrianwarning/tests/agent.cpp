// Exercise the production entry point without a CAN or live-lease host service.
#include "../src/agent.cpp"
#include <cassert>
#include <cstring>
#include <initializer_list>
namespace {
uint64_t test_now = 1000, last_epoch;
int test_pid = 123, prepare_result;
bool ui_ready = true, stop_failure, hide_indicator = true;
unsigned prepares, ticks, stops, forbidden_resolves;
VbcModuleStateV2 state;
const char *reason;
int ui() {
    return ui_ready ? 1 : 0;
}
int pid() {
    return test_pid;
}
int read_hide_indicator() {
    return hide_indicator ? 1 : 0;
}
void *resolve(const char *path, const char *symbol) {
    if (!path && !strcmp(symbol, "vbc_host_ui_frame")) {
        return (void *)ui;
    }
    if (!path && !strcmp(symbol, "vehicleDrivePedestrianWarningHideIcon")) {
        return (void *)read_hide_indicator;
    }
    if (path && !strcmp(path, "/lib64/libc.so.4") && !strcmp(symbol, "getpid")) {
        return (void *)pid;
    }
    ++forbidden_resolves;
    return nullptr;
}
uint64_t clock_ms() {
    return test_now;
}
void reported_state(void *, VbcModuleStateV2 value, const char *text) {
    state = value;
    reason = text;
}
}
extern "C" const char *vbc_pw_backend_reason(void) {
    return "PW visual node/type capability unavailable";
}
extern "C" int vbc_pw_backend_prepare(VbcPwResolve r, int (*on_ui)()) {
    assert(r == resolve && on_ui() == 1);
    ++prepares;
    return prepare_result;
}
extern "C" int vbc_pw_backend_owner_tick(const VbcPwMaskFrame *f) {
    ++ticks;
    assert(f && f->process_identity == 123 && f->ui_epoch && f->enabled == 1);
    last_epoch = f->ui_epoch;
    return 1;
}
extern "C" int vbc_pw_backend_stop() {
    ++stops;
    return stop_failure ? -2 : 0;
}
int main(int argc, char **argv) {
    const auto *api = vbc_native_agent_v3();
    VbcHostV2 host = {};
    host.resolve = resolve;
    host.monotonic_ms = clock_ms;
    VbcNativeAgentContextV3 c = {};
    c.abi = VBC_AGENT_ABI_V3;
    c.size = sizeof(c);
    c.host = &host;
    c.report = reported_state;
    assert(api->start(&c) == 0);
    assert(!forbidden_resolves);
    ui_ready = false;
    api->frame();
    assert(!prepares && !ticks);
    ui_ready = true;
    test_pid = 0;
    api->frame();
    assert(!prepares);
    test_pid = -1;
    api->frame();
    assert(!prepares);
    test_pid = 123;
    api->frame();
    assert(prepares == 1 && ticks == 1 && last_epoch == 1 && state == VBC_MODULE_APPLIED);
    assert(!forbidden_resolves);
    test_now += 600000;
    api->frame();
    assert(prepares == 1 && ticks == 2 && !stops && state == VBC_MODULE_APPLIED);
    ui_ready = false;
    api->frame();
    assert(ticks == 2 && !stops);
    ui_ready = true;
    if (argc > 1 && !strcmp(argv[1], "stop-failure")) {
        stop_failure = true;
        assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
        assert(state == VBC_MODULE_RELOAD_REQUIRED);
        return 0;
    }
    assert(api->stop() == VBC_STOP_RESTORED);
    unsigned before = ticks;
    api->frame();
    assert(ticks == before && stops == 1);
    hide_indicator = false;
    assert(api->start(&c) == 0);
    api->frame();
    assert(state == VBC_MODULE_APPLIED && !strcmp(reason, "Pedestrian warning uses the original indicator"));
    assert(prepares == 1 && ticks == before && stops == 1);
    hide_indicator = true;
    api->frame();
    assert(prepares == 2 && last_epoch == 2 && state == VBC_MODULE_APPLIED);
    hide_indicator = false;
    api->frame();
    assert(stops == 2 && !strcmp(reason, "Pedestrian warning uses the original indicator"));
    assert(api->stop() == VBC_STOP_RESTORED);
    hide_indicator = true;
    prepare_generation = UINT64_MAX;
    before = prepares;
    assert(api->start(&c) == 0);
    api->frame();
    assert(prepares == before && state == VBC_MODULE_FAILED);
    assert(api->stop() == VBC_STOP_RELOAD_REQUIRED);
}
