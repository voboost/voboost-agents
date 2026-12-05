#include "../src/point_scene.h"

#include <assert.h>
#include <vector>

using namespace minimalist;

struct Scene {
    // 1 parent (#point), 2 compact power, 3 compact drive mode, 4 stock power,
    // 5 stock power background, 6 stock speed limit, 7 navigation.
    int  nodes[8]{};
    bool enabled[8]{};
    bool navigation{};
    bool connected{true};
    bool limit_excluded{true};
    bool foreign_mask{};
    unsigned display = 1;
    unsigned probes{};
    std::vector<int> changes;

    PointSceneNodes view() {
        return {&nodes[1],
                {{{&nodes[2], &nodes[2]}, {&nodes[3], &nodes[3]}}},
                {&nodes[4], &nodes[5]},
                &nodes[6],
                &nodes[7]};
    }

    static bool usable(void *data, const PointSceneNodes &view) noexcept {
        auto &scene = *static_cast<Scene *>(data);
        ++scene.probes;
        // The stock display is read before any edit; a lowered panel (display 4)
        // or another theme withdraws the compact block.
        return scene.display == 1 && !scene.navigation && scene.limit_excluded &&
               view.stock_speed_limit == &scene.nodes[6] && view.navigation == &scene.nodes[7];
    }
    static bool attach(void *data, void *parent, const NativeShared &node, bool add) noexcept {
        auto &scene = *static_cast<Scene *>(data);
        assert(parent == &scene.nodes[1]);
        const auto id = static_cast<int>(static_cast<int *>(node.node) - scene.nodes);
        assert(id >= 2 && id <= 3);
        scene.enabled[id] = add;
        scene.changes.push_back(add ? id : -id);
        return true;
    }

    static bool readback(void *data, const PointSceneNodes &) noexcept {
        auto &scene = *static_cast<Scene *>(data);
        return scene.connected && scene.enabled[2] && scene.enabled[3];
    }

    static bool mask(void *data, void *node, bool enabled) noexcept {
        auto &scene = *static_cast<Scene *>(data);
        const auto id = static_cast<int>(static_cast<int *>(node) - scene.nodes);
        // Only the stock right block may be masked. The stock speed, its
        // background, the speed limit and navigation never pass through here.
        if (id < 4 || id > 5) {
            scene.foreign_mask = true;
            return false;
        }
        scene.enabled[id] = enabled;
        scene.changes.push_back(enabled ? id : -id);
        return true;
    }

    PointSceneOps ops() {
        return {this, usable, attach, readback, mask};
    }
};

static void disconnected_replacement_leaves_all_oem_graphics() {
    Scene scene;
    scene.connected = false;
    PointScene point;
    assert(point.prepare(4, scene.view(), scene.ops()) == Result::Prepared);
    assert(point.apply(4) == Result::Unavailable);
    assert(std::string_view(point.apply_failure()) == "Minimalist compact branches did not pass readback");
    assert((scene.changes == std::vector<int>{2, 3, -3, -2}));
    const auto probes = scene.probes;
    scene.connected = true;
    assert(point.apply(4) == Result::Unavailable);
    assert(scene.changes.size() == 4 && scene.probes == probes);
    for (bool enabled : scene.enabled) {
        assert(!enabled);
    }
    assert(!scene.foreign_mask);
}

static void navigation_restores_oem_graphics_before_removing_replacements() {
    Scene scene;
    PointScene point;
    assert(point.prepare(4, scene.view(), scene.ops()) == Result::Prepared);
    assert(point.apply(3) == Result::Prepared);
    assert(scene.changes.empty());
    assert(point.apply(4) == Result::Applied);
    assert((scene.changes == std::vector<int>{2, 3, 4, 5}));
    assert(scene.enabled[4] && scene.enabled[5]);
    scene.navigation = true;
    assert(point.apply(4) == Result::Unavailable);
    assert((scene.changes == std::vector<int>{2, 3, 4, 5, -5, -4, -3, -2}));
    assert(!scene.foreign_mask);
}

static void lowered_display_restores_the_oem_right_block() {
    Scene scene;
    PointScene point;
    assert(point.prepare(4, scene.view(), scene.ops()) == Result::Prepared);
    assert(point.apply(4) == Result::Applied);
    // The OEM lowers the display before it replaces its root: the compact block
    // must already be gone and the stock right block back.
    scene.display = 4;
    assert(point.apply(4) == Result::Unavailable);
    assert((scene.changes == std::vector<int>{2, 3, 4, 5, -5, -4, -3, -2}));
    for (bool enabled : scene.enabled) {
        assert(!enabled);
    }
    // A later frame cannot re-apply onto the lowered display.
    assert(point.apply(4) == Result::Unavailable);
    assert(scene.changes.size() == 8);
    scene.display = 1;
    assert(point.prepare(5, scene.view(), scene.ops()) == Result::Prepared);
    assert(point.apply(5) == Result::Applied);
    assert((scene.changes == std::vector<int>{2, 3, 4, 5, -5, -4, -3, -2, 2, 3, 4, 5}));
}

static void rejects_a_mask_that_includes_the_stock_speed_limit() {
    Scene scene;
    auto nodes = scene.view();
    nodes.stock.power = nodes.stock_speed_limit;
    PointScene point;
    assert(point.prepare(4, nodes, scene.ops()) == Result::Unavailable);
    assert(scene.changes.empty());
}

static void rejects_duplicate_speed_limit_in_replacement() {
    Scene scene;
    scene.limit_excluded = false;
    PointScene point;
    assert(point.prepare(4, scene.view(), scene.ops()) == Result::Unavailable);
    assert(scene.changes.empty());
}

static void incomplete_right_block_leaves_the_entire_oem_scene_in_place() {
    Scene scene;
    auto nodes = scene.view();
    nodes.compact.right.drive_mode = {};
    PointScene point;
    assert(point.prepare(4, nodes, scene.ops()) == Result::Unavailable);
    assert(point.apply(4) == Result::Unavailable);
    assert(scene.changes.empty());
}

static void loss_of_the_live_binding_restores_oem_graphics() {
    Scene scene;
    PointScene point;
    assert(point.prepare(4, scene.view(), scene.ops()) == Result::Prepared);
    assert(point.apply(4) == Result::Applied);
    scene.connected = false;
    assert(point.apply(4) == Result::Unavailable);
    for (bool enabled : scene.enabled) {
        assert(!enabled);
    }
}

int main() {
    disconnected_replacement_leaves_all_oem_graphics();
    navigation_restores_oem_graphics_before_removing_replacements();
    lowered_display_restores_the_oem_right_block();
    rejects_a_mask_that_includes_the_stock_speed_limit();
    rejects_duplicate_speed_limit_in_replacement();
    incomplete_right_block_leaves_the_entire_oem_scene_in_place();
    loss_of_the_live_binding_restores_oem_graphics();
}
