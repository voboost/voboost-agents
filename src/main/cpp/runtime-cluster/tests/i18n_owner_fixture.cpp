/* Host runtime-owner fixture for the i18n-ru module lifecycle: admission,
 * UI-gated readiness, private-stop reload semantics and module retention.
 * Runs the production runtime (src/main/cpp/runtime-cluster/src/product.cpp) against a
 * model host; the executable self-asserts (exit 0). Argument "retained"
 * exercises the owner-restart path where the module stays loaded. */
#include "voboost_cluster_agent_v3.h"
#include "voboost_cluster_v2.h"
#include "voboost_locale_object_host_v1.h"
#include <cstdio>
#include <cstdlib>
#include <cstring>

namespace {
struct Trace {
    int  starts, stops, frames, ready_calls, data_calls;
    int  module_state_failed, module_state_applied, module_state_waiting, module_state_reload;
    int  observed_wait_ui, observed_applied, observed_restoring, observed_disabled;
    int  observed_reload_required, observed_loaded, observed_failed;
    bool reload_owner_restart;
    bool ui_ready_value;
    int  last_owner;
};
static Trace trace;
#define CHECK(cond)                                                                                \
    do {                                                                                           \
        if (!(cond)) {                                                                             \
            std::fprintf(stderr, "FAIL %s\n", #cond);                                              \
            std::exit(1);                                                                          \
        }                                                                                          \
    } while (0)

/* The model i18n-ru agent whose stop can enact the private owner-restart rule. */
static const VbcNativeAgentContextV3 *live_context;
static void report_state(void *, VbcModuleStateV2 state, const char *reason) {
    switch (state) {
    case VBC_MODULE_WAITING_UI:
        trace.module_state_waiting++;
        break;
    case VBC_MODULE_APPLIED:
        trace.module_state_applied++;
        break;
    case VBC_MODULE_FAILED:
        trace.module_state_failed++;
        break;
    case VBC_MODULE_RELOAD_REQUIRED:
        trace.module_state_reload++;
        break;
    default:
        break;
    }
    (void)reason;
}
static int model_start(const VbcNativeAgentContextV3 *context) {
    if (!context)
        return -1;
    live_context = context;
    trace.starts++;
    report_state(context->report_user, VBC_MODULE_WAITING_UI, "model waiting for UI");
    context->report(context->report_user, VBC_MODULE_WAITING_UI, "model waiting for UI");
    return 0;
}
static void model_ready() {
    trace.ready_calls++;
    if (live_context) {
        report_state(live_context->report_user, VBC_MODULE_APPLIED, "model applied");
        live_context->report(live_context->report_user, VBC_MODULE_APPLIED, "model applied");
    }
}
static void model_frame() {
    trace.frames++;
}
static void model_data(const void *, uint32_t) {
    trace.data_calls++;
}
static VbcStopOutcomeV2 model_stop() {
    trace.stops++;
    return trace.reload_owner_restart ? VBC_STOP_RELOAD_REQUIRED : VBC_STOP_RESTORED;
}
static const VbcNativeAgentV3 model_agent = {
        VBC_AGENT_ABI_V3, sizeof(VbcNativeAgentV3),
        "i18n-ru",        "cluster",
        model_start,      model_ready,
        model_frame,      model_data,
        model_stop,
};
static const VbcNativeAgentV3 *model_entry() {
    return &model_agent;
}

/* The locale object host capability gating i18n-ru readiness. */
static uint32_t owner_current(void) {
    return trace.last_owner;
}
static int object_ui_ready(void) {
    return trace.ui_ready_value ? 1 : 0;
}
static int prepare_current(void) {
    return 0;
}
static void *property_object(VbcLocaleObjectKindV1, void *) {
    return nullptr;
}
static const void *property_descriptor(VbcLocaleObjectKindV1) {
    return nullptr;
}
static VbcLocaleObjectHostV1 object_host = {
        VBC_LOCALE_OBJECT_HOST_ABI_V1,
        sizeof(VbcLocaleObjectHostV1),
        &property_object,
        &property_descriptor,
        &prepare_current,
        &owner_current,
        &object_ui_ready,
};
static const VbcLocaleObjectHostV1 *object_entry() {
    return &object_host;
}

static void *resolve(const char *library, const char *symbol) {
    (void)library;
    if (std::strcmp(symbol, "vbc_native_agent_v3") == 0)
        return reinterpret_cast<void *>(&model_entry);
    if (std::strcmp(symbol, "vbc_locale_object_host_v1") == 0)
        return reinterpret_cast<void *>(&object_entry);
    return nullptr;
}
static uint64_t monotonic_ms() {
    return 0;
}
static void log_line(const char *) {}
static int  compatible(const char *, const char *) {
    return 1;
}
static void report_observation(void *, const VbcModuleObservationV2 *observation) {
    switch (observation->state) {
    case VBC_OBSERVED_WAITING_UI:
        trace.observed_wait_ui++;
        break;
    case VBC_OBSERVED_APPLIED:
        trace.observed_applied++;
        break;
    case VBC_OBSERVED_RESTORING:
        trace.observed_restoring++;
        break;
    case VBC_OBSERVED_DISABLED:
        trace.observed_disabled++;
        break;
    case VBC_OBSERVED_RELOAD_REQUIRED:
        trace.observed_reload_required++;
        break;
    case VBC_OBSERVED_LOADED:
        trace.observed_loaded++;
        break;
    case VBC_OBSERVED_FAILED:
        trace.observed_failed++;
        break;
    default:
        break;
    }
}
static VbcHostV2 host = {VBC_HOST_ABI_V2,  sizeof(VbcHostV2), &resolve,
                         &monotonic_ms,    &log_line,         &compatible,
                         &object_ui_ready, nullptr,           &report_observation};

static void engine_original_init(void *, void *, void *, void *) {}
static void engine_original_update(void) {}
static void data_original(void *, void *, uint32_t) {}

static VbcAuthorizedModuleV2 authorized = {
        sizeof(authorized),    "i18n-ru", "cluster", "/model/i18n-ru.so",
        "vbc_native_agent_v3", nullptr,   0};
static VbcRuntimeAuthorizationV2 authorization = {
        VBC_RUNTIME_ABI_V2,
        sizeof(authorization),
        "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff",
        "ffbbaa00112233445566778899aabbccddeeff00112233445566778899aabbcc",
        &authorized,
        1};
static VbcKeyValueV2      options[1]         = {{"owner", "launcher"}};
static VbcModuleDesiredV2 desired_modules[1] = {
        {sizeof(desired_modules[0]), "i18n-ru", 1, options, 1}};
static VbcRuntimeDesiredV2 desired = {
        VBC_RUNTIME_ABI_V2,
        sizeof(desired),
        "ffbbaa00112233445566778899aabbccddeeff00112233445566778899aabbcc",
        "99887766554433221100ffeeddccbbaa99887766554433221100ffeeddccbbaa",
        7,
        desired_modules,
        1};
} // namespace

extern "C" const VbcRuntimeV2 *vbc_runtime_v2(void);

int main(int argc, char **argv) {
    const bool          retained = argc > 1 && std::strcmp(argv[1], "retained") == 0;
    const VbcRuntimeV2 *runtime  = vbc_runtime_v2();
    CHECK(runtime && runtime->abi == VBC_RUNTIME_ABI_V2);

    trace.ui_ready_value = false;
    CHECK(runtime->initialize(&host, &authorization) == 0);
    CHECK(runtime->apply_desired(&desired) == 0);

    /* First cycle without UI readiness: module loaded, waiting, not applied. */
    runtime->engine_init(reinterpret_cast<void *>(&engine_original_init), nullptr, nullptr, nullptr,
                         nullptr);
    runtime->engine_update(reinterpret_cast<void *>(&engine_original_update));
    runtime->engine_update(reinterpret_cast<void *>(&engine_original_update));
    CHECK(trace.starts == 1);
    CHECK(trace.observed_loaded >= 1);
    CHECK(trace.observed_wait_ui >= 1);

    /* UI readiness admits the module to applied state. */
    trace.ui_ready_value = true;
    trace.last_owner     = 1;
    runtime->engine_update(reinterpret_cast<void *>(&engine_original_update));
    CHECK(trace.module_state_applied >= 1);

    /* Gauge data flows through the admitted module. */
    runtime->gauge_data(reinterpret_cast<void *>(&data_original), nullptr, nullptr, 0);
    runtime->engine_update(reinterpret_cast<void *>(&engine_original_update));
    CHECK(trace.frames >= 1);
    CHECK(trace.data_calls >= 1);

    trace.reload_owner_restart = retained;
    VbcStopOutcomeV2 outcome   = runtime->stop();
    CHECK(trace.observed_restoring >= 1);
    if (retained) {
        /* Owner-restart stop: the runtime refuses to claim a restore while the
         * module still holds the owner resource; the module stays loaded. */
        CHECK(outcome == VBC_STOP_RELOAD_REQUIRED);
        CHECK(trace.observed_disabled == 0);
        std::puts("i18n owner retained");
        return 0;
    }
    CHECK(outcome == VBC_STOP_RESTORED);
    CHECK(trace.observed_disabled >= 1);
    std::puts("i18n owner ok");
    return 0;
}
