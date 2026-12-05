#include "kanzi_point_scene.h"

#if defined(VOBOOST_QNX_BARE_LINK) || defined(__QNXNTO__)
#include "../../../../i18n/ru/src/exception_forward.h"
#endif

namespace minimalist {
namespace {

constexpr char   ui[]         = "/lib64/libkzcoreui.so";
constexpr char   themmgr[]    = "/lib64/libappthemmgr.so.0.1";
constexpr char   gnu[]        = "/usr/lib64/libstdc++.so.6";
constexpr size_t max_children = 128;
// The OEM Minimalist theme shows display 1 while the panel is raised and
// display 4 while it is lowered; both are the user's single selected theme.
constexpr unsigned raised_minimalist = 1;
constexpr size_t   theme_record      = 196;

template <size_t N> constexpr NativeStringView view(const char (&name)[N]) {
    return {name, N - 1};
}

constexpr auto point_alias = view("#point");

struct Pin {
    NativeShared value;
    void (*release)(void *) noexcept;

    ~Pin() {
        if (value.owner) {
            release(value.owner);
        }
    }

    NativeShared take() {
        const auto owned = value;
        value            = {};
        return owned;
    }
};

bool same(const NativeShared &left, const NativeShared &right) {
    return left.node == right.node && left.owner == right.owner;
}

bool valid(const NativeShared &node) {
    return node.node && node.owner;
}

// GNU _Sp_counted_base keeps its 32-bit use count right after the vtable. Point
// increments the same word when it stores the NodeSharedPtr of a new theme root,
// so the adopted root is pinned exactly like the OEM pins it.
void retain(void *owner) noexcept {
    __atomic_add_fetch(reinterpret_cast<int *>(owner) + 2, 1, __ATOMIC_ACQ_REL);
}

} // namespace

bool KanziPointScene::resolve(const VbcHostV2 &host) noexcept {
    if (resolver_) {
        return resolver_ == host.resolve && ui_ready_ == host.ui_ready;
    }
#if defined(VOBOOST_QNX_BARE_LINK) || defined(__QNXNTO__)
    if (vbc_i18n_exception_prepare(host.resolve) != 0) {
        discovery_failure_ = "Minimalist QNX exception provider unavailable";
        return false;
    }
#endif
    Methods api{};
#define RESOLVE(field, library, symbol)                                                            \
    api.field = reinterpret_cast<decltype(api.field)>(host.resolve(library, symbol));              \
    if (!api.field) { \
        discovery_failure_ = "Minimalist missing symbol " symbol; \
        return false;                                                                              \
    }
    RESOLVE(theme, themmgr, "_ZN10Appthemmgr8getThemeEPv");
    RESOLVE(screen, nullptr, "_Z20getApplicationScreenv");
    RESOLVE(root, ui, "_ZNK5kanzi6Screen7getRootEv");
    RESOLVE(named, ui, "_ZNK5kanzi4Node7isNamedEN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    RESOLVE(attached, ui, "_ZNK5kanzi4Node10isAttachedEv");
    RESOLVE(visible, ui, "_ZNK5kanzi4Node20isEffectivelyVisibleEv");
    RESOLVE(parent, ui, "_ZNK5kanzi4Node9getParentEv");
    RESOLVE(lookup, ui,
            "_ZN5kanzi4Node13lookupNodeRawEN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    RESOLVE(count, ui, "_ZNK5kanzi6Node2D13getChildCountEv");
    RESOLVE(child, ui, "_ZNK5kanzi6Node2D8getChildEm");
    RESOLVE(has_child, ui, "_ZNK5kanzi6Node2D8hasChildERKNS_4NodeE");
    RESOLVE(insert, ui, "_ZN5kanzi6Node2D11insertChildEmSt10shared_ptrIS0_E");
    RESOLVE(remove, ui, "_ZN5kanzi6Node2D11removeChildERKNS_4NodeE");
    RESOLVE(set_parent, ui, "_ZN5kanzi4Node9setParentEPS0_");
    RESOLVE(cast, gnu, "__dynamic_cast");
    RESOLVE(upcast, gnu, "_ZNK10__cxxabiv117__class_type_info11__do_upcastEPKS0_PPv");
    RESOLVE(node_type, ui, "_ZTIN5kanzi4NodeE");
    RESOLVE(node2d_type, ui, "_ZTIN5kanzi6Node2DE");
    RESOLVE(empty_type, ui, "_ZTIN5kanzi11EmptyNode2DE");
    RESOLVE(release, gnu, "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv");
#undef RESOLVE
    api_      = api;
    resolver_ = host.resolve;
    ui_ready_ = host.ui_ready;
    return true;
}

bool KanziPointScene::raised() const {
    // Read-only: the stock selector of this Point process, the same record its
    // own dataPrepare() reads. Nothing here selects a theme or a panel position.
    alignas(alignof(void *)) unsigned char record[theme_record];
    api_.theme(record);
    unsigned id = 0;
    __builtin_memcpy(&id, record, sizeof(id));
    return id == raised_minimalist;
}

void *KanziPointScene::as_node2d(const void *node) const {
    return node ? api_.cast(node, api_.node_type, api_.node2d_type, -1) : nullptr;
}

NativeShared KanziPointScene::find_child(void *parent, NativeStringView name) const {
    void *parent_2d = as_node2d(parent);
    if (!parent_2d) {
        return {};
    }
    const auto count = api_.count(parent_2d);
    if (count > max_children) {
        return {};
    }
    Pin match{{}, api_.release};
    for (size_t index = 0; index < count; ++index) {
        Pin child{api_.child(parent_2d, index).value, api_.release};
        if (!valid(child.value) ||
            !api_.upcast(api_.node2d_type, api_.node_type, &child.value.node) ||
            !child.value.node || api_.parent(child.value.node) != parent) {
            return {};
        }
        if (api_.named(child.value.node, name)) {
            if (match.value.owner) {
                return {};
            }
            match.value = child.take();
        }
    }
    return match.take();
}

void KanziPointScene::drop_pins() noexcept {
    for (size_t index = StockCount; index > 0; --index) {
        if (stock_[index - 1].owner) {
            api_.release(stock_[index - 1].owner);
        }
        stock_[index - 1] = {};
    }
    if (screen_.owner) {
        api_.release(screen_.owner);
        screen_ = {};
    }
    nodes_    = {};
    detached_ = false;
}

bool KanziPointScene::discover(const VbcHostV2 &host) noexcept {
    discovery_failure_ = "Minimalist scene host unavailable";
    if (screen_.owner || host.abi != VBC_HOST_ABI_V2 || host.size < sizeof(host) || !host.resolve ||
        !host.ui_ready || host.ui_ready() != 1 || !resolve(host)) {
        return false;
    }
    // Declared in ancestry order so each lookup is restricted to its own parent.
    constexpr struct Path {
        Stock            id, parent;
        NativeStringView name;
        const char *failure;
    } paths[] = {
            {MainPoint, RootPage, view("mainPoint"), "Minimalist missing stock node mainPoint"},
            {Point, MainPoint, view("point"), "Minimalist missing stock node point"},
            {All, Point, view("all"), "Minimalist missing stock node all"},
            {Animation, All, view("ani"), "Minimalist missing stock node ani"},
            {Speed, All, view("speed"), "Minimalist missing stock node speed"},
            {SpeedBackground, Animation, view("speed_area"), "Minimalist missing stock node speed_area"},
            {Power, All, view("power"), "Minimalist missing stock node power"},
            {PowerBackground, Animation, view("power_area"), "Minimalist missing stock node power_area"},
            {Navigation, All, view("speed_power"), "Minimalist missing stock node speed_power"},
            {SpeedLimit, All, view("speedLimit"), "Minimalist missing stock node speedLimit"},
    };
    try {
        Pin screen{api_.screen().value, api_.release};
        if (!valid(screen.value)) {
            discovery_failure_ = "Minimalist application screen unavailable";
            return false;
        }
        Pin root{api_.root(screen.value.node).value, api_.release};
        if (!valid(root.value) ||
            !api_.upcast(api_.node2d_type, api_.node_type, &root.value.node) || !root.value.node ||
            !api_.named(root.value.node, view("RootPage"))) {
            discovery_failure_ = "Minimalist expected attached RootPage";
            return false;
        }
        // The stock display changes before the OEM replaces its root. Refuse the
        // lowered Minimalist (display 4) and every other theme before pinning.
        if (!raised()) {
            discovery_failure_ = "Minimalist stock display is not the raised Minimalist";
            return false;
        }
        screen_          = screen.take();
        detached_        = false;
        stock_[RootPage] = root.take();
        for (const auto &path : paths) {
            stock_[path.id] = find_child(stock_[path.parent].node, path.name);
            if (!stock_[path.id].owner) {
                discovery_failure_ = path.failure;
                drop_pins();
                return false;
            }
        }
        if (!api_.cast(stock_[SpeedLimit].node, api_.node_type, api_.empty_type, -1)) {
            discovery_failure_ = "Minimalist stock speed limit has unexpected type";
            drop_pins();
            return false;
        }
        if (!current()) {
            discovery_failure_ = "Minimalist stock scene ownership or point alias mismatch";
            drop_pins();
            return false;
        }
        nodes_.parent = stock_[Point].node;
        // Only the stock right block is ever masked. The stock speed keeps its
        // readings and the stock limit, navigation and warnings keep their owners.
        nodes_.stock             = {stock_[Power].node, stock_[PowerBackground].node};
        nodes_.stock_speed_limit = stock_[SpeedLimit].node;
        nodes_.navigation        = stock_[Navigation].node;
        discovery_failure_ = nullptr;
        return true;
    } catch (...) {
        discovery_failure_ = "Minimalist scene inspection raised an exception";
        drop_pins();
        return false;
    }
}

bool KanziPointScene::walk_detached(const NativeShared &root, NativeShared *pins) {
    // Declared in ancestry order so each lookup is restricted to its own parent.
    constexpr struct Path {
        Stock            id, parent;
        NativeStringView name;
        const char *failure;
    } paths[] = {
            {All, Point, view("all"), "Minimalist missing stock node all"},
            {Animation, All, view("ani"), "Minimalist missing stock node ani"},
            {Speed, All, view("speed"), "Minimalist missing stock node speed"},
            {SpeedBackground, Animation, view("speed_area"), "Minimalist missing stock node speed_area"},
            {Power, All, view("power"), "Minimalist missing stock node power"},
            {PowerBackground, Animation, view("power_area"), "Minimalist missing stock node power_area"},
            {Navigation, All, view("speed_power"), "Minimalist missing stock node speed_power"},
            {SpeedLimit, All, view("speedLimit"), "Minimalist missing stock node speedLimit"},
    };
    // The lowered Minimalist is another tree without the power ring and the
    // navigation branch. The display ID refuses it before any pin is taken.
    if (!api_.named(root.node, view("point")) || api_.parent(root.node) || api_.attached(root.node) ||
        !raised()) {
        discovery_failure_ = "Minimalist stock display is not the raised Minimalist";
        return false;
    }
    void *point = as_node2d(root.node);
    // A fresh OEM root holds nothing beside its stock "all".
    if (!point || api_.count(point) != 1) {
        discovery_failure_ = "Minimalist expected a fresh OEM root";
        return false;
    }
    for (const auto &path : paths) {
        pins[path.id] = find_child(pins[path.parent].node, path.name);
        if (!pins[path.id].owner) {
            discovery_failure_ = path.failure;
            return false;
        }
    }
    if (!api_.cast(pins[SpeedLimit].node, api_.node_type, api_.empty_type, -1)) {
        discovery_failure_ = "Minimalist stock speed limit has unexpected type";
        return false;
    }
    if (api_.lookup(pins[Speed].node, point_alias) != root.node ||
        api_.lookup(pins[SpeedLimit].node, point_alias) != root.node) {
        discovery_failure_ = "Minimalist stock scene ownership or point alias mismatch";
        return false;
    }
    discovery_failure_ = nullptr;
    return true;
}

bool KanziPointScene::accepts(const VbcHostV2 &host, const NativeShared &root) noexcept {
    discovery_failure_ = "Minimalist scene host unavailable";
    if (!valid(root) || host.abi != VBC_HOST_ABI_V2 || host.size < sizeof(host) || !host.resolve ||
        !host.ui_ready || !resolve(host)) {
        return false;
    }
    // Nothing changes: the pins of this call are released before it returns.
    NativeShared pins[StockCount]{};
    pins[Point] = root;
    bool accepted = false;
    try {
        accepted = walk_detached(root, pins);
    } catch (...) {
        discovery_failure_ = "Minimalist scene inspection raised an exception";
    }
    for (size_t index = All; index < StockCount; ++index) {
        if (pins[index].owner) {
            api_.release(pins[index].owner);
        }
    }
    return accepted;
}

bool KanziPointScene::adopt(const VbcHostV2 &host, const NativeShared &root) noexcept {
    // The caller hands the previous scene back stock before a new root is adopted.
    drop_pins();
    discovery_failure_ = "Minimalist scene host unavailable";
    if (!valid(root) || host.abi != VBC_HOST_ABI_V2 || host.size < sizeof(host) || !host.resolve ||
        !host.ui_ready || host.ui_ready() != 1 || !resolve(host)) {
        return false;
    }
    try {
        retain(root.owner);
        stock_[Point] = root;
        detached_      = true;
        if (!walk_detached(root, stock_)) {
            drop_pins();
            return false;
        }
        nodes_.parent = root.node;
        // Only the stock right block is ever masked. The stock speed keeps its
        // readings and the stock limit, navigation and warnings keep their owners.
        nodes_.stock             = {stock_[Power].node, stock_[PowerBackground].node};
        nodes_.stock_speed_limit = stock_[SpeedLimit].node;
        nodes_.navigation        = stock_[Navigation].node;
        return true;
    } catch (...) {
        discovery_failure_ = "Minimalist scene inspection raised an exception";
        drop_pins();
        return false;
    }
}

bool KanziPointScene::links_current(unsigned first) const {
    // Acquired pins are retained across root changes. Recheck their parent links on every use.
    constexpr Stock parents[] = {
            RootPage, MainPoint, Point, All, All, Animation, All, Animation, All, All,
    };
    static_assert(sizeof(parents) / sizeof(*parents) == StockCount - 1);
    for (size_t index = first; index < StockCount; ++index) {
        void *parent    = stock_[parents[index - 1]].node;
        void *parent_2d = as_node2d(parent);
        if ((!detached_ && !api_.attached(stock_[index].node)) ||
            api_.parent(stock_[index].node) != parent || !parent_2d ||
            !api_.has_child(parent_2d, stock_[index].node)) {
            return false;
        }
    }
    return api_.lookup(stock_[Speed].node, point_alias) == stock_[Point].node &&
           api_.lookup(stock_[SpeedLimit].node, point_alias) == stock_[Point].node;
}

bool KanziPointScene::current() const {
    // A lowered panel or another theme withdraws the compact block even while the
    // OEM still shows the previous root.
    if (ui_ready_() != 1 || !raised()) {
        return false;
    }
    // An adopted root is proven by its own links: the OEM attaches it after the edit.
    if (detached_) {
        return stock_[Point].owner && links_current(All);
    }
    if (!screen_.owner) {
        return false;
    }
    Pin screen{api_.screen().value, api_.release};
    if (!same(screen.value, screen_)) {
        return false;
    }
    Pin root{api_.root(screen_.node).value, api_.release};
    if (!valid(root.value) || !api_.upcast(api_.node2d_type, api_.node_type, &root.value.node) ||
        !same(root.value, stock_[RootPage]) || !api_.attached(root.value.node)) {
        return false;
    }
    return links_current(MainPoint);
}

bool KanziPointScene::normal() const {
    if (!layout_current()) {
        return false;
    }
    // The stock block must be the OEM's own visible drawing before it is replaced;
    // an adopted root receives its binding values only with the attachment.
    return detached_ || (api_.visible(stock_[Speed].node) && api_.visible(stock_[Power].node));
}

bool KanziPointScene::layout_current() const {
    if (!current()) {
        return false;
    }
    return detached_ || (api_.visible(stock_[All].node) && !api_.visible(stock_[Navigation].node));
}

bool KanziPointScene::prepare(const CompactNodes &compact) noexcept {
    if (nodes_.compact.right.power.owner) {
        return false;
    }
    try {
        if (!normal()) {
            return false;
        }
        void *point = as_node2d(nodes_.parent);
        if (!point || api_.count(point) != 1 || !api_.has_child(point, stock_[All].node)) {
            return false;
        }
        const NativeShared     branches[] = {compact.right.power, compact.right.drive_mode};
        const NativeStringView names[]    = {view("power"), view("powerMode")};
        static_assert(sizeof(branches) / sizeof(*branches) == compact_branches);
        for (size_t index = 0; index < compact_branches; ++index) {
            const auto &branch = branches[index];
            if (!valid(branch) || !as_node2d(branch.node) || api_.parent(branch.node) ||
                api_.attached(branch.node) || !api_.named(branch.node, names[index])) {
                return false;
            }
        }
        nodes_.compact = compact;
        return true;
    } catch (...) {
        return false;
    }
}

bool KanziPointScene::set_attached(void *parent, const NativeShared &node, bool add) noexcept {
    const auto &compact = nodes_.compact;
    if (!parent || parent != nodes_.parent || !valid(node) ||
        (!same(node, compact.right.power) && !same(node, compact.right.drive_mode)) ||
        ui_ready_() != 1) {
        return false;
    }
    try {
        void *parent_2d = as_node2d(parent);
        void *child_2d  = as_node2d(node.node);
        if (!parent_2d || !child_2d) {
            return false;
        }
        const bool member = api_.has_child(parent_2d, node.node);
        void      *owner  = api_.parent(node.node);
        if (add) {
            if (!normal() || member || owner || api_.attached(node.node)) {
                return false;
            }
            const auto count = api_.count(parent_2d);
            if (count >= max_children) {
                return false;
            }
            // The OEM copies the borrowed GNU shared pair into the child list.
            const NativeShared child{child_2d, node.owner};
            api_.insert(parent_2d, count, &child);
            if (api_.count(parent_2d) != count + 1) {
                return false;
            }
            Pin inserted{api_.child(parent_2d, count).value, api_.release};
            // An adopted root is not attached yet; the OEM attaches it with the edit in place.
            return same(inserted.value, child) && api_.parent(node.node) == parent &&
                   (detached_ || api_.attached(node.node));
        }
        // An insertion may have thrown after growing the vector but before setting the parent.
        if (owner && owner != parent) {
            return false;
        }
        if (member) {
            api_.remove(parent_2d, node.node);
        } else if (owner == parent) {
            // removeChild erases its entry before setParent detaches the subtree.
            api_.set_parent(node.node, nullptr);
        }
        return !api_.has_child(parent_2d, node.node) && !api_.parent(node.node) &&
               !api_.attached(node.node);
    } catch (...) {
        return false;
    }
}

bool KanziPointScene::is_current() const noexcept {
    try {
        return layout_current();
    } catch (...) {
        return false;
    }
}

bool KanziPointScene::readback() const noexcept {
    try {
        if (!nodes_.compact.right.power.owner || !layout_current()) {
            return false;
        }
        const void *parent    = nodes_.parent;
        const void *parent_2d = as_node2d(parent);
        if (!parent_2d) {
            return false;
        }
        const auto &compact    = nodes_.compact;
        void *const branches[] = {compact.right.power.node, compact.right.drive_mode.node};
        // Both detached OEM branches must resolve the live #point of this scene.
        for (auto *branch : branches) {
            if (!api_.has_child(parent_2d, branch) || api_.parent(branch) != parent ||
                (!detached_ && !api_.attached(branch)) || !api_.visible(branch) ||
                api_.lookup(branch, point_alias) != parent) {
                return false;
            }
        }
        // The stock speed stays the only Point speed and keeps its stock drawing;
        // #point holds nothing beside the stock "all" and the two right branches.
        // An adopted root gets its stock binding values only with the attachment.
        return (detached_ || api_.visible(stock_[Speed].node)) &&
               api_.count(parent_2d) == 1 + compact_branches;
    } catch (...) {
        return false;
    }
}

bool KanziPointScene::release() noexcept {
    if (nodes_.compact.right.power.owner) {
        const auto &compact = nodes_.compact;
        const bool  mode    = set_attached(nodes_.parent, compact.right.drive_mode, false);
        const bool  power   = set_attached(nodes_.parent, compact.right.power, false);
        if (!mode || !power) {
            return false;
        }
    }
    if (screen_.owner && ui_ready_() != 1) {
        return false;
    }
    drop_pins();
    return true;
}

} // namespace minimalist
