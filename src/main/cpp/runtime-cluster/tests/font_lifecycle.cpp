/* Host lifecycle fixture for the font-cyrillic agent: admission, retained
 * buffers and honest stop, without OEM inputs or a real font stack. The
 * executable self-asserts (exit 0). The agent and the fixture share one
 * translation unit so the internal-linkage agent instance is reachable. */
#include "font.h"
#include "voboost_cluster_agent_v3.h"
#include "voboost_font_loader_v1.h"
#include <cstdio>
#include <cstdlib>
#include <cstring>

namespace fixture {
struct Model {
    int                install_fail;
    int                installs, removes;
    VbcFontTransformV1 transform;
    VbcFontResultV1    result;
    void              *user;
    int                reports_failed, reports_waiting, reports_reload, reports_applied;
    int                identity_probes;
    bool               missing_symbol;
};
static Model model;
static int   install(const char *owner, VbcFontTransformV1 transform, void *user) {
    (void)owner;
    if (model.install_fail)
        return 1;
    model.installs++;
    model.transform = transform;
    model.user      = user;
    return 0;
}
static int install_observed(const char *owner, VbcFontTransformV1 transform, VbcFontResultV1 result,
                            void *user, uint64_t *prior_faces) {
    if (install(owner, transform, user))
        return 1;
    model.result = result;
    if (prior_faces)
        *prior_faces = 0;
    return 0;
}
static int remove_owner(const char *owner) {
    (void)owner;
    model.removes++;
    model.transform = nullptr;
    model.result    = nullptr;
    return 0;
}
static VbcFontLoaderV1        loader_v1 = {1, sizeof(VbcFontLoaderV1), &install, &remove_owner,
                                           &install_observed};
static const VbcFontLoaderV1 *loader_entry() {
    return &loader_v1;
}
static void *resolve(const char *path, const char *name) {
    if (std::strcmp(name, "vbc_font_loader_v1") == 0) {
        return reinterpret_cast<void *>(&loader_entry);
    }
    if (path && std::strcmp(path, "/lib64/libkzcoreui.so") == 0 &&
        std::strcmp(name, "FT_New_Memory_Face") == 0 && !model.missing_symbol) {
        return reinterpret_cast<void *>(&install);
    }
    return nullptr;
}
static int compatible(const char *, const char *) {
    model.identity_probes++;
    return 0;
}
static void     log_line(const char *) {}
static uint64_t monotonic_ms() {
    return 0;
}
static VbcHostV2 host_v2 = {VBC_HOST_ABI_V2, sizeof(VbcHostV2), &resolve, &monotonic_ms, &log_line,
                            &compatible,     nullptr,           nullptr,  nullptr};
static void      report(void *, VbcModuleStateV2 state, const char *) {
    if (state == VBC_MODULE_FAILED)
        model.reports_failed++;
    if (state == VBC_MODULE_WAITING_UI)
        model.reports_waiting++;
    if (state == VBC_MODULE_RELOAD_REQUIRED)
        model.reports_reload++;
    if (state == VBC_MODULE_APPLIED) {
        model.reports_applied++;
    }
}
static VbcNativeAgentContextV3 context_v3 = {VBC_AGENT_ABI_V3,
                                             sizeof(VbcNativeAgentContextV3),
                                             &host_v2,
                                             "font-cyrillic",
                                             "cluster",
                                             nullptr,
                                             0,
                                             nullptr,
                                             &report};
#define CHECK(cond)                                                                                \
    do {                                                                                           \
        if (!(cond)) {                                                                             \
            std::fprintf(stderr, "FAIL %s\n", #cond);                                              \
            std::exit(1);                                                                          \
        }                                                                                          \
    } while (0)
} // namespace fixture

/* Host stubs for the exact/verify primitives the agent calls on the real
 * target; the lifecycle contract itself is what this fixture asserts. */
extern "C" {
size_t vbc_font_exact(const unsigned char *, size_t, unsigned char *, size_t) {
    return 0;
}
void vbc_font_sha256(const unsigned char *, size_t, char *) {}
}

/* The production agent compiled into this translation unit (internal linkage). */
#include "agent.cpp"

int main() {
    using namespace fixture;
    const VbcNativeAgentV3 *agent = &::agent;
    CHECK(std::strcmp(agent->id, "font-cyrillic") == 0);

    /* Structural host/loader/symbol failures reject before installing callbacks. */
    host_v2.abi = VBC_HOST_ABI_V2 + 1;
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    host_v2.abi = VBC_HOST_ABI_V2;
    host_v2.size = sizeof(host_v2) - 1;
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    host_v2.size = sizeof(host_v2);
    loader_v1.abi = 2;
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    loader_v1.abi = 1;
    loader_v1.size = offsetof(VbcFontLoaderV1, install_observed);
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    loader_v1.size = sizeof(loader_v1);
    loader_v1.install_observed = nullptr;
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    loader_v1.install_observed = install_observed;
    loader_v1.remove = nullptr;
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    loader_v1.remove = remove_owner;
    model.missing_symbol = true;
    CHECK(agent->start(&context_v3) != 0 && model.installs == 0);
    model.missing_symbol = false;
    model.reports_failed = 0;

    /* Admission refused: no callback may survive a failed install. */
    model.install_fail = 1;
    CHECK(agent->start(&context_v3) != 0);
    CHECK(model.transform == nullptr);
    CHECK(model.reports_failed == 1);
    model.install_fail = 0;

    /* Admission accepted with the v1 observed tail: waiting report, zero faces. */
    CHECK(agent->start(&context_v3) == 0);
    CHECK(model.transform != nullptr);
    CHECK(::prior_faces == 0);
    CHECK(model.reports_waiting == 1);
    CHECK(model.identity_probes == 0);
    agent->engine_ready();
    CHECK(model.reports_applied == 0);

    /* Retained buffers: unrelated input size passes through untouched. */
    static unsigned char unrelated[1024];
    std::memset(unrelated, 0x33, sizeof(unrelated));
    size_t               size = sizeof(unrelated);
    const unsigned char *pass = model.transform(model.user, unrelated, size, &size);
    CHECK(pass == unrelated);
    CHECK(size == sizeof(unrelated));

    /* Honest stop drains the loader callbacks and reports RESTORED. */
    CHECK(agent->stop() == VBC_STOP_RESTORED);
    CHECK(model.removes == 1);
    CHECK(model.transform == nullptr);
    CHECK(model.result == nullptr);

    /* Stop is idempotent: no second remove after the drain. */
    CHECK(agent->stop() == VBC_STOP_RESTORED);
    CHECK(model.removes == 1);

    /* Re-start admits again after the honest drain. */
    CHECK(agent->start(&context_v3) == 0);
    CHECK(model.installs == 2);
    /* A transformed buffer alone cannot claim an accepted FreeType face. */
    unsigned char input[1] = {}, output[1] = {};
    model.result(model.user, input, 1, output, 1644272, 0, 0);
    agent->engine_ready();
    CHECK(model.reports_failed == 2 && model.reports_applied == 0);
    CHECK(agent->stop() == VBC_STOP_RESTORED);
    CHECK(agent->start(&context_v3) == 0);
    model.result(model.user, input, 1, output, 1644272, 0, 1);
    CHECK(model.reports_applied == 1);
    agent->engine_ready();
    CHECK(model.reports_applied == 2);
    CHECK(agent->stop() == VBC_STOP_RESTORED);
    std::puts("font lifecycle ok");
    return 0;
}
