#include "backend.h"
#include "voboost_cluster_agent_v3.h"
namespace {
const VbcNativeAgentContextV3 *context;
int (*on_ui)();
int (*process_id)();
int (*hide_icon)();
uint64_t ui_epoch, prepare_generation;
bool enabled, prepared, failed;
VbcModuleStateV2 reported;
const char *reported_reason;
void report(VbcModuleStateV2 state, const char *reason) {
    if (context && (reported != state || reported_reason != reason)) {
        reported = state;
        reported_reason = reason;
        context->report(context->report_user, state, reason);
    }
}
int restore() {
    if (!prepared) {
        return 0;
    }
    int result = vbc_pw_backend_stop();
    if (result < 0) {
        failed = true;
        report(VBC_MODULE_RELOAD_REQUIRED, "PW visual source removal requires owner reload");
        return result;
    }
    prepared = false;
    ui_epoch = 0;
    return 0;
}
int start(const VbcNativeAgentContextV3 *c) {
    if (enabled || failed || !c || c->abi != VBC_AGENT_ABI_V3 || c->size < sizeof(*c) ||
        !c->host || !c->host->resolve || !c->report) {
        return -1;
    }
    on_ui = (int (*)()) c->host->resolve(nullptr, "vbc_host_ui_frame");
    hide_icon = (int (*)()) c->host->resolve(nullptr, "vehicleDrivePedestrianWarningHideIcon");
    process_id = (int (*)()) c->host->resolve("/lib64/libc.so.4", "getpid");
    if (!on_ui || !process_id || !hide_icon) {
        return -1;
    }
    context = c;
    enabled = true;
    reported = (VbcModuleStateV2)0;
    reported_reason = nullptr;
    report(VBC_MODULE_WAITING_UI, "PW visual owner awaiting original UI frame");
    return 0;
}
void frame() {
    if (!enabled || failed || on_ui() != 1) {
        return;
    }
    int process = process_id();
    if (process <= 0) {
        if (restore() == 0) {
            report(VBC_MODULE_WAITING_UI, "PW visual owner unavailable");
        }
        return;
    }
    if (hide_icon() != 1) {
        if (restore() == 0) {
            report(VBC_MODULE_APPLIED, "Pedestrian warning uses the original indicator");
        }
        return;
    }
    if (!prepared) {
        if (prepare_generation == UINT64_MAX) {
            failed = true;
            report(VBC_MODULE_FAILED, "PW visual prepare generation exhausted");
            return;
        }
        int result = vbc_pw_backend_prepare(context->host->resolve, on_ui);
        if (result < 0) {
            if (result == -2) {
                failed = true;
                report(VBC_MODULE_RELOAD_REQUIRED, "PW visual backend exception requires reload");
            } else {
                report(VBC_MODULE_WAITING_UI, vbc_pw_backend_reason());
            }
            return;
        }
        prepared = true;
        ui_epoch = ++prepare_generation;
    }
    VbcPwMaskFrame frame = {};
    frame.size = sizeof(frame);
    frame.process_identity = (uint64_t)process;
    frame.ui_epoch = ui_epoch;
    frame.enabled = 1;
    int result = vbc_pw_backend_owner_tick(&frame);
    if (result == -2) {
        failed = true;
        report(VBC_MODULE_RELOAD_REQUIRED, "PW visual backend restore requires reload");
    } else if (result == 1) {
        report(VBC_MODULE_APPLIED, "PW indicator hidden by saved setting");
    } else {
        report(VBC_MODULE_WAITING_UI, vbc_pw_backend_reason());
    }
}
void ready() {
}
void data(const void *, uint32_t) {
}
VbcStopOutcomeV2 stop() {
    enabled = false;
    if (failed) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    return restore() < 0 ? VBC_STOP_RELOAD_REQUIRED : VBC_STOP_RESTORED;
}
const VbcNativeAgentV3 agent = {VBC_AGENT_ABI_V3, sizeof(agent),
                                "vehicle-drive-pedestrian-warning", "cluster", start, ready, frame, data, stop};
}
extern "C" const VbcNativeAgentV3 *vbc_native_agent_v3() {
    return &agent;
}
