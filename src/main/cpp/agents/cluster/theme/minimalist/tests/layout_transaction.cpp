#include "../src/layout_transaction.h"

#include <assert.h>
#include <vector>

using minimalist::Edit;
using minimalist::LayoutTransaction;
using minimalist::Result;

struct Scene {
    std::vector<int> events;
    bool active[6]{};
    unsigned fail_apply{};
    unsigned fail_restore{};

    static bool set(void *context, unsigned id, bool apply) {
        auto &scene = *static_cast<Scene *>(context);
        scene.events.push_back(apply ? static_cast<int>(id) : -static_cast<int>(id));
        // A native call may mutate its property and then fail readback.
        if (apply) {
            scene.active[id] = true;
            return scene.fail_apply != id;
        }
        if (scene.fail_restore == id) {
            return false;
        }
        scene.active[id] = false;
        return true;
    }
};

static void prepared_scene_waits_for_matching_cluster_generation() {
    Scene scene;
    const Edit point[] = {{1, Scene::set}, {2, Scene::set}, {3, Scene::set}};
    LayoutTransaction transaction;
    assert(transaction.prepare(9, point, 3, &scene) == Result::Prepared);
    assert(transaction.apply(8) == Result::Prepared);
    assert(scene.events.empty());
    assert(transaction.apply(9) == Result::Applied);
    assert(transaction.apply(9) == Result::Applied);
    assert((scene.events == std::vector<int>{1, 2, 3}));
    assert(transaction.apply(10) == Result::Unavailable);
    assert((scene.events == std::vector<int>{1, 2, 3, -3, -2, -1}));
}

static void partial_change_restores_oem_before_removing_compact_nodes() {
    Scene scene;
    // A single frame installs both compact branches before obscuring OEM content.
    const Edit point[] = {{1, Scene::set}, {2, Scene::set}, {3, Scene::set}, {4, Scene::set}};
    scene.fail_apply = 4;
    LayoutTransaction transaction;
    assert(transaction.prepare(1, point, 4, &scene) == Result::Prepared);
    assert(transaction.apply(1) == Result::Unavailable);
    assert((scene.events == std::vector<int>{1, 2, 3, 4, -4, -3, -2, -1}));
    for (bool applied : scene.active) {
        assert(!applied);
    }
}

static void rejected_scene_cannot_reuse_old_preparation() {
    Scene scene;
    const Edit complete[] = {{1, Scene::set}};
    const Edit incomplete[] = {{1, nullptr}};
    LayoutTransaction transaction;
    assert(transaction.prepare(1, complete, 1, &scene) == Result::Prepared);
    assert(transaction.prepare(2, incomplete, 1, &scene) == Result::Unavailable);
    assert(transaction.apply(1) == Result::Unavailable);
    assert(scene.events.empty());
}

static void failed_oem_restore_preserves_compact_information_until_retry() {
    Scene scene;
    const Edit point[] = {{1, Scene::set}, {2, Scene::set}, {3, Scene::set}, {4, Scene::set}};
    LayoutTransaction transaction;
    assert(transaction.prepare(1, point, 4, &scene) == Result::Prepared);
    assert(transaction.apply(1) == Result::Applied);
    scene.fail_restore = 3;
    assert(transaction.restore() == Result::RestoreRequired);
    assert(scene.active[1] && scene.active[2] && scene.active[3] && !scene.active[4]);
    assert(transaction.prepare(2, point, 4, &scene) == Result::RestoreRequired);
    scene.fail_restore = 0;
    assert(transaction.restore() == Result::Unavailable);
    assert((scene.events == std::vector<int>{1, 2, 3, 4, -4, -3, -3, -2, -1}));
}

int main() {
    prepared_scene_waits_for_matching_cluster_generation();
    partial_change_restores_oem_before_removing_compact_nodes();
    rejected_scene_cannot_reuse_old_preparation();
    failed_oem_restore_preserves_compact_information_until_retry();
}
