#include "../src/kanzi_point_scene.h"

#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

using namespace minimalist;

namespace {

struct Node {
    explicit Node(const char *label) : name(label) {}
    const char         *name;
    Node               *parent = nullptr;
    std::vector<Node *> children;
    bool                visible  = true;
    bool                empty_2d = true;
    unsigned            pins     = 0;
    // Node2D.RenderTransformation as stored by the OEM KZB: scale, scale, angle, x, y.
    float               transform[5] = {1.0f, 1.0f, 0.0f, 0.0f, 0.0f};
};

// Node2D.RenderTransformation of the OEM records: the lowered right block sits
// where the lowered project puts it; the raised power block is a ring at another place.
constexpr float lowered_power_srt[5]    = {1.0f, 1.0f, 0.0f, 1399.0f, 200.0f};
constexpr float lowered_mode_srt[5]     = {1.0f, 1.0f, 0.0f, 1415.0f, 390.0f};
constexpr float raised_power_srt[5]     = {1.0f, 1.0f, 0.0f, 1368.0f, 264.0f};

// The OEM Minimalist theme: display 1 raised, display 4 lowered.
constexpr unsigned raised_minimalist = 1;
constexpr unsigned lowered_minimalist = 4;
constexpr size_t   theme_record_bytes = 196;

struct Scene {
    Node        screen{"Screen"}, root{"RootPage"}, main{"mainPoint"}, point{"point"}, all{"all"};
    Node        animation{"ani"}, speed{"speed"}, speed_background{"speed_area"};
    Node        power{"power"}, power_background{"power_area"}, navigation{"speed_power"};
    Node        raised_limit{"speedLimit"};
    Node        compact_power{"power"}, compact_mode{"powerMode"};
    // Lowered speed branch of the same private KZB: it nests its own speed limit
    // and would duplicate the Gauge speed ring, so it is never instantiated.
    Node        compact_speed{"speed"}, compact_limit{"speedLimit"};
    Node        next_screen{"Screen"}, next_root{"RootPage"};
    bool        ui_ready           = true;
    unsigned    display_theme      = raised_minimalist;
    bool        theme_raises       = false;
    bool        scene_replaced     = false;
    const Node *disconnected_alias = nullptr;
    Node       *fail_on_insert     = nullptr;
    const Node *fail_on_remove     = nullptr;

    Scene();
    ~Scene();
    CompactNodes compact() {
        return {{{&compact_power, &compact_power}, {&compact_mode, &compact_mode}}};
    }
};

Scene *active;
int    node_type, node2d_type, empty_type;

Node &get(const void *object) {
    return *const_cast<Node *>(static_cast<const Node *>(object));
}

void link(Node &parent, size_t index, Node &node) {
    parent.children.insert(parent.children.begin() + static_cast<long>(index), &node);
    node.parent = &parent;
    ++node.pins;
}

Scene::Scene() {
    active = this;
    link(screen, 0, root);
    link(root, 0, main);
    link(main, 0, point);
    link(point, 0, all);
    link(all, 0, animation);
    link(all, 1, speed);
    power.transform[3] = raised_power_srt[3];
    power.transform[4] = raised_power_srt[4];
    link(all, 2, power);
    link(all, 3, navigation);
    link(all, 4, raised_limit);
    link(animation, 0, speed_background);
    link(animation, 1, power_background);
    link(compact_speed, 0, compact_limit);
    link(next_screen, 0, next_root);
    navigation.visible  = false;
    compact_power.pins = compact_mode.pins = 1;
    for (unsigned index = 0; index < 5; ++index) {
        compact_power.transform[index] = lowered_power_srt[index];
        compact_mode.transform[index]  = lowered_mode_srt[index];
    }
}

Scene::~Scene() {
    assert(screen.pins == 0 && root.pins == 1 && main.pins == 1 && point.pins == 1);
    assert(all.pins == 1 && animation.pins == 1 && speed.pins == 1 && speed_background.pins == 1);
    assert(power.pins == 1 && power_background.pins == 1 && navigation.pins == 1);
    assert(next_screen.pins == 0 && next_root.pins == 1);
    // The lowered speed branch is retained by nobody and stays outside the scene.
    assert(compact_speed.pins == 0 && compact_limit.pins == 1);
    assert(compact_power.pins == 1 && compact_mode.pins == 1);
    assert(raised_limit.parent == &all && raised_limit.pins == 1);
}

NativeSharedResult retain(Node &node) {
    ++node.pins;
    return {{&node, &node}};
}

// GNU _Sp_counted_base of the NodeSharedPtr that kzuPrefabTemplateInstantiate
// returns: the 32-bit use count follows the vtable.
struct Control {
    const void *vtable = nullptr;
    int         use;
    int         weak;
};
Control *oem_control = nullptr;

// The stock Point instantiates this tree for a theme root and attaches it to
// mainPoint only after kzuPrefabTemplateInstantiate has returned.
struct OemRoot {
    Node point{"point"}, all{"all"}, animation{"ani"}, speed{"speed"};
    Node speed_background{"speed_area"}, power{"power"}, power_background{"power_area"};
    Node navigation{"speed_power"}, limit{"speedLimit"};
    Control control{nullptr, 1, 1};
    bool    discarded = false;

