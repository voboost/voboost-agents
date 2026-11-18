#include "backend.h"
#if defined(VOBOOST_QNX_BARE_LINK) || defined(__QNXNTO__)
#include "exception_forward.h"
#endif
#include "layout.h"
#include "ui_probe_oem.h"
#include "voboost_pw_storage_host_v1.h"
#include <stddef.h>
#include <stdint.h>
#ifdef VOBOOST_QNX_BARE_LINK
/* LP64 QNX libc ABI; this TU remains freestanding but uses original libc and
 * GNU exception runtime. O_RDONLY is the zero access mode, no creation flags. */
extern "C" int  open(const char *, int, ...);
extern "C" long pread(int, void *, size_t, long);
extern "C" int  close(int);
#else
#include <fcntl.h>
#include <unistd.h>
#endif
namespace {
const VbcPwStorageHostV1 *layout_host;
VbcPwResolve lookup_host;
int layout_query(void *, const char *type, const char *path, VbcPwLayoutField *out) {
    VbcPwStorageFieldV1 field = {};
    if (!layout_host || layout_host->query(type, path, &field) != 0) {
        return -1;
    }
    *out = {field.kind, field.bytes, field.offset};
    return 0;
}
struct View {
    const char *text;
    size_t length;
};
struct Shared {
    void *object;
    void *owner;
    ~Shared() {
    }
};
// Persistent ownership is released only by drop(); unlike an OEM return value,
// its storage must not register process-exit C++ destruction.
struct StoredShared {
    void *object;
    void *owner;
};
static_assert(__is_trivially_destructible(StoredShared),
              "Persistent pin must not register destruction");
using Screen   = Shared (*)();
using Lookup   = Shared (*)(void *, View);
using Release  = void (*)(void *);
using Attached = bool (*)(const void *);
using Find     = void *(*)(View);
using Cast     = void *(*)(const void *, const void *, const void *, ptrdiff_t);
using Upcast   = bool (*)(const void *, const void *, void **);
using Storage  = void *(*)(const void *, void *);
Screen screen;
Lookup lookup;
Release release;
Attached attached;
Find find;
Cast cast;
Storage storage;
void        *abstract_type;
void        *boolean_type;
void        *integer_type;
Upcast upcast;
void        *node_type;
void        *property_type;
void       **visible_type;
VbcPwMaskApi api;
int (*ui)();
StoredShared pinned = {nullptr, nullptr};
constexpr size_t max_leaves = 3;
StoredShared pinned_leaves[max_leaves] = {};
VbcPwMask mask = {};
size_t leaf_count;
// The original light application resolves ./RootPage/light from Screen.
constexpr const char *icon_path = "./RootPage/light/Top/Top-L1/SoundEnable";
bool prepared;
bool poisoned;
const char *backend_reason = "PW visual owner awaiting original UI frame";
bool mutation_inflight;
int end_mask() {
    mutation_inflight = true;
    const int result = leaf_count ? vbc_pw_mask_end(&mask) : 0;
    mutation_inflight = false;
    return result;
}
/* OEM GNU shared_ptr release is noexcept. These guards retain the nontrivial
 * OEM return ABI and release intermediate roots/nodes if lookup/attach throws. */
struct OwnerGuard {
    Shared value;
    explicit OwnerGuard(const Shared &item) : value{item.object, item.owner} {
    }
    ~OwnerGuard() {
        if (value.owner) {
            release(value.owner);
        }
    }
    void dismiss() {
        value.object = value.owner = nullptr;
    }
};
int memory_fd = -1;
#ifdef VBC_PW_HOST_TEST
int (*test_reader)(const void *, void *, uint32_t);
#endif
bool read_memory(const void *from, void *to, uint32_t bytes) {
#ifdef VBC_PW_HOST_TEST
    if (test_reader) {
        return test_reader(from, to, bytes) == 0;
    }
#endif
    if (memory_fd < 0) {
        return false;
    }
    return pread(memory_fd, to, bytes, (long)(uintptr_t)from) == (long)bytes;
}
/* The immutable layout receipt is admitted before any OEM call in prepare.
* These live checks independently validate the current storage instance. */
struct Entry {
    void    *source;
    void    *cookie;
    uint32_t priority;
    uint32_t padding;
};
struct StoragePrefix {
    uint32_t references;
    uint32_t padding;
    void    *descriptor;
    void    *reserved;
    Entry   *first;
    Entry   *last;
    Entry   *capacity;
};
int contains(const void *object, void *descriptor, const void *source, const void *cookie) {
    void *raw = storage(object, descriptor);
    if (!raw) {
        return 0;
    }
    StoragePrefix snapshot;
    if (!read_memory(raw, &snapshot, sizeof(snapshot))) {
        return -1;
    }
    const StoragePrefix *s = &snapshot;
    uintptr_t first = (uintptr_t)s->first, last = (uintptr_t)s->last, cap = (uintptr_t)s->capacity;
    if (s->descriptor != descriptor || last < first || cap < last ||
        cap - first > 4096 * sizeof(Entry) || (last - first) % sizeof(Entry) ||
        (cap - first) % sizeof(Entry)) {
        return -1;
    }
    if (first == last) {
        return 0;
    }
    if (first % alignof(Entry)) {
        return -1;
    }
    Entry entry;
    if (!read_memory(s->first, &entry, sizeof(entry)) ||
        entry.source != api.top(object, descriptor)) {
        return -1;
    }
    for (uintptr_t address = first; address < last; address += sizeof(Entry)) {
        if (!read_memory((const void *)address, &entry, sizeof(entry)) || entry.priority > 3) {
            return -1;
        }
        if (entry.source == source && entry.cookie == cookie) {
            return 1;
        }
    }
    return 0;
}
void drop() {
    if (pinned.owner) {
        release(pinned.owner);
    }
    pinned.object = pinned.owner = nullptr;
    for (size_t index = 0; index < max_leaves; ++index) {
        if (pinned_leaves[index].owner) {
            release(pinned_leaves[index].owner);
        }
        pinned_leaves[index] = {};
    }
    mask = {};
    leaf_count = 0;
}
struct Leaves {
    VbcPwUiNodes nodes = {};
    ~Leaves() {
        for (size_t index = 0; index < nodes.count; ++index) {
            if (nodes.values[index].owner) {
                release(nodes.values[index].owner);
            }
        }
    }
};
int reset_mask() {
    if (end_mask() < 0) {
        return -2;
    }
    drop();
    return 0;
}
int apply_mask(const VbcPwMaskFrame *frame) {
    mutation_inflight = true;
    const int result = vbc_pw_mask_frame(&mask, frame);
    mutation_inflight = false;
    if (result == 1) {
        return 1;
    }
    if (result == VBC_PW_MASK_NOT_EFFECTIVE) {
        backend_reason = "PW Node.Visible source did not become the top source";
    } else if (result == VBC_PW_MASK_READBACK_FAILED) {
        backend_reason = "PW Node.Visible top source did not read back as false";
    }
    return reset_mask() < 0 ? -2 : -1;
}
int read_boolean(const void *from, unsigned char *to) {
    return read_memory(from, to, 1) && *to <= 1 ? 0 : -1;
}
View view(const char *t) {
    size_t n = 0;
    while (t[n]) {
        ++n;
    }
    return {t, n};
}
template <class Node> bool current_target(const Shared &current, const Node &node) {
    Shared latest = screen();
    OwnerGuard latest_owner(latest);
    if (!latest.object || !latest.owner || latest.object != current.object ||
        latest.owner != current.owner) {
        return false;
    }
    Shared target = lookup(latest.object, view(icon_path));
    OwnerGuard target_owner(target);
    return target.object && target.owner && target.object == node.object &&
           target.owner == node.owner;
}
} // namespace
static int prepare_impl(VbcPwResolve r, int (*on_ui)(void)) {
    if (prepared) {
        return -1;
    }
    if (!r || !on_ui || on_ui() != 1) {
        return -1;
    }
    backend_reason = "PW storage capability unavailable";
    auto layout_factory = (VbcPwStorageFactoryV1)r(VBC_PW_STORAGE_HOST_PATH, "host");
    layout_host = layout_factory ? layout_factory() : nullptr;
    if (!layout_host) {
        return -1;
    }
    backend_reason = "PW property storage layout differs";
    if (layout_host->size < sizeof(*layout_host) ||
        layout_host->abi != VBC_PW_STORAGE_HOST_ABI || !layout_host->query ||
        vbc_pw_layout_admit(layout_query, nullptr) != 0) {
        return -1;
    }
#if defined(VOBOOST_QNX_BARE_LINK) || defined(__QNXNTO__)
    backend_reason = "PW original exception provider unavailable";
    if (vbc_pw_exception_prepare(r) != 0) {
        return -1;
    }
#endif
    backend_reason = "PW Kanzi property methods unavailable";
    ui          = on_ui;
    screen      = (Screen)r(nullptr, "_Z20getApplicationScreenv");
    lookup_host = r;
    lookup      = (Lookup)lookup_host(VBC_PW_LOOKUP_HOST_PATH, VBC_PW_LOOKUP_NODE_SHARED_BOOST);
    release     = (Release)r(nullptr,
                             "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv");
    attached    = (Attached)r("/lib64/libkzcoreui.so", "_ZNK5kanzi4Node10isAttachedEv");
    find = (Find)r("/lib64/libkzcore.so", "_ZN5kanzi30AbstractPropertyTypeDescriptor14findDescripto"
                   "rEN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    cast = (Cast)r("/usr/lib64/libstdc++.so.6", "__dynamic_cast");
    upcast        = (Upcast)r("/usr/lib64/libstdc++.so.6",
                              "_ZNK10__cxxabiv117__class_type_info11__do_upcastEPKS0_PPv");
    node_type     = r("/lib64/libkzcoreui.so", "_ZTIN5kanzi4NodeE");
    property_type = r("/lib64/libkzcore.so", "_ZTIN5kanzi14PropertyObjectE");
    abstract_type = r("/lib64/libkzcore.so", "_ZTIN5kanzi30AbstractPropertyTypeDescriptorE");
    boolean_type  = r("/lib64/libkzcoreui.so", "_ZTIN5kanzi22PropertyTypeDescriptorIbEE");
    integer_type  = r("/lib64/libkzcoreui.so", "_ZTIN5kanzi22PropertyTypeDescriptorIiEE");
    visible_type  = (void **)r("/lib64/libkzcoreui.so", "_ZN5kanzi4Node15VisiblePropertyE");
    api           = {};
    api.size      = sizeof(api);
    api.add       = (decltype(api.add))r(
        "/lib64/libkzcore.so",
        "_ZN5kanzi14PropertyObject22addPropertyValueSourceERNS_"
        "30AbstractPropertyTypeDescriptorEPNS1_11ValueSourceENS_23PropertyValuePrecedenceEPv");
    api.remove = (decltype(api.remove))r("/lib64/libkzcore.so",
                                         "_ZN5kanzi14PropertyObject25removePropertyValueSourceERNS_"
                                         "30AbstractPropertyTypeDescriptorEPNS1_11ValueSourceEPv");
    api.top    = (decltype(api.top))r(
        "/lib64/libkzcore.so",
        "_ZNK5kanzi14PropertyObject17getTopValueSourceERNS_30AbstractPropertyTypeDescriptorE");
    api.final_value = (decltype(api.final_value))r("/lib64/libkzcore.so",
                                                   "_ZNK5kanzi14PropertyObject19getFinalValueSource"
                                                   "ERNS_30AbstractPropertyTypeDescriptorE");
    storage = (Storage)r("/lib64/libkzcore.so", "_ZNK5kanzi14PropertyObject19findPropertyStorageERN"
                         "S_30AbstractPropertyTypeDescriptorE");
    api.contains     = contains;
    api.read_boolean = read_boolean;
    if (!screen || !lookup || !release || !attached || !find || !cast || !upcast || !node_type ||
        !property_type || !abstract_type || !boolean_type || !integer_type || !visible_type ||
        !api.add || !api.remove || !api.top || !api.final_value || !storage) {
        return -1;
    }
    backend_reason = "PW property storage read unavailable";
#ifdef VBC_PW_HOST_TEST
    if (!test_reader) {
        return -1;
    }
#else
    memory_fd = open("/proc/self/as", 0);
    if (memory_fd < 0) {
        return -1;
    }
#endif
    backend_reason = "PW Kanzi visual node contract unavailable";
    if (vbc_pw_ui_oem_prepare(r, [](const void *from, void *to, uint32_t bytes) {
        return read_memory(from, to, bytes) ? 0 : -1;
    }) != 0) {
        if (memory_fd >= 0) {
            close(memory_fd);
            memory_fd = -1;
        }
        return -1;
    }
    prepared = true;
    return 0;
}
static int frame_impl(const VbcPwMaskFrame *f) {
    backend_reason = "PW visual frame unavailable";
    if (!prepared || !ui || !ui()) {
        return -1;
    }
    auto rejected = [] { return reset_mask() < 0 ? -2 : -1; };
    backend_reason = "PW visual frame or node lookup changed";
    if (!f || f->size < sizeof(*f) ||
        lookup_host(VBC_PW_LOOKUP_HOST_PATH, VBC_PW_LOOKUP_NODE_SHARED_BOOST) != (void *)lookup) {
        return rejected();
    }
    if (f->enabled != 1) {
        return reset_mask();
    }

    Shared root = screen();
    OwnerGuard root_owner(root);
    backend_reason = "PW screen owner changed";
    if (!root.object || !root.owner || (uint64_t)(uintptr_t)root.object != f->screen_identity) {
        return rejected();
    }
    Shared parent = lookup(root.object, view(icon_path));
    OwnerGuard parent_owner(parent);
    backend_reason = "PW icon node path did not resolve";
    if (!parent.object || !parent.owner) {
        return rejected();
    }
    backend_reason = "PW icon node is detached";
    if (!attached(parent.object)) {
        return rejected();
    }
    backend_reason = "PW pinned icon container changed";
    if (leaf_count && (parent.object != pinned.object || parent.owner != pinned.owner)) {
        return rejected();
    }

    Leaves leaves;
    if (const char *failure = vbc_pw_ui_oem_failure(root.object, parent.object, &leaves.nodes)) {
        backend_reason = failure;
        return rejected();
    }
    backend_reason = "PW icon leaf set changed during proof";
    if (leaves.nodes.count < 2 || leaves.nodes.count > max_leaves || !current_target(root, parent)) {
        return rejected();
    }
    if (leaf_count) {
        if (leaf_count != leaves.nodes.count) {
            return rejected();
        }
        for (size_t index = 0; index < leaf_count; ++index) {
            const auto &leaf = leaves.nodes.values[index];
            if (leaf.object != pinned_leaves[index].object || leaf.owner != pinned_leaves[index].owner) {
                return rejected();
            }
        }
        backend_reason = "PW icon mask did not become the effective visibility";
        return apply_mask(f);
    }

    backend_reason = "PW Node.Visible descriptor or type unavailable";
    void *descriptor = find(view("Node.Visible"));
    if (!descriptor || !cast(descriptor, abstract_type, boolean_type, -1)) {
        return -1;
    }
    backend_reason = "PW soundEnable descriptor or type unavailable";
    void *sound = find(view("soundEnable"));
    if (!sound || !cast(sound, abstract_type, integer_type, -1)) {
        return -1;
    }

    void *object = parent.object;
    backend_reason = "PW icon container PropertyObject base unavailable";
    if (!upcast(node_type, property_type, &object) || !object) {
        return -1;
    }
    backend_reason = "PW icon container visibility storage or final value rejected";
    const void *value = api.final_value(object, descriptor);
    unsigned char boolean = 255;
    if ((value && read_boolean(value, &boolean) != 0) ||
        contains(object, descriptor, nullptr, nullptr) < 0) {
        return -1;
    }

    // The verified container owns only this indicator. Mask it while leaving
    // the OEM local visibility of its children intact.
    api.boolean_source_abi_verified = 1;
    VbcPwIdentity id = {1, sizeof(id), 1, 1, 1, 1, f->process_identity};
    backend_reason = "PW icon mask ownership rejected";
    mask.size = sizeof(mask);
    if (vbc_pw_mask_begin(&mask, &id, &api, object, descriptor, f->ui_epoch,
                          f->screen_identity) != 0) {
        return -1;
    }
    pinned = {parent.object, parent.owner};
    parent_owner.dismiss();
    leaf_count = leaves.nodes.count;
    for (size_t index = 0; index < leaf_count; ++index) {
        auto &leaf = leaves.nodes.values[index];
        pinned_leaves[index] = {leaf.object, leaf.owner};
        leaf.owner = nullptr;
    }
    backend_reason = "PW icon mask did not become the effective visibility";
    return apply_mask(f);
}
static int stop_impl() {
    if (!prepared || !ui || !ui()) {
        return -1;
    }
    int result = reset_mask();
    if (result < 0) {
        return result;
    }
    if (memory_fd >= 0) {
        close(memory_fd);
        memory_fd = -1;
    }
    prepared = false;
    return 0;
}
/* OEM lookup/add/remove may throw through GNU libstdc++/libgcc. The TU must
 * retain real C++ EH; no manual cxa stubs and no exception crosses this C ABI.
 * After an unknown partial mutation, retain ELF state and node ownership until
 * process reload. A catch is never proof that the source was removed. */
static int poison() {
    poisoned = true;
    return -2;
}
static int exception_failure() {
    if (mutation_inflight) {
        return poison();
    }
    // Explicit read-only probe calls may fail while an older mask is active.
    // They have not changed our source, so restore it rather than preserving a
    // now-unverified visual override. A removal failure still requires reload.
    try {
        if (reset_mask() < 0) {
            return poison();
        }
        return -1;
    } catch (...) {
        return poison();
    }
}
extern "C" const char *vbc_pw_backend_reason(void) {
    return backend_reason;
}
extern "C" int vbc_pw_backend_prepare(VbcPwResolve r, int (*on_ui)(void)) {
    backend_reason = "PW visual owner awaiting original UI frame";
    if (poisoned) {
        return -2;
    }
    try {
        return prepare_impl(r, on_ui);
    } catch (...) {
        return poison();
    }
}
extern "C" __attribute__((visibility("hidden"))) int vbc_pw_backend_frame(const VbcPwMaskFrame *f) {
    if (poisoned) {
        return -2;
    }
    try {
        return frame_impl(f);
    } catch (...) {
        return exception_failure();
    }
}
extern "C" int vbc_pw_backend_owner_tick(const VbcPwMaskFrame *owner) {
    backend_reason = "PW original screen frame unavailable";
    if (poisoned) {
        return -2;
    }
    try {
        if (!prepared || !ui || !ui()) {
            return -1;
        }
        if (!owner || owner->size < sizeof(*owner)) {
            return frame_impl(nullptr);
        }
        Shared current = screen();
        OwnerGuard guard(current);
        if (!current.object || !current.owner) {
            return frame_impl(nullptr);
        }
        VbcPwMaskFrame observed  = *owner;
        observed.screen_identity = (uint64_t)(uintptr_t)current.object;
        return frame_impl(&observed);
    } catch (...) {
        return exception_failure();
    }
}
extern "C" int vbc_pw_backend_stop() {
    if (poisoned) {
        return -2;
    }
    try {
        return stop_impl();
    } catch (...) {
        return poison();
    }
}
#ifdef VBC_PW_HOST_TEST
extern "C" void vbc_pw_backend_test_reader(int (*reader)(const void *, void *, uint32_t)) {
    test_reader = reader;
}
#endif
