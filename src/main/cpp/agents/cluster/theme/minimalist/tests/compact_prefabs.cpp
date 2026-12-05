#include <array>
#include <cassert>
#include <cstring>
#include <cstdlib>
#include <string_view>
#include <type_traits>

#include "../src/compact_prefabs.h"
#include "../src/private_kzb.h"

using minimalist::CompactPrefabs;
using minimalist::NativeShared;
using minimalist::NativeSharedResult;
using minimalist::NativeStringView;

static_assert(std::is_trivially_destructible_v<CompactPrefabs>);

namespace {
enum class Failure {
    none,
    add,
    remove,
    second_acquire,
    second_attached
};

struct Fixture {
    Failure                 failure            = Failure::none;
    bool                    ready              = true;
    bool                    equivalent_manager = true;
    unsigned char           bytes              = 0x10;
    void                   *registered         = nullptr;
    unsigned                created            = 0;
    unsigned                removed            = 0;
    unsigned                destroyed          = 0;
    unsigned                acquired           = 0;
    unsigned                instantiated       = 0;
    // One template and one instantiated node per detached branch.
    std::array<unsigned, 2 * minimalist::compact_branches> owned{};
} fixture;

int screen, domain, manager, other_manager, memory, directory, source, foreign, metaclass;
int node_type, empty_type;
std::array<int, 2 * minimalist::compact_branches> objects{}, owners{};

constexpr const char *paths[] = {
        "kzb://voboost_min_point/Prefabs/point/point/all/power",
        "kzb://voboost_min_point/Prefabs/point/point/all/powerMode",
};
static_assert(std::size(paths) == minimalist::compact_branches);

const void *application_domain() {
    return &domain;
}

const void *object_domain(const void *object) {
    assert(object == &screen);
    return &domain;
}

void *domain_manager(const void *value) {
    assert(value == &domain);
    return fixture.equivalent_manager ? &manager : &other_manager;
}

const void *memory_manager(const void *value) {
    assert(value == &manager || value == &other_manager);
    return &memory;
}

void *find_directory(const void *value, NativeStringView name) {
    assert(value == &manager || value == &other_manager);
    assert(std::string_view(name.data, name.size) == "voboost_min_point");
    return fixture.registered;
}

int create_directory(const void *value, const unsigned char *bytes, uint32_t length, void **output,
                     void **borrowed_source) {
    assert(value == &memory && length == 1 && *bytes == 0x20);
    assert(fixture.registered == nullptr);
    ++fixture.created;
    *output          = &directory;
    *borrowed_source = &source;
    return 0;
}

const char *directory_name(const void *value) {
    assert(value == &directory);
    return "voboost_min_point";
}

void add_directory(void *value, void *input) {
    assert(value == &manager && input == &directory && !fixture.registered);
    fixture.registered = input;
    if (fixture.failure == Failure::add || fixture.failure == Failure::remove) {
        throw 1;
    }
}

void remove_directory(void *value, void *input) {
    assert(value == &manager && input == &directory && fixture.registered == input);
    ++fixture.removed;
    if (fixture.failure == Failure::remove) {
        throw 1;
    }
    fixture.registered = nullptr;
}

int destroy_directory(void *value) {
    assert(value == &directory && fixture.registered != value);
    ++fixture.destroyed;
    return 0;
}

NativeSharedResult acquire(void *value, NativeStringView path) {
    assert(value == &manager && fixture.registered == &directory);
    const unsigned index = fixture.acquired++ % minimalist::compact_branches;
    assert(std::string_view(path.data, path.size) == paths[index]);
    if (fixture.failure == Failure::second_acquire && index == 1) {
        throw 1;
    }
    ++fixture.owned[index];
    return {{&objects[index], &owners[index]}};
}

const void *template_type(const void *object) {
    for (unsigned i = 0; i < minimalist::compact_branches; ++i) {
        if (object == &objects[i])
            return &metaclass;
    }
    assert(false);
    return nullptr;
}

const void *empty_metaclass() {
    return &metaclass;
}

NativeSharedResult instantiate(void *value, const NativeShared *root) {
    const unsigned index = fixture.instantiated++ % minimalist::compact_branches;
    assert(value == &objects[index] && fixture.owned[index] == 1);
    assert(!root->node && !root->owner);
    ++fixture.owned[index + minimalist::compact_branches];
    const unsigned node = index + minimalist::compact_branches;
    return {{&objects[node], &owners[node]}};
}

const void *parent(const void *) {
    return nullptr;
}

bool attached(const void *value) {
    return fixture.failure == Failure::second_attached && value == &objects[3];
}

bool named(const void *value, NativeStringView name) {
    const char *expected[] = {"power", "powerMode"};
    static_assert(std::size(expected) == minimalist::compact_branches);
    for (unsigned i = 0; i < minimalist::compact_branches; ++i) {
        if (value == &objects[i + minimalist::compact_branches]) {
            return std::string_view(name.data, name.size) == expected[i];
        }
    }
    return false;
}

void *cast(const void *value, const void *from, const void *to, ptrdiff_t) {
    assert(from == &node_type && to == &empty_type);
    return const_cast<void *>(value);
}

void release(void *owner) {
    for (unsigned i = 0; i < fixture.owned.size(); ++i) {
        if (owner != &owners[i])
            continue;
        assert(fixture.owned[i] == 1);
        --fixture.owned[i];
        return;
    }
    assert(false);
}

int ui_ready() {
    return fixture.ready ? 1 : 0;
}

unsigned opens, closes;
unsigned char stock_buffer;

int open_stock(const char *path, int flags, ...) {
    assert(std::strcmp(path, "/usr/share/theme/3/point_normal_drop.kzb") == 0);
    assert(flags == 0);
    ++opens;
    return 4;
}
int64_t seek_stock(int fd, int64_t distance, int origin) {
    assert(fd == 4 && distance == 0 && (origin == 0 || origin == 2));
    return origin == 2 ? 1 : 0;
}
ptrdiff_t read_stock(int fd, void *value, size_t size) {
    assert(fd == 4 && size == 1);
    *static_cast<unsigned char *>(value) = fixture.bytes;
    return 1;
}
int close_stock(int fd) {
    assert(fd == 4);
    ++closes;
    return 0;
}
void *allocate_stock(size_t size) {
    assert(size == 1);
    return &stock_buffer;
}
void free_stock(void *value) {
    assert(value == &stock_buffer);
}

void *resolve(const char *, const char *symbol) {
#define MAP(name, fn)                                                                              \
    if (std::strcmp(symbol, name) == 0)                                                            \
    return reinterpret_cast<void *>(fn)
    MAP("open", &open_stock);
    MAP("lseek", &seek_stock);
    MAP("read", &read_stock);
    MAP("close", &close_stock);
    MAP("malloc", &allocate_stock);
    MAP("free", &free_stock);
    MAP("_Z20getApplicationDomainv", &application_domain);
    MAP("_ZNK5kanzi6Object9getDomainEv", &object_domain);
    MAP("_ZNK5kanzi6Domain18getResourceManagerEv", &domain_manager);
    MAP("_ZNK5kanzi15ResourceManager16getMemoryManagerEv", &memory_manager);
    MAP("_ZNK5kanzi15ResourceManager12getDirectoryEN5boost17basic_string_viewIcSt11char_"
        "traitsIcEEE",
        &find_directory);
    MAP("_Z34kzuBinaryDirectoryCreateFromMemoryPK16KzcMemoryManagerPKhjPP18KzuBinaryDirectory"
        "PP15KzuBinarySource",
        &create_directory);
    MAP("_Z25kzuBinaryDirectoryGetNamePK18KzuBinaryDirectory", &directory_name);
    MAP("_ZN5kanzi15ResourceManager12addDirectoryEP18KzuBinaryDirectory", &add_directory);
    MAP("_ZN5kanzi15ResourceManager15removeDirectoryEP18KzuBinaryDirectory", &remove_directory);
    MAP("_Z24kzuBinaryDirectoryDeleteP18KzuBinaryDirectory", &destroy_directory);
    MAP("_ZN5kanzi15ResourceManager15acquireResourceINS_18PrefabTemplateNodeEEESt10shared_ptrIT_E"
        "N5boost17basic_string_viewIcSt11char_traitsIcEEE",
        &acquire);
    MAP("_Z34kzuPrefabTemplateNodeGetObjectTypePKN5kanzi18PrefabTemplateNodeE", &template_type);
    MAP("_ZN5kanzi11EmptyNode2D18getStaticMetaclassEv", &empty_metaclass);
    MAP("_Z32kzuPrefabTemplateNodeInstantiatePN5kanzi18PrefabTemplateNodeESt10shared_ptrINS_"
        "4NodeEE",
        &instantiate);
    MAP("_ZNK5kanzi4Node9getParentEv", &parent);
    MAP("_ZNK5kanzi4Node10isAttachedEv", &attached);
    MAP("_ZNK5kanzi4Node7isNamedEN5boost17basic_string_viewIcSt11char_traitsIcEEE", &named);
    MAP("_ZTIN5kanzi4NodeE", &node_type);
    MAP("_ZTIN5kanzi11EmptyNode2DE", &empty_type);
    MAP("__dynamic_cast", &cast);
    MAP("_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv", &release);
#undef MAP
    return nullptr;
}

VbcHostV2 host() {
    VbcHostV2 result{};
    result.abi      = VBC_HOST_ABI_V2;
    result.size     = sizeof(result);
    result.resolve  = &resolve;
    result.ui_ready = &ui_ready;
    return result;
}

void assert_references_released(const CompactPrefabs &prefabs) {
    const std::array<unsigned, 2 * minimalist::compact_branches> none{};
    assert(fixture.owned == none);
    assert(!prefabs.nodes().right.power.node && !prefabs.nodes().right.drive_mode.node);
}

// The lowered speed branch stays in the private KZB and is never acquired: the
// raised Minimalist keeps its stock speed and Gauge keeps the speed ring.
void never_acquires_or_instantiates_a_speed_branch() {
    fixture         = {};
    CompactPrefabs prefabs;
    assert(prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(fixture.acquired == minimalist::compact_branches &&
           fixture.instantiated == minimalist::compact_branches);
    for (unsigned index = 0; index < minimalist::compact_branches; ++index) {
        assert(fixture.owned[index] == 1 &&
               fixture.owned[index + minimalist::compact_branches] == 1);
    }
    assert(prefabs.release());
    assert_references_released(prefabs);
}

void prepares_detached_nodes_and_reuses_the_owned_registration() {
    fixture = {};
    CompactPrefabs prefabs;
    assert(prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(prefabs.nodes().right.power.node == &objects[2]);
    assert(prefabs.nodes().right.drive_mode.node == &objects[3]);
    assert(prefabs.retains(&fixture.bytes));
    assert(fixture.registered == &directory);
    fixture.ready = false;
    assert(!prefabs.release());
    assert(prefabs.nodes().right.power.node == &objects[2]);
    fixture.ready   = true;
    fixture.failure = Failure::second_attached;
    assert(!prefabs.release());
    assert(prefabs.nodes().right.drive_mode.node == &objects[3]);
    fixture.failure = Failure::none;
    assert(prefabs.release());
    assert_references_released(prefabs);
    assert(prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(prefabs.release());
    assert(fixture.created == 1 && fixture.removed == 0 && fixture.destroyed == 0);
    assert_references_released(prefabs);
    fixture.equivalent_manager = false;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(fixture.acquired == 2 * minimalist::compact_branches);
}

void never_touches_unavailable_ui_stock_namespace_or_a_rejected_asset() {
    fixture = {};
    CompactPrefabs prefabs;
    fixture.ready = false;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    fixture.ready      = true;
    fixture.registered = &foreign;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(fixture.registered == &foreign && fixture.bytes == 0x10);
    fixture.registered = nullptr;
    fixture.bytes      = 0;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(fixture.created == 0 && fixture.removed == 0 && fixture.destroyed == 0);
}

void registration_error_after_insertion_removes_before_destroying() {
    fixture         = {};
    fixture.failure = Failure::add;
    CompactPrefabs prefabs;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(!fixture.registered && !prefabs.retains(&fixture.bytes));
    assert(fixture.created == 1 && fixture.removed == 1 && fixture.destroyed == 1);
    assert(fixture.acquired == 0);
    assert_references_released(prefabs);
}

void uncertain_rollback_pins_the_bytes_and_disables_retries() {
    fixture         = {};
    fixture.failure = Failure::remove;
    CompactPrefabs prefabs;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(prefabs.retains(&fixture.bytes));
    assert(fixture.registered == &directory && fixture.destroyed == 0);
    fixture.failure = Failure::none;
    assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
    assert(fixture.created == 1 && fixture.acquired == 0);
    assert_references_released(prefabs);
}

void incomplete_node_preparation_releases_references_but_pins_resource_data() {
    for (auto error : {Failure::second_acquire, Failure::second_attached}) {
        fixture         = {};
        fixture.failure = error;
        CompactPrefabs prefabs;
        assert(!prefabs.prepare(host(), &screen, &fixture.bytes, sizeof(fixture.bytes)));
        assert(prefabs.retains(&fixture.bytes));
        assert(fixture.created == 1 && fixture.removed == 0 && fixture.destroyed == 0);
        assert_references_released(prefabs);
    }
}
} // namespace

// Tested separately with the actual OEM KZB. This fixture controls the validation boundary.
bool minimalist::prepare_private_kzb(unsigned char *bytes, size_t size) {
    if (size != 1 || !bytes || *bytes != 0x10)
        return false;
    *bytes = 0x20;
    return true;
}

int main() {
    fixture = {};
    CompactPrefabs from_stock;
    assert(from_stock.prepare_stock(host(), &screen));
    assert(from_stock.retains(&stock_buffer));
    assert(from_stock.release());
    assert(from_stock.prepare_stock(host(), &screen));
    assert(opens == 1 && closes == 1 && fixture.created == 1);
    assert(from_stock.release());
    never_acquires_or_instantiates_a_speed_branch();
    prepares_detached_nodes_and_reuses_the_owned_registration();
    never_touches_unavailable_ui_stock_namespace_or_a_rejected_asset();
    registration_error_after_insertion_removes_before_destroying();
    uncertain_rollback_pins_the_bytes_and_disables_retries();
    incomplete_node_preparation_releases_references_but_pins_resource_data();
}
