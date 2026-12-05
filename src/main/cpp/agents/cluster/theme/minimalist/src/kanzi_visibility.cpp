#include "kanzi_visibility.h"

#include <stddef.h>
#include <stdint.h>

namespace minimalist {
namespace {
constexpr char core[] = "/lib64/libkzcore.so";
constexpr char ui[] = "/lib64/libkzcoreui.so";
constexpr char gnu[] = "/usr/lib64/libstdc++.so.6";
constexpr char libc[] = "/lib64/libc.so.4";
constexpr unsigned described = 4;

// kanzi::AbstractPropertyTypeDescriptor::PropertyStorage and
// ValueSourceEntry layouts, as read from the OEM DWARF.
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

struct Methods {
    VisibilitySourceOps operations;
    const void *(*storage)(const void *, void *);
    const void *(*top)(const void *, void *);
    const void *(*final_value)(const void *, void *);
    void (*set_property)(void *, const void *, bool);
    void (*remove_local)(void *, const void *);
    bool (*upcast)(const void *, const void *, void **);
    void *(*cast)(const void *, const void *, const void *, ptrdiff_t);
    ptrdiff_t (*pread)(int, void *, size_t, int64_t);
    int (*close)(int);
    void *const *visible;
    const void *node_type;
    const void *property_type;
    const void *abstract_type;
    const void *boolean_type;
};

Methods methods{};
int memory = -1;
const char *failure_ = nullptr;

bool read_memory(const void *source, void *target, size_t bytes) {
    const auto address = reinterpret_cast<uintptr_t>(source);
    return memory >= 0 && address && address <= INT64_MAX &&
           methods.pread(memory, target, bytes, static_cast<int64_t>(address)) ==
                   static_cast<ptrdiff_t>(bytes);
}

// Copies the value-source stack, top first. Kanzi sorts entries by descending
// precedence and getTopValueSource returns the first one.
int stack(const void *object, void *descriptor, VisibilitySourceEntry *entries,
          unsigned capacity) {
    const auto *raw = methods.storage(object, descriptor);
    if (!raw) {
        return 0;
    }
    Storage storage{};
    if (!read_memory(raw, &storage, sizeof(storage)) || storage.descriptor != descriptor) {
        return -1;
    }
    const auto first = reinterpret_cast<uintptr_t>(storage.first);
    const auto last = reinterpret_cast<uintptr_t>(storage.last);
    const auto capacity_end = reinterpret_cast<uintptr_t>(storage.capacity);
    if (last < first || capacity_end < last || capacity_end - first > 4096 * sizeof(Entry) ||
        first % alignof(Entry) || (last - first) % sizeof(Entry) ||
        (capacity_end - first) % sizeof(Entry)) {
        return -1;
    }
    const void *top = methods.top(object, descriptor);
    unsigned count = 0;
    unsigned locals = 0;
    for (auto address = first; address < last; address += sizeof(Entry)) {
        Entry entry{};
        if (!read_memory(reinterpret_cast<const void *>(address), &entry, sizeof(entry)) ||
            entry.precedence > 3 || (address == first && entry.source != top)) {
            return -1;
        }
        locals += entry.precedence == 3;
        VisibilitySourceEntry copy{entry.source, entry.owner, entry.precedence, 0xff};
        if (entry.source && !read_memory(entry.source, &copy.value, 1)) {
            copy.value = 0xff;
        }
        if (count < capacity) {
            entries[count] = copy;
        }
        ++count;
    }
    // One local slot exists at most, and an empty vector has no top source.
    if (locals > 1 || (first == last && top)) {
        return -1;
    }
    return static_cast<int>(count);
}

int read(const void *object, void *descriptor, unsigned char *value) {
    const void *source = methods.final_value(object, descriptor);
    if (!source) {
        // Node.Visible is true by default when the node has no value source.
        *value = 1;
        return 0;
    }
    return read_memory(source, value, sizeof(*value)) && *value <= 1 ? 0 : -1;
}

void write(void *object, void *, unsigned char value) {
    methods.set_property(object, methods.visible, value != 0);
}

void erase(void *object, void *descriptor) {
    methods.remove_local(object, descriptor);
}

// Returns the PropertyObject view of a stock node and its Node.Visible
// descriptor, or null after naming the failed step.
void *property_object(void *node, void **descriptor) noexcept {
    failure_ = nullptr;
    if (memory < 0) {
        failure_ = "visibility memory view unavailable";
        return nullptr;
    }
    if (!node) {
        failure_ = "stock node handle absent";
        return nullptr;
    }
    if (!*methods.visible) {
        failure_ = "stock VisibleProperty descriptor absent";
        return nullptr;
    }
    if (!methods.cast(*methods.visible, methods.abstract_type, methods.boolean_type, -1)) {
        failure_ = "stock VisibleProperty is not boolean";
        return nullptr;
    }
    void *object = node;
    if (!methods.upcast(methods.node_type, methods.property_type, &object) || !object) {
        failure_ = "stock node is not a PropertyObject";
        return nullptr;
    }
    *descriptor = *methods.visible;
    return object;
}

struct Text {
    char *cursor;
    char *end;
};

void put(Text &text, char c) {
    if (text.cursor < text.end) {
        *text.cursor++ = c;
    }
}

void put(Text &text, const char *value) {
    while (*value) {
        put(text, *value++);
    }
}

void put_number(Text &text, unsigned value) {
    char digits[10];
    unsigned count = 0;
    do {
        digits[count++] = static_cast<char>('0' + value % 10);
        value /= 10;
    } while (value);
    while (count) {
        put(text, digits[--count]);
    }
}

void put_address(Text &text, const void *address) {
    static const char digits[] = "0123456789abcdef";
    const auto value = reinterpret_cast<uintptr_t>(address);
    if (!value) {
        put(text, '0');
        return;
    }
    for (int shift = 28; shift >= 0; shift -= 4) {
        put(text, digits[(value >> shift) & 0xf]);
    }
}

void put_value(Text &text, unsigned char value) {
    put(text, value <= 1 ? static_cast<char>('0' + value) : '?');
}
} // namespace

bool KanziVisibility::open(const VbcHostV2 &host) noexcept {
    if (memory >= 0) {
        return true;
    }
    Methods api{};
    const auto resolve = host.resolve;
#define RESOLVE(field, library, symbol) \
    api.field = reinterpret_cast<decltype(api.field)>(resolve(library, symbol)); \
    if (!api.field) return false;
    RESOLVE(storage, core, "_ZNK5kanzi14PropertyObject19findPropertyStorageERNS_30AbstractPropertyTypeDescriptorE");
    RESOLVE(top, core, "_ZNK5kanzi14PropertyObject17getTopValueSourceERNS_30AbstractPropertyTypeDescriptorE");
    RESOLVE(final_value, core, "_ZNK5kanzi14PropertyObject19getFinalValueSourceERNS_30AbstractPropertyTypeDescriptorE");
    // Kanzi rejects addPropertyValueSource with the local precedence, and no
    // lower precedence shadows the OEM local value, so the stock local slot is
    // leased through the same two calls the OEM itself uses.
    RESOLVE(set_property, ui,
            "_ZN5kanzi14PropertyObject11setPropertyIbEEvRKNS_12PropertyTypeIT_vEENS4_6Traits13"
            "ParameterTypeE");
    RESOLVE(remove_local, core, "_ZN5kanzi14PropertyObject16removeLocalValueENS_20AbstractPropertyTypeE");
    RESOLVE(upcast, gnu, "_ZNK10__cxxabiv117__class_type_info11__do_upcastEPKS0_PPv");
    RESOLVE(cast, gnu, "__dynamic_cast");
    RESOLVE(visible, ui, "_ZN5kanzi4Node15VisiblePropertyE");
    RESOLVE(node_type, ui, "_ZTIN5kanzi4NodeE");
    RESOLVE(property_type, core, "_ZTIN5kanzi14PropertyObjectE");
    RESOLVE(abstract_type, core, "_ZTIN5kanzi30AbstractPropertyTypeDescriptorE");
    RESOLVE(boolean_type, ui, "_ZTIN5kanzi22PropertyTypeDescriptorIbEE");
    RESOLVE(pread, libc, "pread");
    RESOLVE(close, libc, "close");
#undef RESOLVE
    auto open_memory = reinterpret_cast<int (*)(const char *, int, ...)>(resolve(libc, "open"));
    if (!open_memory) {
        return false;
    }
    const int fd = open_memory("/proc/self/as", 0);
    if (fd < 0) {
        return false;
    }
    api.operations.stack = stack;
    api.operations.read = read;
    api.operations.write = write;
    api.operations.erase = erase;
    methods = api;
    memory = fd;
    return true;
}

bool KanziVisibility::set(VisibilitySource &source, void *node, bool hidden) noexcept {
    void *descriptor = nullptr;
    void *object = property_object(node, &descriptor);
    if (!object) {
        return false;
    }
    unsigned char observed{};
    if (hidden && read(object, descriptor, &observed) != 0) {
        failure_ = "stock visible value is unreadable";
        return false;
    }
    if (!source.set(methods.operations, object, descriptor, hidden)) {
        failure_ = hidden ? "stock visibility override was not accepted"
                          : "stock visibility override could not be removed";
        return false;
    }
    return true;
}

bool KanziVisibility::hidden(VisibilitySource &source, void *node) noexcept {
    void *descriptor = nullptr;
    void *object = property_object(node, &descriptor);
    return object && source.hidden(methods.operations, object, descriptor);
}

bool KanziVisibility::describe(void *node, char *text, unsigned capacity) noexcept {
    if (!text || capacity < 2) {
        return false;
    }
    text[0] = '\0';
    try {
        void *descriptor = nullptr;
        void *object = property_object(node, &descriptor);
        if (!object) {
            return false;
        }
        VisibilitySourceEntry entries[described];
        const int count = stack(object, descriptor, entries, described);
        if (count < 0) {
            failure_ = "stock value-source storage unreadable";
            return false;
        }
        const auto *raw = static_cast<const Storage *>(methods.storage(object, descriptor));
        Storage storage{};
        const bool modifiers = raw && read_memory(raw, &storage, sizeof(storage)) &&
                               storage.descriptor == descriptor && storage.modifiers;
        unsigned char final = 2;
        if (read(object, descriptor, &final) != 0) {
            final = 2;
        }
        Text out{text, text + capacity - 1};
        put(out, "n=");
        put_number(out, static_cast<unsigned>(count));
        put(out, " f=");
        put_value(out, final);
        put(out, " m=");
        put(out, modifiers ? '1' : '0');
        for (unsigned index = 0; index < described && index < static_cast<unsigned>(count);
             ++index) {
            const auto &entry = entries[index];
            put(out, " e");
            put_number(out, index);
            put(out, " p");
            put_number(out, entry.precedence);
            put(out, " o");
            put_address(out, entry.owner);
            put(out, " v");
            put_value(out, entry.value);
            put(out, " s");
            put_address(out, entry.source);
        }
        *out.cursor = '\0';
        return true;
    } catch (...) {
        failure_ = "stock value-source storage raised an exception";
        return false;
    }
}

const char *KanziVisibility::failure() noexcept {
    return failure_;
}

void KanziVisibility::close() noexcept {
    if (memory >= 0) {
        methods.close(memory);
        memory = -1;
    }
}
} // namespace minimalist
