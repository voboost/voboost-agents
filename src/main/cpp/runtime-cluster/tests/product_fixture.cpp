#include "voboost_cluster_agent_v3.h"
#include <cassert>
#include <cstring>
#include <string>
#include <vector>
extern "C" const VbcRuntimeV2 *vbc_runtime_v2();
struct Observation {
    std::string        id, reason;
    VbcObservedStateV2 state;
    uint64_t           revision, generation;
};
static std::vector<Observation>       observations;
static std::vector<std::string>       events;
static bool                           ui;
static unsigned                       starts[2], stops[2], frames[2];
static int                            outcome;
static const VbcNativeAgentContextV3 *contexts[2];
static void (*old_report)(void *, VbcModuleStateV2, const char *);
static void *old_user;
static int   start0(const VbcNativeAgentContextV3 *c) {
    contexts[0] = c;
    ++starts[0];
    old_report = c->report;
    old_user   = c->report_user;
    c->report(c->report_user, VBC_MODULE_APPLIED, "premature");
    return 0;
}
static int start1(const VbcNativeAgentContextV3 *c) {
    contexts[1] = c;
    ++starts[1];
    return 0;
}
static void ready0() {
    events.push_back("ready0");
}
static void ready1() {
    events.push_back("ready1");
}
static void frame0() {
    ++frames[0];
    contexts[0]->report(contexts[0]->report_user, VBC_MODULE_APPLIED, "readback0");
}
static void frame1() {
    ++frames[1];
}
static void data(const void *p, uint32_t n) {
    assert(n == 533);
    assert(*(const unsigned *)p == 73);
}
static VbcStopOutcomeV2 stop0() {
    ++stops[0];
    return (VbcStopOutcomeV2)outcome;
}
static VbcStopOutcomeV2 stop1() {
    ++stops[1];
    return VBC_STOP_RESTORED;
}
static VbcNativeAgentV3 agents[] = {
        {3, sizeof(VbcNativeAgentV3), "fixture0", "cluster", start0, ready0, frame0, data, stop0},
        {3, sizeof(VbcNativeAgentV3), "fixture1", "cluster", start1, ready1, frame1, data, stop1}};
static const VbcNativeAgentV3 *entry0() {
    return &agents[0];
}
static const VbcNativeAgentV3 *entry1() {
    return &agents[1];
}
static void *resolve(const char *path, const char *symbol) {
    assert(!strcmp(symbol, "vbc_native_agent_v3"));
    return strstr(path, "0") ? (void *)entry0 : (void *)entry1;
}
static uint64_t fixture_clock() {
    return 1000;
}
static void log(const char *) {}
static int  compatible(const char *, const char *) {
    return 1;
}
static int ready() {
    return ui;
}
static void observation(void *, const VbcModuleObservationV2 *o) {
    observations.push_back(
            {o->id, o->reason, o->state, o->desired_revision, o->lifecycle_generation});
}
static void original_frame() {
    events.push_back("oem-frame");
}
static void original_init(void *a, void *b, void *c, void *d) {
    assert(a == (void *)1 && b == (void *)2 && c == (void *)3 && d == (void *)4);
    events.push_back("oem-init");
}
static void original_data(void *p, void *q, uint32_t n) {
    assert(*(unsigned *)p == 73 && q == (void *)7 && n == 533);
    events.push_back("oem-data");
}
int main() {
    const char           *sha  = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    VbcHostV2             host = {2,          sizeof(host), resolve, fixture_clock, log,
                                  compatible, ready,        nullptr, observation};
    VbcKeyValueV2         fixed[]  = {{"capacity", "56000"}};
    VbcAuthorizedModuleV2 auths[]  = {{sizeof(auths[0]), "fixture0", "cluster", "/fixture0.so",
                                       "vbc_native_agent_v3", fixed, 1},
                                      {sizeof(auths[0]), "fixture1", "cluster", "/fixture1.so",
                                       "vbc_native_agent_v3", nullptr, 0}};
    VbcRuntimeAuthorizationV2 auth = {2, sizeof(auth), sha, sha, auths, 2};
    const auto               *r    = vbc_runtime_v2();
    auths[1].id                    = "fixture0";
    assert(r->initialize(&host, &auth) != 0);
    assert(starts[0] + starts[1] == 0);
    auths[1].id     = "fixture1";
    auto saved      = agents[1].frame;
    agents[1].frame = nullptr;
    assert(r->initialize(&host, &auth) != 0);
    agents[1].frame = saved;
    assert(r->initialize(&host, &auth) == 0);
    VbcModuleDesiredV2  desired[] = {{sizeof(desired[0]), "fixture0", 1, nullptr, 0},
                                     {sizeof(desired[0]), "fixture1", 1, nullptr, 0}};
    VbcRuntimeDesiredV2 d         = {2, sizeof(d), sha, sha, 1, desired, 2};
    d.module_count                = 1;
    assert(r->apply_desired(&d) != 0);
    d.module_count            = 2;
    VbcKeyValueV2 collision[] = {{"capacity", "12"}};
    desired[0].options        = collision;
    desired[0].option_count   = 1;
    assert(r->apply_desired(&d) != 0);
    desired[0].options      = nullptr;
    desired[0].option_count = 0;
    assert(r->apply_desired(&d) == 0);
    r->engine_update((void *)original_frame);
    assert(starts[0] == 1 && starts[1] == 1 && frames[0] == 0);
    assert(observations.back().state == VBC_OBSERVED_WAITING_UI);
    r->engine_init((void *)original_init, (void *)1, (void *)2, (void *)3, (void *)4);
    assert(frames[0] == 0);
    ui = true;
    r->engine_update((void *)original_frame);
    assert(frames[0] == 1 && frames[1] == 1);
    unsigned packet = 73;
    r->gauge_data((void *)original_data, &packet, (void *)7, 533);
    assert(packet == 73);
    auto          stale      = old_report;
    auto          stale_user = old_user;
    VbcKeyValueV2 option[]   = {{"mode", "one"}};
    desired[0].options       = option;
    desired[0].option_count  = 1;
    d.desired_revision       = 2;
    assert(r->apply_desired(&d) == 0);
    r->engine_update((void *)original_frame);
    assert(stops[0] == 1 && starts[0] == 2 && starts[1] == 1);
    auto n = observations.size();
    stale(stale_user, VBC_MODULE_FAILED, "stale");
    assert(observations.size() == n);
    d.desired_revision = 1;
    assert(r->apply_desired(&d) != 0);
    d.desired_revision = 3;
    desired[0].enabled = 0;
    outcome            = VBC_STOP_FAILED;
    assert(r->apply_desired(&d) == 0);
    r->engine_update((void *)original_frame);
    assert(observations.back().id == "fixture1");
    bool restoring = false, failed = false;
    for (auto &o : observations) {
        if (o.id == "fixture0" && o.revision == 3) {
            restoring |= o.state == VBC_OBSERVED_RESTORING;
            failed |= o.state == VBC_OBSERVED_FAILED;
            assert(o.state != VBC_OBSERVED_DISABLED);
        }
    }
    assert(restoring && failed);
    assert(r->stop() == VBC_STOP_RELOAD_REQUIRED);
    assert(stops[1] == 1);
}
