#include "../src/kanzi_visibility.h"

#include <cassert>
#include <cstdio>
#include <cstring>
#include <string>

using namespace minimalist;

namespace {

// kanzi::AbstractPropertyTypeDescriptor::PropertyStorage and ValueSourceEntry
// as the OEM DWARF records them; the module reads these bytes through pread.
struct Entry {
    const void *source;
    const void *owner;
    uint32_t precedence;
    uint32_t padding;
};
struct Storage {
    uint32_t references;
    uint32_t padding;
    const void *descriptor;
    const void *flags;
    const Entry *first;
    const Entry *last;
    const Entry *capacity;
    const void *modifiers;
};

struct PropertyObject {
    int header;
};
struct Node {
    int tag;
    PropertyObject object;
};

struct Descriptor {
    virtual ~Descriptor() = default;
};
struct Boolean : Descriptor {};
struct Floating : Descriptor {};

constexpr int unmapped_below = 0x10000;

// visible_property stands for the static Node::VisibleProperty object: its
// first word is the property descriptor, which is what the module reads.
// One stock node with its Node.Visible storage and the OEM calls the module
// binds: setProperty writes the single local entry (precedence 3, no owner)
// at the front of the vector, removeLocalValue erases it, and both top and
// final value sources are the first entry.
struct Kanzi {
    Node node{7, {}};
    Boolean boolean;
    Floating floating;
    unsigned char bytes[8]{};
    Entry entries[8]{};
    unsigned count{};
    Storage storage{};
    bool storage_present{true};
    bool storage_unreadable{};
    bool modifiers{};
    bool refuse_remove{};
    unsigned writes{};
    unsigned removes{};
    unsigned closes{};
    int next_entry = 0;

    void add(uint32_t precedence, unsigned char value) {
        const auto index = static_cast<unsigned>(next_entry++);
        bytes[index]     = value;
        entries[count++] = {&bytes[index], precedence == 3 ? nullptr : &bytes[index], precedence, 0};
        relink();
    }

    void relink() {
        storage = {1, 0, &boolean, nullptr, entries, entries + count, entries + 8,
                   modifiers ? &bytes[0] : nullptr};
    }