    OemRoot() {
        assert(!oem_control);
        oem_control = &control;
        link(point, 0, all);
        link(all, 0, animation);
        link(all, 1, speed);
        power.transform[3] = raised_power_srt[3];
        power.transform[4] = raised_power_srt[4];
        link(all, 2, power);
        link(all, 3, navigation);
        link(all, 4, limit);
        link(animation, 0, speed_background);
        link(animation, 1, power_background);
        navigation.visible = false;
    }
    ~OemRoot() {
        // Handed back stock and detached: the OEM reference is the only one left.
        assert(control.use == (discarded ? 0 : 1) && !point.parent && point.pins == 0);
        assert(all.pins == 1 && animation.pins == 1 && speed.pins == 1 &&
               speed_background.pins == 1 && power.pins == 1 && power_background.pins == 1 &&
               navigation.pins == 1 && limit.pins == 1);
        oem_control = nullptr;
    }
    NativeShared shared() const {
        return {const_cast<Node *>(&point), const_cast<Control *>(&control)};
    }
    // Every stock value of the tree, for byte-for-byte comparisons.
    std::string signature() const {
        const Node *const nodes[] = {&point,           &all,        &animation, &speed,
                                     &speed_background, &power,      &power_background,
                                     &navigation,       &limit};
        std::string       text;
        for (const auto *node : nodes) {
            text += node->name;
            text += node->visible ? " v" : " h";
            text += node->parent ? " p" : " -";
            text += " " + std::to_string(node->pins) + " " + std::to_string(node->transform[3]) +
                    "," + std::to_string(node->transform[4]) + ":";
            for (const auto *child : node->children) {
                text += child->name;
                text += ",";
            }
            text += ";";
        }
        return text;
    }
};

NativeSharedResult screen() {
    return retain(active->scene_replaced ? active->next_screen : active->screen);
}

NativeSharedResult root(const void *object) {
    return retain(*get(object).children.at(0));
}

void release(void *owner) noexcept {
    if (owner == oem_control) {
        // The agent pinned the OEM root through the GNU use count.
        assert(oem_control->use >= 1);
        --oem_control->use;
        return;
    }
    assert(get(owner).pins);
    --get(owner).pins;
}

// Appthemmgr::getTheme(void*): copies the 196-byte OEM display-theme record of
// this Point process under the OEM mutex; the first field is the display ID.
void theme(void *output) {
    assert(reinterpret_cast<uintptr_t>(output) % alignof(void *) == 0);
    if (active->theme_raises) {
        throw 1;
    }
    auto *record = static_cast<unsigned char *>(output);
    std::memset(record, 0, theme_record_bytes);
    std::memcpy(record, &active->display_theme, sizeof(active->display_theme));
}

bool named(const void *object, NativeStringView name) {
    return std::strlen(get(object).name) == name.size &&
           std::memcmp(get(object).name, name.data, name.size) == 0;
}

bool attached(const void *object) {
    for (auto *node = &get(object); node; node = node->parent) {
        if (node == &active->screen || node == &active->next_screen) {
            return true;
        }
    }
    return false;
}

bool visible(const void *object) {
    for (auto *node = &get(object); node; node = node->parent) {
        if (!node->visible) {
            return false;
        }
    }
    return true;
}

void *parent(const void *object) {
    return get(object).parent;
}

void *lookup(void *object, NativeStringView alias) {
    assert(alias.size == 6 && std::memcmp(alias.data, "#point", 6) == 0);
    if (object == active->disconnected_alias) {
        return nullptr;
    }
    // Kanzi resolves an alias along the parent chain, attached or not.
    for (auto *node = &get(object); node; node = node->parent) {
        if (!std::strcmp(node->name, "point")) {
            return node;
        }
    }
    return nullptr;
}

size_t count(const void *object) {
    return get(object).children.size();
}

NativeSharedResult child(const void *object, size_t index) {
    return retain(*get(object).children.at(index));
}

bool has_child(const void *object, const void *node) {
    const auto &children = get(object).children;
    return std::find(children.begin(), children.end(), node) != children.end();
}

void insert(void *object, size_t index, const NativeShared *node) {
    assert(node->node == node->owner && !get(node->node).parent);
    link(get(object), index, get(node->node));
    if (node->node == active->fail_on_insert) {
        get(node->node).parent = nullptr;
        throw 1;
    }
}

void remove(void *object, const void *child) {
    auto &siblings = get(object).children;
    auto  position = std::find(siblings.begin(), siblings.end(), child);
    assert(position != siblings.end());
    siblings.erase(position);
    release(&get(child));
    if (child == active->fail_on_remove) {
        active->fail_on_remove = nullptr;
        throw 1;
    }
    get(child).parent = nullptr;
}

void set_parent(void *object, void *parent) {
    assert(!parent && get(object).parent == &active->point);
    assert(!has_child(&active->point, object));
    get(object).parent = nullptr;
}

void *cast(const void *object, const void *source, const void *destination, ptrdiff_t) {
    const bool node_matches = source == &node_type &&
                              (destination == &node2d_type ||
                               (destination == &empty_type && get(object).empty_2d));
    return node_matches ? const_cast<void *>(object) : nullptr;
}

bool upcast(const void *source, const void *destination, void **object) {
    return *object && source == &node2d_type && destination == &node_type;
}

// The agent may only read the stock theme record of its own process. A theme,
// skin or panel-position setter is not part of the Compact Minimalist contract.
bool same_srt(const float (&left)[5], const float (&right)[5]) {
    return std::memcmp(left, right, sizeof(left)) == 0;
}

bool lowered_block_in_place(const Scene &scene) {
    return same_srt(scene.compact_power.transform, lowered_power_srt) &&
           same_srt(scene.compact_mode.transform, lowered_mode_srt);
}

void *resolve(const char *library, const char *name) {
    assert(!std::strstr(name, "setTheme") && !std::strstr(name, "setLcdpos") &&
           !std::strstr(name, "setdisplaytheme") && !std::strstr(name, "chgThemCmd"));
    // Voboost owns no geometry: the lowered right block keeps its OEM layout, so
    // the agent never resolves a property writer, a width or a transformation.
    assert(!std::strstr(name, "setPropertyI") && !std::strstr(name, "RenderTransformation") &&
           !std::strstr(name, "WidthProperty") && !std::strstr(name, "LayoutTransformation") &&
           !std::strstr(name, "setWidth") && !std::strstr(name, "setHeight"));
#define MAP(symbol, value)                                                                         \
    if (!std::strcmp(name, symbol))                                                                \
    return reinterpret_cast<void *>(value)
    if (!std::strcmp(name, "_ZN10Appthemmgr8getThemeEPv")) {
        assert(library && !std::strcmp(library, "/lib64/libappthemmgr.so.0.1"));
        return reinterpret_cast<void *>(&theme);
    }
    MAP("_Z20getApplicationScreenv", &screen);
    MAP("_ZNK5kanzi6Screen7getRootEv", &root);
    MAP("_ZNK5kanzi4Node7isNamedEN5boost17basic_string_viewIcSt11char_traitsIcEEE", &named);
    MAP("_ZNK5kanzi4Node10isAttachedEv", &attached);
    MAP("_ZNK5kanzi4Node20isEffectivelyVisibleEv", &visible);
    MAP("_ZNK5kanzi4Node9getParentEv", &parent);
    MAP("_ZN5kanzi4Node13lookupNodeRawEN5boost17basic_string_viewIcSt11char_traitsIcEEE", &lookup);
    MAP("_ZNK5kanzi6Node2D13getChildCountEv", &count);
    MAP("_ZNK5kanzi6Node2D8getChildEm", &child);
    MAP("_ZNK5kanzi6Node2D8hasChildERKNS_4NodeE", &has_child);
    MAP("_ZN5kanzi6Node2D11insertChildEmSt10shared_ptrIS0_E", &insert);
    MAP("_ZN5kanzi6Node2D11removeChildERKNS_4NodeE", &remove);
    MAP("_ZN5kanzi4Node9setParentEPS0_", &set_parent);
    MAP("__dynamic_cast", &cast);
    MAP("_ZNK10__cxxabiv117__class_type_info11__do_upcastEPKS0_PPv", &upcast);
    MAP("_ZTIN5kanzi4NodeE", &node_type);
    MAP("_ZTIN5kanzi6Node2DE", &node2d_type);
    MAP("_ZTIN5kanzi11EmptyNode2DE", &empty_type);
    MAP("_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv", &release);
#undef MAP
    return nullptr;
}

VbcHostV2 host() {
    VbcHostV2 host{};
    host.abi      = VBC_HOST_ABI_V2;
    host.size     = sizeof(host);
    host.resolve  = resolve;
    host.ui_ready = [] {
        return static_cast<int>(active->ui_ready);
    };
    return host;
}

void attach_right_block(KanziPointScene &adapter, const Scene &scene, const CompactNodes &compact) {
    const auto &nodes = adapter.nodes();
    assert(nodes.parent == &scene.point);
    assert(adapter.set_attached(nodes.parent, compact.right.power, true));
    assert(adapter.set_attached(nodes.parent, compact.right.drive_mode, true));
}

bool discovered(KanziPointScene &adapter) {
    if (adapter.discover(host())) {
        return true;
    }
    std::fprintf(stderr, "discover refused: %s\n", adapter.discovery_failure());
    return false;
}

bool screen_pins_released() {
    return active->screen.pins == 0 && active->next_screen.pins == 0 && active->root.pins == 1;
}

bool stock_intact(const Scene &scene) {
    return visible(&scene.speed) && visible(&scene.speed_background) && visible(&scene.power) &&
           visible(&scene.power_background) && scene.raised_limit.parent == &scene.all &&
           visible(&scene.raised_limit);
}

void attaches_only_the_right_block_and_never_touches_the_stock_speed() {
    Scene           scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    assert(adapter.screen() == &scene.screen);
    assert(adapter.nodes().stock_speed_limit == &scene.raised_limit);
    assert(adapter.nodes().navigation == &scene.navigation);
    // Only the stock right block is offered for masking.
    assert(adapter.nodes().stock.power == &scene.power &&
           adapter.nodes().stock.power_background == &scene.power_background);
    assert(adapter.nodes().stock.power != &scene.speed &&
           adapter.nodes().stock.power_background != &scene.speed_background);
    const auto stock   = scene.all.children;
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    assert(adapter.is_current());
    attach_right_block(adapter, scene, compact);
    assert(adapter.readback());
    assert(lowered_block_in_place(scene));
    // #point holds the stock "all" and exactly the two OEM right branches.
    assert((scene.point.children ==
            std::vector<Node *>{&scene.all, &scene.compact_power, &scene.compact_mode}));
    assert(scene.compact_speed.pins == 0 && !attached(&scene.compact_speed));
    assert(stock_intact(scene));
    scene.compact_mode.visible = false;
    assert(!adapter.readback());
    scene.compact_mode.visible = true;
    assert(adapter.readback());
    // The stock right block is hidden by the lease while the stock speed stays.
    scene.power.visible = false;
    scene.power_background.visible = false;
    assert(adapter.readback());
    scene.navigation.visible = true;
    assert(!adapter.readback());
    scene.navigation.visible = false;
    assert(!adapter.set_attached(&scene.point, {&scene.all, &scene.all}, false));
    assert(!adapter.set_attached(&scene.point, {&scene.raised_limit, &scene.raised_limit}, false));
    assert(!adapter.set_attached(&scene.point, {&scene.speed, &scene.speed}, false));
    assert(!adapter.set_attached(&scene.point, {&scene.speed_background, &scene.speed_background},
                                 false));
    assert(scene.all.children == stock);
    assert(scene.compact_limit.parent == &scene.compact_speed);
    assert(scene.raised_limit.parent == &scene.all);
    assert(lowered_block_in_place(scene));
    assert(adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    assert(lowered_block_in_place(scene));
    assert(same_srt(scene.power.transform, raised_power_srt));
}

void refuses_to_mask_a_stock_speed_as_the_right_block() {
    Scene scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    // A detached branch with any other name or type than the OEM right block
    // is refused before anything visible changes.
    assert(!adapter.prepare({{{&scene.compact_speed, &scene.compact_speed},
                              {&scene.compact_mode, &scene.compact_mode}}}));
    assert(!adapter.prepare({{{&scene.compact_power, &scene.compact_power},
                              {&scene.compact_speed, &scene.compact_speed}}}));
    assert(!adapter.prepare({{{&scene.compact_power, &scene.compact_power}, {}}}));
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    assert(adapter.release());
}

void rejects_a_lowered_or_other_display_before_oem_replaces_the_root() {
    for (const unsigned theme_id : {0U, 2U, 3U, lowered_minimalist, 5U, 6U}) {
        Scene scene;
        scene.display_theme = theme_id;
        KanziPointScene adapter;
        assert(!adapter.discover(host()));
        assert(!std::strcmp(adapter.discovery_failure(),
                            "Minimalist stock display is not the raised Minimalist"));
        assert(!adapter.prepare(scene.compact()));
        assert(!adapter.set_attached(&scene.point, scene.compact().right.power, true));
        assert((scene.point.children == std::vector<Node *>{&scene.all}));
        assert(stock_intact(scene));
        // The panel returns: the unchanged stock scene is accepted again.
        scene.display_theme = raised_minimalist;
        assert(discovered(adapter));
        assert(adapter.is_current());
        assert(adapter.release());
        assert(screen_pins_released());
    }
}

void a_raising_oem_theme_read_withdraws_without_changing_anything() {
    Scene scene;
    scene.theme_raises = true;
    KanziPointScene adapter;
    assert(!adapter.discover(host()));
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    scene.theme_raises = false;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    assert(adapter.readback());
    scene.theme_raises = true;
    assert(!adapter.is_current() && !adapter.readback());
    assert(adapter.set_attached(&scene.point, compact.right.power, false));
    assert(adapter.set_attached(&scene.point, compact.right.drive_mode, false));
    assert(adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
}

void revokes_the_compact_block_when_the_display_is_lowered_with_the_same_root() {
    Scene scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    assert(adapter.readback());
    // The stock display changes before the OEM replaces its root.
    scene.display_theme = lowered_minimalist;
    assert(!adapter.is_current() && !adapter.readback());
    // Removal must not depend on the display: the stock block comes back.
    assert(adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    assert(stock_intact(scene));
    assert(!adapter.discover(host()));
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
}

void withdraws_when_the_oem_hides_the_stock_right_block() {
    Scene scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    // The stock block must be the OEM's own visible drawing before it is replaced.
    scene.power.visible = false;
    assert(!adapter.prepare(compact));
    assert(!adapter.set_attached(&scene.point, compact.right.power, true));
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    scene.power.visible = true;
    assert(adapter.prepare(compact));
    assert(adapter.set_attached(&scene.point, compact.right.power, true));
    scene.power.visible = false;
    assert(!adapter.set_attached(&scene.point, compact.right.drive_mode, true));
    assert(adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
}

void does_not_publish_with_a_third_branch_under_point() {
    Scene scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    // A lowered speed branch under #point would duplicate the Gauge ring.
    link(scene.point, 1, scene.compact_speed);
    assert(!adapter.readback());
    assert(adapter.release());
    // The foreign branch is not ours: it is left exactly where it was.
    assert((scene.point.children ==
            std::vector<Node *>{&scene.all, &scene.compact_speed}));
    remove(&scene.point, &scene.compact_speed);
}

void rejects_ambiguous_stock_branch_without_attaching_anything() {
    Scene scene;
    Node  duplicate{"speed"};
    link(scene.all, scene.all.children.size(), duplicate);
    KanziPointScene adapter;
    assert(!adapter.discover(host()));
    assert(!adapter.prepare(scene.compact()));
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
}

void rejects_a_speed_limit_with_the_wrong_type() {
    Scene scene;
    scene.raised_limit.empty_2d = false;
    KanziPointScene adapter;
    assert(!adapter.discover(host()));
    assert(!std::strcmp(adapter.discovery_failure(), "Minimalist stock speed limit has unexpected type"));
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
}

void lost_stock_speed_limit_alias_withdraws_live_readback() {
    Scene           scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    scene.disconnected_alias = &scene.raised_limit;
    assert(!adapter.readback());
    assert(adapter.release());
}

void navigation_and_lost_alias_withdraw_live_readback() {
    Scene           scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    scene.navigation.visible = true;
    assert(!adapter.readback());
    scene.navigation.visible = false;
    scene.disconnected_alias = &scene.compact_mode;
    assert(!adapter.readback());
    assert(adapter.release());
}

void rolls_back_failed_attachment_after_the_root_is_replaced() {
    Scene           scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    assert(adapter.set_attached(&scene.point, compact.right.power, true));
    scene.fail_on_insert = &scene.compact_mode;
    assert(!adapter.set_attached(&scene.point, compact.right.drive_mode, true));
    // The failed insertion left its entry in the child list; rollback removes it.
    assert(scene.point.children.size() == 3);
    scene.scene_replaced = true;
    assert(!adapter.readback());
    assert(adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    assert((scene.next_screen.children == std::vector<Node *>{&scene.next_root}));
}

void retries_detaching_an_owned_branch_after_removal_erases_its_entry() {
    Scene           scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    scene.fail_on_remove = &scene.compact_power;
    assert(!adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    assert(scene.compact_power.parent == &scene.point);
    assert(adapter.release());
    assert(!scene.compact_power.parent);
}

void leaves_a_prepared_branch_with_a_foreign_parent_alone() {
    Scene           scene;
    KanziPointScene adapter;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    link(scene.next_root, 0, scene.compact_power);
    assert(!adapter.set_attached(&scene.point, compact.right.power, true));
    assert(!adapter.release());
    assert(scene.compact_power.parent == &scene.next_root);
    assert((scene.next_root.children == std::vector<Node *>{&scene.compact_power}));
    remove(&scene.next_root, &scene.compact_power);
    assert(adapter.release());
}

// Removes an OEM child the way Node2D::removeChild does, including its reference.
void detach(Node &parent, Node &child) {
    remove(&parent, &child);
    assert(child.pins == 0 && !child.parent);
}

// The OEM root build hands over the fresh root; the right block is in the tree
// while the root is still detached, so the first frame of that root shows it.
void apply_to_oem_root(KanziPointScene &adapter, Scene &scene, OemRoot &oem) {
    assert(adapter.anchor() == &oem.point);
    assert(adapter.nodes().parent == &oem.point);
    assert(adapter.nodes().stock.power == &oem.power);
    assert(adapter.nodes().stock.power_background == &oem.power_background);
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    assert(adapter.set_attached(&oem.point, compact.right.power, true));
    assert(adapter.set_attached(&oem.point, compact.right.drive_mode, true));
}

void adopts_the_oem_root_before_its_first_frame() {
    Scene           scene;
    KanziPointScene adapter;
    OemRoot         oem;
    const auto      stock = oem.signature();
    assert(oem.control.use == 1 && !attached(&oem.point));
    assert(adapter.accepts(host(), oem.shared()));
    // accepts proves the tree and takes nothing.
    assert(oem.signature() == stock && oem.control.use == 1);
    assert(adapter.nodes().parent == nullptr && !adapter.is_current());
    assert(adapter.adopt(host(), oem.shared()));
    assert(oem.control.use == 2 && oem.all.pins == 2 && oem.limit.pins == 2);
    assert(adapter.is_current());
    apply_to_oem_root(adapter, scene, oem);
    assert(adapter.readback());
    assert(!attached(&oem.point));
    assert((oem.point.children ==
            std::vector<Node *>{&oem.all, &scene.compact_power, &scene.compact_mode}));
    assert(lowered_block_in_place(scene));
    assert(same_srt(oem.power.transform, raised_power_srt));
    assert(oem.power.visible && oem.power_background.visible && oem.speed.visible);
    // The lease hides the stock ring; the stock speed and navigation stay OEM's.
    oem.power.visible = false;
    oem.power_background.visible = false;
    assert(adapter.readback());
    // The OEM attaches the finished root: the edit is already inside.
    link(scene.main, scene.main.children.size(), oem.point);
    assert(attached(&oem.point) && adapter.is_current() && adapter.readback());
    assert(adapter.release());
    assert((oem.point.children == std::vector<Node *>{&oem.all}));
    assert(oem.control.use == 1);
    // OFF hands the root back stock, byte for byte.
    oem.power.visible = true;
    oem.power_background.visible = true;
    remove(&scene.main, &oem.point);
    assert(oem.signature() == stock);
}

void refuses_a_lowered_or_other_display_root_before_taking_any_pin() {
    for (const unsigned theme_id : {0U, 2U, 3U, lowered_minimalist, 5U, 6U}) {
        Scene           scene;
        scene.display_theme = theme_id;
        OemRoot         oem;
        KanziPointScene adapter;
        const auto      stock = oem.signature();
        assert(!adapter.accepts(host(), oem.shared()));
        assert(!std::strcmp(adapter.discovery_failure(),
                            "Minimalist stock display is not the raised Minimalist"));
        assert(!adapter.adopt(host(), oem.shared()));
        assert(oem.signature() == stock && oem.control.use == 1);
        assert(!adapter.prepare(scene.compact()));
        assert(!adapter.set_attached(&oem.point, scene.compact().right.power, true));
        assert((oem.point.children == std::vector<Node *>{&oem.all}));
        // The same root is accepted once the stock display is the raised Minimalist.
        scene.display_theme = raised_minimalist;
        assert(adapter.accepts(host(), oem.shared()));
        assert(oem.signature() == stock);
    }
}

void refuses_a_foreign_or_attached_tree_as_the_oem_root() {
    {
        Scene           scene;
        OemRoot         oem;
        KanziPointScene adapter;
        oem.point.name  = "gauge";
        assert(!adapter.accepts(host(), oem.shared()));
        assert(oem.control.use == 1 && oem.all.pins == 1);
        oem.point.name = "point";
        assert(adapter.accepts(host(), oem.shared()));
    }
    {
        // The lowered tree has no power ring.
        Scene           scene;
        OemRoot         oem;
        KanziPointScene adapter;
        detach(oem.animation, oem.power_background);
        const auto stock = oem.signature();
        assert(!adapter.accepts(host(), oem.shared()));
        assert(!std::strcmp(adapter.discovery_failure(), "Minimalist missing stock node power_area"));
        assert(oem.signature() == stock && oem.control.use == 1);
        link(oem.animation, 1, oem.power_background);
    }
    {
        // A root the OEM already attached is not the synchronous build.
        Scene           scene;
        OemRoot         oem;
        KanziPointScene adapter;
        link(scene.main, scene.main.children.size(), oem.point);
        assert(!adapter.accepts(host(), oem.shared()));
        assert(oem.control.use == 1);
        remove(&scene.main, &oem.point);
    }
    {
        // A root with more than the stock "all" under #point is not fresh.
        Scene           scene;
        OemRoot         oem;
        KanziPointScene adapter;
        link(oem.point, 1, scene.compact_speed);
        assert(!adapter.accepts(host(), oem.shared()));
        assert(!std::strcmp(adapter.discovery_failure(), "Minimalist expected a fresh OEM root"));
        assert(oem.control.use == 1);
        remove(&oem.point, &scene.compact_speed);
    }
}

void keeps_the_live_scene_when_the_candidate_is_refused() {
    Scene           scene;
    KanziPointScene adapter;
    OemRoot         oem;
    assert(discovered(adapter));
    const auto compact = scene.compact();
    assert(adapter.prepare(compact));
    attach_right_block(adapter, scene, compact);
    assert(adapter.readback());
    oem.point.name = "other";
    assert(!adapter.accepts(host(), oem.shared()));
    // The refusal changed nothing of the applied scene.
    assert(adapter.is_current() && adapter.readback());
    assert((scene.point.children ==
            std::vector<Node *>{&scene.all, &scene.compact_power, &scene.compact_mode}));
    // A valid new root: the previous scene is handed back stock first.
    oem.point.name = "point";
    assert(adapter.accepts(host(), oem.shared()));
    assert(adapter.release());
    assert((scene.point.children == std::vector<Node *>{&scene.all}));
    assert(screen_pins_released());
    assert(adapter.adopt(host(), oem.shared()));
    apply_to_oem_root(adapter, scene, oem);
    assert(adapter.readback());
    assert(adapter.release());
    assert((oem.point.children == std::vector<Node *>{&oem.all}));
}

void oem_root_outlives_the_oem_reference_until_release() {
    Scene           scene;
    KanziPointScene adapter;
    OemRoot         oem;
    oem.discarded = true;
    assert(adapter.adopt(host(), oem.shared()));
    apply_to_oem_root(adapter, scene, oem);
    // The OEM attaches the root, then drops its own reference and the attachment.
    link(scene.main, scene.main.children.size(), oem.point);
    assert(--oem.control.use == 1);
    remove(&scene.main, &oem.point);
    assert(!attached(&oem.point) && adapter.is_current());
    // The pin keeps the root alive: OFF still restores it exactly.
    assert(adapter.release());
    assert((oem.point.children == std::vector<Node *>{&oem.all}));
    assert(oem.control.use == 0);
    assert(scene.compact_power.pins == 1 && scene.compact_mode.pins == 1);
}

void a_theme_read_that_raises_refuses_the_oem_root_without_pinning() {
    Scene           scene;
    scene.theme_raises = true;
    OemRoot         oem;
    KanziPointScene adapter;
    assert(!adapter.accepts(host(), oem.shared()));
    assert(!adapter.adopt(host(), oem.shared()));
    assert(oem.control.use == 1 && oem.all.pins == 1);
    assert(!adapter.is_current());
    scene.theme_raises = false;
    assert(adapter.adopt(host(), oem.shared()));
    assert(adapter.release());
    assert(oem.control.use == 1);
}

} // namespace

int main() {
    attaches_only_the_right_block_and_never_touches_the_stock_speed();
    refuses_to_mask_a_stock_speed_as_the_right_block();
    rejects_a_lowered_or_other_display_before_oem_replaces_the_root();
    a_raising_oem_theme_read_withdraws_without_changing_anything();
    revokes_the_compact_block_when_the_display_is_lowered_with_the_same_root();
    withdraws_when_the_oem_hides_the_stock_right_block();
    does_not_publish_with_a_third_branch_under_point();
    rejects_ambiguous_stock_branch_without_attaching_anything();
    rejects_a_speed_limit_with_the_wrong_type();
    lost_stock_speed_limit_alias_withdraws_live_readback();
    navigation_and_lost_alias_withdraw_live_readback();
    rolls_back_failed_attachment_after_the_root_is_replaced();
    retries_detaching_an_owned_branch_after_removal_erases_its_entry();
    leaves_a_prepared_branch_with_a_foreign_parent_alone();
    adopts_the_oem_root_before_its_first_frame();
    refuses_a_lowered_or_other_display_root_before_taking_any_pin();
    refuses_a_foreign_or_attached_tree_as_the_oem_root();
    keeps_the_live_scene_when_the_candidate_is_refused();
    oem_root_outlives_the_oem_reference_until_release();
    a_theme_read_that_raises_refuses_the_oem_root_without_pinning();
}
