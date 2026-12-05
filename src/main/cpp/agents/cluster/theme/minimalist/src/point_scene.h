#ifndef VOBOOST_MINIMALIST_POINT_SCENE_H
#define VOBOOST_MINIMALIST_POINT_SCENE_H

#include "compact_prefabs.h"
#include "layout_transaction.h"

namespace minimalist {

struct PointSceneNodes {
    void *parent;
    // Detached OEM branches of the lowered right block. The stock speed, its
    // background, the stock speed limit and navigation are never replaced.
    CompactNodes compact;
    struct {
        void *power;
        void *power_background;
    } stock;
    void *stock_speed_limit;
    void *navigation;
};

struct PointSceneOps {
    void *context;
    // Recheck the raised display, ownership, stock visibility and navigation.
    bool (*usable)(void *, const PointSceneNodes &) noexcept;
    bool (*attach)(void *, void *parent, const NativeShared &, bool add) noexcept;
    // Prove bindings to the active #point and visible power presentation.
    bool (*readback)(void *, const PointSceneNodes &) noexcept;
    // Remove only the override added by this operation.
    bool (*mask)(void *, void *node, bool enabled) noexcept;
};

// The UI-thread caller pins all nodes and keeps the operations alive through
// restoration. Supply only nodes from the current raised Minimalist Point scene.
class PointScene {
public:
    Result prepare(uint64_t generation, const PointSceneNodes &nodes, const PointSceneOps &ops);
    Result apply(uint64_t approved_generation);
    const char *apply_failure() const noexcept { return apply_failure_; }
    Result restore();

private:
    static bool change(void *, unsigned, bool);

    LayoutTransaction transaction_;
    PointSceneNodes nodes_{};
    PointSceneOps ops_{};
    Result state_{Result::Unavailable};
    const char *apply_failure_ = nullptr;
};

} // namespace minimalist

#endif
