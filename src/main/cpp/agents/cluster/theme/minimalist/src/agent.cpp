#include "kanzi_point_scene.h"
#include "kanzi_visibility.h"
#include "voboost_cluster_agent_v3.h"

namespace {
using namespace minimalist;

constexpr char id[] = "cluster-theme-minimalist";
constexpr char domain[] = "cluster";
const VbcNativeAgentContextV3 *context{};
KanziPointScene scene;
CompactPrefabs prefabs;
PointScene layout;
constexpr unsigned leased = 2;
VisibilitySource sources[leased];
constexpr const char *stock_names[leased] = {"power", "power_area"};
// Node.Visible value-source stacks of the stock nodes, captured before each
// hide touches the OEM local value. The stock speed, speed background, speed
// limit and navigation keep their OEM visibility: Gauge still draws the raised
// speed ring and Point keeps its live speed readings.
char stacks[leased][112];
const char *mask_detail{};
bool prepared{};
uint64_t generation{};
VbcModuleStateV2 last_state{};
const char *last_reason{};

void report(VbcModuleStateV2 state, const char *reason) {
    if (last_state != state || last_reason != reason) {
        last_state = state;
        last_reason = reason;
        context->report(context->report_user, state, reason);
    }
}

// Appends bounded text and returns the new length; the target stays terminated.
unsigned append(char *target, unsigned capacity, unsigned length, const char *text) noexcept {
    for (unsigned index = 0; text[index] && length + 1 < capacity; ++index) {
        target[length++] = text[index];
    }
    target[length] = '\0';
    return length;
}

bool usable(void *, const PointSceneNodes &) noexcept {
    return scene.is_current();
}

bool attach(void *, void *parent, const NativeShared &node, bool enabled) noexcept {
    return scene.set_attached(parent, node, enabled);
}

bool readback(void *, const PointSceneNodes &) noexcept {
    if (!scene.readback()) {
        return false;
    }
    // The compact branches replace the stock right block only while every leased
    // stock node is still hidden by our write; an OEM re-show yields the stock
    // layout.
    const auto &stock = scene.nodes().stock;
    void *const nodes[] = {stock.power, stock.power_background};
    for (unsigned index = 0; index < leased; ++index) {
        if (!KanziVisibility::hidden(sources[index], nodes[index])) {
            return false;
        }
    }
    return true;
}

bool mask(void *, void *node, bool enabled) noexcept {
    const auto &stock = scene.nodes().stock;
    void *const nodes[] = {stock.power, stock.power_background};
    unsigned index = 0;
    while (index < leased && nodes[index] != node) {
        ++index;
    }
    if (index == leased) {
        return false;
    }
    if (enabled && KanziVisibility::describe(node, stacks[index], sizeof(stacks[index]))) {
        // Journal the OEM stack before the first write changes it, once per
        // distinct stack: a failing apply retries every frame.
        static char journaled[leased][sizeof(stacks[0])];
        unsigned difference = 0;
        while (stacks[index][difference] == journaled[index][difference] &&
               stacks[index][difference]) {
            ++difference;
        }
        if (stacks[index][difference] != journaled[index][difference]) {
            unsigned cursor = 0;
            while ((journaled[index][cursor] = stacks[index][cursor])) {
                ++cursor;
            }
            static char journal[256];
            unsigned length = append(journal, sizeof(journal), 0, "cluster-theme-minimalist stock ");
            length = append(journal, sizeof(journal), length, stock_names[index]);
            length = append(journal, sizeof(journal), length, " Node.Visible ");
            append(journal, sizeof(journal), length, stacks[index]);
            context->host->log(journal);
        }
    }
    const bool accepted = KanziVisibility::set(sources[index], node, enabled);
    if (enabled && !accepted) {
        // One fixed reason per edit; capture the precise step and the OEM stack.
        static char detail[VBC_MAX_REASON_BYTES + 1];
        const char *reason = visibility_source_failure();
        unsigned length =
                append(detail, sizeof(detail), 0, reason ? reason : KanziVisibility::failure());
        if (stacks[index][0]) {
            length = append(detail, sizeof(detail), length, "; ");
            append(detail, sizeof(detail), length, stacks[index]);
        }
        mask_detail = detail;
    }
    return accepted;
}

// The layout transaction reports one fixed reason per edit; capture the precise
// OEM call that refused at the moment it failed, so the restore pass cannot
// overwrite it, and let the status name both.
const char *layout_failure() {
    const char *reason = layout.apply_failure();
    if (!reason || !mask_detail) {
        return reason;
    }
    static char combined[VBC_MAX_REASON_BYTES + 1];
    unsigned length = append(combined, sizeof(combined), 0, reason);
    length = append(combined, sizeof(combined), length, ": ");
    append(combined, sizeof(combined), length, mask_detail);
    return combined;
}

bool restore() noexcept {
    if (layout.restore() == Result::RestoreRequired || !scene.release() || !prefabs.release()) {
        return false;
    }
    prepared = false;
    return true;
}

int start(const VbcNativeAgentContextV3 *candidate) {
    if (context || !candidate || candidate->abi != VBC_AGENT_ABI_V3 ||
        candidate->size < sizeof(*candidate) || !candidate->host || !candidate->host->resolve ||
        !candidate->host->log || !candidate->host->ui_ready || !candidate->report) {
        return -1;
    }
    context = candidate;
    last_state = static_cast<VbcModuleStateV2>(0);
    last_reason = nullptr;
    report(VBC_MODULE_WAITING_UI, "awaiting raised Minimalist scene");
    return 0;
}

// The layout transaction reports one fixed reason per edit; the scene operations
// stay valid for the lifetime of this module.
constexpr PointSceneOps operations{nullptr, usable, attach, readback, mask};

// Resolves the compact branches and arms the transaction on the adopted scene.
// Returns one fixed reason per step, or null once the edit may be applied.
const char *arm(const VbcHostV2 &host) noexcept {
    if (!KanziVisibility::open(host)) {
        return "Minimalist visibility sources unavailable";
    }
    if (!prefabs.prepare_stock(host, scene.anchor())) {
        return "Minimalist compact OEM prefabs unavailable";
    }
    if (!scene.prepare(prefabs.nodes())) {
        return "Minimalist compact branches failed preparation";
    }
    if (generation == UINT64_MAX ||
        layout.prepare(++generation, scene.nodes(), operations) != Result::Prepared) {
        return "Minimalist Point layout transaction unavailable";
    }
    prepared = true;
    return nullptr;
}

// Applies the armed edit and reports; a refused edit is handed back at once.
void settle() {
    mask_detail = nullptr;
    const auto state = layout.apply(generation);
    if (state == Result::Applied) {
        report(VBC_MODULE_APPLIED, "compact Minimalist scene applied");
    } else if (restore()) {
        const char *failure = layout_failure();
        report(VBC_MODULE_WAITING_UI, failure ? failure : "Minimalist layout is not applied");
    } else {
        report(VBC_MODULE_RELOAD_REQUIRED, "Minimalist scene restoration unverified");
    }
}

void refuse(const char *failure) {
    if (restore()) {
        report(VBC_MODULE_WAITING_UI, failure);
    } else {
        report(VBC_MODULE_RELOAD_REQUIRED, "Minimalist scene restoration unverified");
    }
}

// A plan delivered through the UI dispatcher while the raised Minimalist is
// already on screen adopts the live attached scene here.
void frame() {
    if (!context || context->host->ui_ready() != 1) {
        return;
    }
    const auto &host = *context->host;
    if (prepared) {
        settle();
        return;
    }
    if (!scene.discover(host)) {
        report(VBC_MODULE_WAITING_UI, scene.discovery_failure());
        return;
    }
    const char *failure = arm(host);
    if (failure) {
        refuse(failure);
        return;
    }
    settle();
}

// OEM root build: the stock Point hands over the theme root it has just
// instantiated and attaches it only after this call returns, so the edit is in
// the tree before the first frame of that root. A refused candidate leaves the
// current edit alone: the stock Point rebuilds a root only for another display.
void scene_root(void *object, void *owner) noexcept {
    if (!context || context->host->ui_ready() != 1 || !object || !owner) {
        return;
    }
    const auto &host = *context->host;
    const NativeShared root{object, owner};
    // Another prefab or an unexpected tree: nothing is touched.
    if (!scene.accepts(host, root)) {
        if (!prepared) {
            report(VBC_MODULE_WAITING_UI, scene.discovery_failure());
        }
        return;
    }
    // The OEM discards the previous root right after this call: hand it back stock.
    if (prepared && !restore()) {
        report(VBC_MODULE_RELOAD_REQUIRED, "Minimalist scene restoration unverified");
        return;
    }
    if (!scene.adopt(host, root)) {
        report(VBC_MODULE_WAITING_UI, scene.discovery_failure());
        return;
    }
    const char *failure = arm(host);
    if (failure) {
        refuse(failure);
        return;
    }
    settle();
}

VbcStopOutcomeV2 stop() {
    if (!context) {
        return VBC_STOP_RESTORED;
    }
    if (!restore()) {
        return VBC_STOP_RELOAD_REQUIRED;
    }
    KanziVisibility::close();
    context = nullptr;
    return VBC_STOP_RESTORED;
}

void engine_ready() {}
void gauge_data(const void *, uint32_t) {}

const VbcNativeAgentV3 agent{VBC_AGENT_ABI_V3, sizeof(agent), id, domain,
                              start, engine_ready, frame, gauge_data, stop};
} // namespace

extern "C" const VbcNativeAgentV3 *vbc_native_agent_v3() {
    return &agent;
}

// Second export of this module. The Voboost implant calls it synchronously from
// its kzuPrefabTemplateInstantiate interposer on the Kanzi UI thread with the
// borrowed {Node*, control block} pair of the OEM NodeSharedPtr, and only for a
// display 1 root while this module is enabled in the accepted plan.
extern "C" void vbc_native_agent_scene_root_v1(void *object, void *owner) {
    scene_root(object, owner);
}