    const void *final_source() const {
        return modifiers ? &bytes[7] : count ? entries[0].source : nullptr;
    }
};

Kanzi *active = nullptr;
const Descriptor *visible_property = nullptr;
int node_type, property_type, abstract_type, boolean_type;

// The fake address space: every in-process address is readable, low addresses
// are not.
ptrdiff_t pread(int, void *target, size_t bytes, int64_t address) {
    if (address < unmapped_below || !target) {
        return -1;
    }
    std::memcpy(target, reinterpret_cast<const void *>(address), bytes);
    return static_cast<ptrdiff_t>(bytes);
}

int open(const char *path, int flags) {
    assert(std::strcmp(path, "/proc/self/as") == 0 && flags == 0);
    return 7;
}

int close(int fd) {
    assert(fd == 7);
    ++active->closes;
    return 0;
}

const void *storage(const void *object, void *descriptor) {
    auto &k = *active;
    if (!k.storage_present || object != &k.node.object || descriptor != visible_property) {
        return nullptr;
    }
    return &k.storage;
}

const void *top(const void *object, void *descriptor) {
    return storage(object, descriptor) && active->count ? active->entries[0].source : nullptr;
}

const void *final_value(const void *object, void *descriptor) {
    if (!storage(object, descriptor)) {
        return nullptr;
    }
    active->bytes[7] = 1;
    return active->final_source();
}

void set_property(void *object, const void *type, bool value) {
    assert(object == &active->node.object && *static_cast<const Descriptor *const *>(type) ==
                                                     visible_property);
    auto &k = *active;
    ++k.writes;
    // setProperty acquires the storage before it writes the local entry.
    k.storage_present = true;
    if (k.count && k.entries[0].precedence == 3) {
        *const_cast<unsigned char *>(static_cast<const unsigned char *>(k.entries[0].source)) =
                value;
        k.relink();
        return;
    }
    assert(k.count < 8);
    for (auto index = static_cast<int>(k.count); index > 0; --index) {
        k.entries[index]     = k.entries[index - 1];
        k.entries[index].source = &k.bytes[index];
        k.bytes[index]       = k.bytes[index - 1];
    }
    k.entries[0] = {&k.bytes[0], nullptr, 3, 0};
    k.bytes[0]   = value;
    ++k.count;
    k.relink();
}

void remove_local(void *object, void *descriptor) {
    assert(object == &active->node.object && descriptor == visible_property);
    auto &k = *active;
    ++k.removes;
    if (k.refuse_remove || !k.count || k.entries[0].precedence != 3) {
        return;
    }
    for (unsigned index = 1; index < k.count; ++index) {
        k.entries[index - 1]     = k.entries[index];
        k.entries[index - 1].source = &k.bytes[index - 1];
        k.bytes[index - 1]       = k.bytes[index];
    }
    --k.count;
    k.relink();
}

void *cast(const void *object, const void *source, const void *destination, ptrdiff_t hint) {
    assert(hint == -1);
    if (source == &abstract_type && destination == &boolean_type) {
        return const_cast<Boolean *>(dynamic_cast<const Boolean *>(
                static_cast<const Descriptor *>(object)));
    }
    return nullptr;
}

bool upcast(const void *source, const void *destination, void **object) {
    if (source == &node_type && destination == &property_type && *object) {
        *object = &static_cast<Node *>(*object)->object;
        return true;
    }
    return false;
}

void *resolve(const char *library, const char *symbol) {
    struct Mapping {
        const char *library;
        const char *symbol;
        void *value;
    };
    const Mapping mappings[]{
            {"/lib64/libkzcore.so",
             "_ZNK5kanzi14PropertyObject19findPropertyStorageERNS_30AbstractPropertyTypeDescriptorE",
             reinterpret_cast<void *>(&storage)},
            {"/lib64/libkzcore.so",
             "_ZNK5kanzi14PropertyObject17getTopValueSourceERNS_30AbstractPropertyTypeDescriptorE",
             reinterpret_cast<void *>(&top)},
            {"/lib64/libkzcore.so",
             "_ZNK5kanzi14PropertyObject19getFinalValueSourceERNS_30AbstractPropertyTypeDescriptorE",
             reinterpret_cast<void *>(&final_value)},
            {"/lib64/libkzcoreui.so",
             "_ZN5kanzi14PropertyObject11setPropertyIbEEvRKNS_12PropertyTypeIT_vEENS4_6Traits13"
             "ParameterTypeE",
             reinterpret_cast<void *>(&set_property)},
            {"/lib64/libkzcore.so",
             "_ZN5kanzi14PropertyObject16removeLocalValueENS_20AbstractPropertyTypeE",
             reinterpret_cast<void *>(&remove_local)},
            {"/usr/lib64/libstdc++.so.6", "_ZNK10__cxxabiv117__class_type_info11__do_upcastEPKS0_PPv",
             reinterpret_cast<void *>(&upcast)},
            {"/usr/lib64/libstdc++.so.6", "__dynamic_cast", reinterpret_cast<void *>(&cast)},
            {"/lib64/libkzcoreui.so", "_ZN5kanzi4Node15VisiblePropertyE",
             reinterpret_cast<void *>(&visible_property)},
            {"/lib64/libkzcoreui.so", "_ZTIN5kanzi4NodeE", reinterpret_cast<void *>(&node_type)},
            {"/lib64/libkzcore.so", "_ZTIN5kanzi14PropertyObjectE",
             reinterpret_cast<void *>(&property_type)},
            {"/lib64/libkzcore.so", "_ZTIN5kanzi30AbstractPropertyTypeDescriptorE",
             reinterpret_cast<void *>(&abstract_type)},
            {"/lib64/libkzcoreui.so", "_ZTIN5kanzi22PropertyTypeDescriptorIbEE",
             reinterpret_cast<void *>(&boolean_type)},
            {"/lib64/libc.so.4", "pread", reinterpret_cast<void *>(&pread)},
            {"/lib64/libc.so.4", "close", reinterpret_cast<void *>(&close)},
            {"/lib64/libc.so.4", "open", reinterpret_cast<void *>(&open)},
    };
    for (const auto &mapping : mappings) {
        if (std::strcmp(library, mapping.library) == 0 && std::strcmp(symbol, mapping.symbol) == 0) {
            return mapping.value;
        }
    }
    return nullptr;
}

VbcHostV2 host() {
    VbcHostV2 host{};
    host.abi      = VBC_HOST_ABI_V2;
    host.size     = sizeof(host);
    host.resolve  = resolve;
    host.ui_ready = [] { return 1; };
    return host;
}

std::string address(const void *value) {
    char text[32];
    std::snprintf(text, sizeof(text), "%08llx",
                  static_cast<unsigned long long>(reinterpret_cast<uintptr_t>(value)) & 0xffffffffu);
    return text;
}

std::string describe(void *node) {
    char text[112];
    if (!KanziVisibility::describe(node, text, sizeof(text))) {
        return std::string("!") + (KanziVisibility::failure() ? KanziVisibility::failure() : "");
    }
    return text;
}

void binds_the_oem_local_slot_through_stock_calls() {
    Kanzi k;
    active          = &k;
    visible_property = &k.boolean;
    k.add(3, 1);
    k.add(2, 0);
    assert(KanziVisibility::open(host()));
    assert(KanziVisibility::open(host()));

    // The dump names the top source by precedence, owner and value.
    const std::string expected = "n=2 f=1 m=0 e0 p3 o0 v1 s" + address(&k.bytes[0]) + " e1 p2 o" +
                                 address(&k.bytes[1]) + " v0 s" + address(&k.bytes[1]);
    assert(describe(&k.node) == expected);

    VisibilitySource source;
    assert(KanziVisibility::set(source, &k.node, true));
    assert(KanziVisibility::failure() == nullptr && k.writes == 1);
    assert(k.count == 2 && k.entries[0].precedence == 3 && k.entries[0].owner == nullptr);
    assert(k.bytes[0] == 0 && k.final_source() == &k.bytes[0]);
    assert(describe(&k.node) == "n=2 f=0 m=0 e0 p3 o0 v0 s" + address(&k.bytes[0]) + " e1 p2 o" +
                                   address(&k.bytes[1]) + " v0 s" + address(&k.bytes[1]));
    assert(KanziVisibility::hidden(source, &k.node));
    assert(KanziVisibility::set(source, &k.node, false));
    assert(k.writes == 2 && k.removes == 0 && k.bytes[0] == 1 && k.bytes[1] == 0);
    assert(k.entries[0].precedence == 3 && k.entries[1].precedence == 2);
    assert(KanziVisibility::hidden(source, &k.node));
    assert(KanziVisibility::set(source, &k.node, false));
    assert(k.writes == 2);
}

void returns_a_node_without_a_local_value_through_remove_local_value() {
    Kanzi k;
    active          = &k;
    visible_property = &k.boolean;
    k.add(2, 1);
    VisibilitySource source;
    assert(KanziVisibility::set(source, &k.node, true));
    assert(k.writes == 1 && k.count == 2 && k.final_source() == &k.bytes[0]);
    k.refuse_remove = true;
    assert(!KanziVisibility::set(source, &k.node, false));
    assert(std::strcmp(KanziVisibility::failure(), "stock visibility override could not be removed") == 0);
    assert(std::strcmp(visibility_source_failure(), "stock local value restoration unconfirmed") == 0);
    assert(KanziVisibility::hidden(source, &k.node));
    k.refuse_remove = false;
    assert(KanziVisibility::set(source, &k.node, false));
    assert(k.removes == 2 && k.count == 1 && k.entries[0].precedence == 2);
    assert(k.final_source() == &k.bytes[0] && k.bytes[0] == 1);
    assert(KanziVisibility::hidden(source, &k.node));
}

void names_the_step_that_refused() {
    Kanzi k;
    active          = &k;
    visible_property = &k.boolean;
    k.add(3, 1);
    VisibilitySource source;
    assert(!KanziVisibility::set(source, nullptr, true));
    assert(std::strcmp(KanziVisibility::failure(), "stock node handle absent") == 0);
    visible_property = &k.floating;
    assert(!KanziVisibility::set(source, &k.node, true));
    assert(std::strcmp(KanziVisibility::failure(), "stock VisibleProperty is not boolean") == 0);
    assert(k.writes == 0);
    visible_property = &k.boolean;
    k.modifiers = true;
    k.relink();
    assert(describe(&k.node) == "n=1 f=1 m=1 e0 p3 o0 v1 s" + address(&k.bytes[0]));
    assert(!KanziVisibility::set(source, &k.node, true));
    assert(std::strcmp(KanziVisibility::failure(), "stock visibility override was not accepted") == 0);
    assert(k.writes == 2 && k.bytes[0] == 1);
    k.modifiers = false;
    k.relink();
    k.storage_unreadable = true;
    k.storage.first      = reinterpret_cast<const Entry *>(0x20);
    assert(describe(&k.node) == "!stock value-source storage unreadable");
    assert(!KanziVisibility::set(source, &k.node, true));
    assert(std::strcmp(KanziVisibility::failure(), "stock visibility override was not accepted") == 0);
    assert(std::strcmp(visibility_source_failure(), "stock value-source storage unreadable") == 0);
    assert(k.writes == 2);
    // A node whose Visible was never set has no storage: the lease creates it
    // through setProperty and returns it through removeLocalValue.
    Kanzi fresh;
    active           = &fresh;
    visible_property = &fresh.boolean;
    fresh.storage_present = false;
    VisibilitySource untouched;
    assert(describe(&fresh.node) == "n=0 f=1 m=0");
    assert(KanziVisibility::set(untouched, &fresh.node, true));
    assert(fresh.writes == 1 && fresh.count == 1 && fresh.final_source() == &fresh.bytes[0]);
    assert(KanziVisibility::hidden(untouched, &fresh.node));
    assert(KanziVisibility::set(untouched, &fresh.node, false));
    assert(fresh.removes == 1 && fresh.count == 0 && fresh.final_source() == nullptr);
    assert(KanziVisibility::hidden(untouched, &fresh.node));

    KanziVisibility::close();
    assert(fresh.closes == 1);
    assert(!KanziVisibility::set(source, &k.node, true));
    assert(std::strcmp(KanziVisibility::failure(), "visibility memory view unavailable") == 0);
    assert(!KanziVisibility::hidden(source, &k.node));
    assert(describe(&k.node) == "!visibility memory view unavailable");
    char text[2];
    assert(!KanziVisibility::describe(&k.node, text, 1));
}
} // namespace

int main() {
    binds_the_oem_local_slot_through_stock_calls();
    returns_a_node_without_a_local_value_through_remove_local_value();
    names_the_step_that_refused();
}
