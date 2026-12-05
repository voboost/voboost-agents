#include "point_scene.h"

namespace minimalist {
namespace {

enum EditId {
    CompactRightPower,
    CompactRightMode,
    Readback,
    StockPower,
    StockPowerBackground,
};

bool distinct_nodes(const PointSceneNodes &nodes) {
    const void *const required[] = {
            nodes.parent,            nodes.compact.right.power.node,
            nodes.compact.right.drive_mode.node, nodes.stock.power,
            nodes.stock.power_background, nodes.stock_speed_limit, nodes.navigation,
    };
    for (size_t i = 0; i < sizeof(required) / sizeof(*required); ++i) {
        if (!required[i]) {
            return false;
        }
        for (size_t prior = 0; prior < i; ++prior) {
            if (required[prior] == required[i]) {
                return false;
            }
        }
    }
    return nodes.compact.right.power.owner && nodes.compact.right.drive_mode.owner;
}

} // namespace

Result PointScene::prepare(uint64_t generation, const PointSceneNodes &nodes,
                           const PointSceneOps &ops) {
    if (restore() == Result::RestoreRequired) {
        return Result::RestoreRequired;
    }
    if (!generation || !ops.usable || !ops.attach || !ops.readback || !ops.mask ||
        !distinct_nodes(nodes) || !ops.usable(ops.context, nodes)) {
        return Result::Unavailable;
    }
    const Edit edits[] = {
            {CompactRightPower, change}, {CompactRightMode, change},
            {Readback, change}, {StockPower, change}, {StockPowerBackground, change},
    };
    state_ = transaction_.prepare(generation, edits, sizeof(edits) / sizeof(*edits), this);
    if (state_ == Result::Prepared) {
        nodes_ = nodes;
        ops_   = ops;
    }
    return state_;
}

Result PointScene::apply(uint64_t approved_generation) {
    apply_failure_ = nullptr;
    if (state_ == Result::RestoreRequired) {
        return restore();
    }
    if (state_ == Result::Unavailable) {
        return state_;
    }
    if (!ops_.usable(ops_.context, nodes_)) {
        apply_failure_ = "Minimalist live Point scene no longer matches";
        return restore();
    }
    if (state_ == Result::Applied && !ops_.readback(ops_.context, nodes_)) {
        apply_failure_ = "Minimalist compact scene lost its live binding";
        return restore();
    }
    state_ = transaction_.apply(approved_generation);
    return state_ == Result::Unavailable ? restore() : state_;
}

Result PointScene::restore() {
    state_ = transaction_.restore();
    if (state_ != Result::RestoreRequired) {
        nodes_ = {};
        ops_   = {};
    }
    return state_;
}

bool PointScene::change(void *context, unsigned id, bool enabled) {
    auto &scene       = *static_cast<PointScene *>(context);
    const auto &ops   = scene.ops_;
    const auto &nodes = scene.nodes_;
    bool accepted;
    switch (id) {
        case CompactRightPower:
            accepted = ops.attach(ops.context, nodes.parent, nodes.compact.right.power, enabled);
            break;
        case CompactRightMode:
            accepted = ops.attach(ops.context, nodes.parent, nodes.compact.right.drive_mode, enabled);
            break;
        case Readback:
            accepted = !enabled || ops.readback(ops.context, nodes);
            break;
        case StockPower:
            accepted = ops.mask(ops.context, nodes.stock.power, enabled);
            break;
        case StockPowerBackground:
            accepted = ops.mask(ops.context, nodes.stock.power_background, enabled);
            break;
        default:
            return false;
    }
    if (enabled && !accepted) {
        constexpr const char *reasons[] = {
            "Minimalist could not attach compact power",
            "Minimalist could not attach compact drive mode",
            "Minimalist compact branches did not pass readback",
            "Minimalist could not hide stock power",
            "Minimalist could not hide stock power background",
        };
        static_assert(sizeof(reasons) / sizeof(*reasons) == StockPowerBackground + 1);
        scene.apply_failure_ = reasons[id];
    }
    return accepted;
}

} // namespace minimalist
