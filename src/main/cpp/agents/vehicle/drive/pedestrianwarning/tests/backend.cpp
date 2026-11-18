#include "backend.h"
#include "layout_fixture.h"
#include "ui_probe_oem.h"
#include "voboost_pw_storage_host_v1.h"
#include <cassert>
#include <cstring>
#include <stddef.h>
namespace {
struct View {
    const char *text;
    size_t size;
};
struct Shared {
    void *object;
    void *owner;
    ~Shared() {
    }
};
struct Entry {
    void    *source;
    void    *cookie;
    uint32_t priority, pad;
};
struct Storage {
    uint32_t refs, pad;
    void    *descriptor;
    void    *reserved;
    Entry   *first;
    Entry   *last;
    Entry   *capacity;
};
unsigned char node[128], leaf_nodes[2][128];
int leaf_owners[2];
unsigned released_leaves;
bool block_mask;
int screen, screen_owner, node_owner, visible, sound, abstract_t, bool_t, int_t;
int node_t, property_t;
void         *visible_ptr = &visible;
Entry entries[4];
Storage visible_storage = {1, 0, &visible, nullptr, entries, entries + 1, entries + 4};
bool base = true;
unsigned release_count, add_count, remove_count;
bool ui = true;
const char   *missing;
bool attachment = true, upcast_ok = true, storage_readable = true;
bool bad_layout;
bool ui_proof = true, replaced_path;
int           layout_query(const char *type, const char *path, VbcPwStorageFieldV1 *out) {
    VbcPwLayoutField f = {};
    if (fixture_layout(type, path, &f) != 0) {
        return -1;
    }
    *out = {bad_layout ? 99u : f.kind, f.bytes, f.offset};
    return 0;
}
const VbcPwStorageHostV1 *layout_factory() {
    static const VbcPwStorageHostV1 host = {sizeof(host), 1, layout_query};
    return &host;
}
int throw_at;
Shared get_screen() {
    if (throw_at == 6) {
        throw 7;
    }
    return {&screen, &screen_owner};
}
Shared lookup(void *, View v) {
    constexpr char path[] = "./RootPage/light/Top/Top-L1/SoundEnable";
    assert(v.size == sizeof(path) - 1 && std::memcmp(v.text, path, v.size) == 0);
    if (throw_at == 1) {
        throw 7;
    }
    return {replaced_path ? node + 32 : node, &node_owner};
}
void release(void *owner) {
    ++release_count;
    if (owner == &leaf_owners[0] || owner == &leaf_owners[1]) {
        ++released_leaves;
    }
}
bool attached(const void *p) {
    return p == node && attachment;
}
void *find(View v) {
    if (v.size == 12 && std::strncmp(v.text, "Node.Visible", v.size) == 0) {
        return &visible;
    }
    return v.size == 11 && std::strncmp(v.text, "soundEnable", v.size) == 0 ? &sound : nullptr;
}
void *cast(const void *p, const void *from, const void *to, ptrdiff_t) {
    return from == &abstract_t &&
           ((p == &visible && to == &bool_t) || (p == &sound && to == &int_t))
                   ? const_cast<void *>(p)
                   : nullptr;
}
bool upcast(const void *from, const void *to, void **p) {
    if (!upcast_ok || from != &node_t || to != &property_t ||
        *p != node) {
        return false;
    }
    *p = static_cast<unsigned char *>(*p) + 8;
    return true;
}
int read_memory(const void *from, void *to, uint32_t bytes) {
    if (!from || (!storage_readable && from == &visible_storage)) {
        return -1;
    }
    std::memcpy(to, from, bytes);
    return 0;
}
void add(void *object, void *d, void *source, uint32_t p, void *c) {
    assert(object == node + 8);
    auto &rows = entries;
    assert(d == &visible && p == 2);
    if (throw_at == 2) {
        throw 7;
    }
    if (visible_storage.first == visible_storage.last) {
        rows[0] = {source, c, p, 0};
    } else if (block_mask) {
        rows[1] = {source, c, p, 0};
    } else {
        rows[1] = rows[0];
        rows[0] = {source, c, p, 0};
    }
    ++visible_storage.last;
    ++add_count;
    if (throw_at == 3) {
        throw 7;
    }
}
void remove(void *object, void *, void *source, void *c) {
    assert(object == node + 8);
    auto &rows = entries;
    const size_t pos = rows[0].source == source ? 0 : 1;
    assert(rows[pos].source == source && rows[pos].cookie == c);
    if (throw_at == 4) {
        throw 7;
    }
    if (pos == 0) {
        rows[0] = rows[1];
    }
    --visible_storage.last;
    ++remove_count;
    if (throw_at == 5) {
        throw 7;
    }
}
const void *top(const void *object, void *) {
    assert(object == node + 8);
    return visible_storage.first == visible_storage.last ? nullptr : entries[0].source;
}
const void *final_value(const void *a, void *b) {
    return top(a, b);
}
void *storage(const void *object, void *) {
    assert(object == node + 8);
    return &visible_storage;
}
bool oem_visible() {
    return visible_storage.first == visible_storage.last || entries[0].source == &base;
}
int on_ui() {
    return ui ? 1 : 0;
}
void *resolve(const char *path, const char *n) {
    if (missing && std::strstr(n, missing)) {
        return nullptr;
    }
    if (!strcmp(n, "host")) {
        return (void *)layout_factory;
    }
    if (std::strstr(n, "getApplicationScreen")) {
        return (void *)get_screen;
    }
    if (path && std::strcmp(path, VBC_PW_LOOKUP_HOST_PATH) == 0 &&
        std::strcmp(n, VBC_PW_LOOKUP_NODE_SHARED_BOOST) == 0) {
        return (void *)lookup;
    }
    if (std::strstr(n, "_M_release")) {
        return (void *)release;
    }
    if (std::strstr(n, "isAttached")) {
        return (void *)attached;
    }
    if (std::strstr(n, "findDescriptor")) {
        return (void *)find;
    }
    if (std::strcmp(n, "__dynamic_cast") == 0) {
        return (void *)cast;
    }
    if (std::strstr(n, "__do_upcast")) {
        return (void *)upcast;
    }
    if (std::strcmp(n, "_ZTIN5kanzi4NodeE") == 0) {
        return &node_t;
    }
    if (std::strcmp(n, "_ZTIN5kanzi14PropertyObjectE") == 0) {
        return &property_t;
    }
    if (std::strstr(n, "_ZTI") && std::strstr(n, "AbstractProperty")) {
        return &abstract_t;
    }
    if (std::strstr(n, "_ZTI") && std::strstr(n, "IbEE")) {
        return &bool_t;
    }
    if (std::strstr(n, "_ZTI") && std::strstr(n, "IiEE")) {
        return &int_t;
    }
    if (std::strstr(n, "VisibleProperty")) {
        return &visible_ptr;
    }
    if (std::strstr(n, "addPropertyValueSource")) {
        return (void *)add;
    }
    if (std::strstr(n, "removePropertyValueSource")) {
        return (void *)remove;
    }
    if (std::strstr(n, "getTopValueSource")) {
        return (void *)top;
    }
    if (std::strstr(n, "getFinalValueSource")) {
        return (void *)final_value;
    }
    if (std::strstr(n, "findPropertyStorage")) {
        return (void *)storage;
    }
    return nullptr;
}
} // namespace
int vbc_pw_ui_oem_prepare(VbcPwResolve r, int (*reader)(const void *, void *, uint32_t)) {
    assert(r == resolve && reader);
    return 0;
}
const char *vbc_pw_ui_oem_failure(void *s, void *n, VbcPwUiNodes *result) {
    assert(s == &screen && n == node && result);
    if (throw_at == 7) {
        throw 7;
    }
    if (!ui_proof) {
        return "PW visual proof mismatch";
    }
    result->values[0] = {leaf_nodes[0], &leaf_owners[0]};
    result->values[1] = {leaf_nodes[1], &leaf_owners[1]};
    result->count = 2;
    return nullptr;
}
int main(int argc, char **argv) {
    entries[0] = {&base, nullptr, 0, 0};
    vbc_pw_backend_test_reader(read_memory);
    ui = false;
    assert(vbc_pw_backend_prepare(resolve, on_ui) == -1);
    ui      = true;
    missing = "host";
    assert(vbc_pw_backend_prepare(resolve, on_ui) == -1);
    missing    = nullptr;
    bad_layout = true;
    assert(vbc_pw_backend_prepare(resolve, on_ui) == -1);
    bad_layout = false;
    missing    = "findDescriptor";
    assert(vbc_pw_backend_prepare(resolve, on_ui) == -1);
    missing = nullptr;
    missing = VBC_PW_LOOKUP_NODE_SHARED_BOOST;
    assert(vbc_pw_backend_prepare(resolve, on_ui) == -1);
    missing = nullptr;
    assert(vbc_pw_backend_prepare(resolve, on_ui) == 0);
    VbcPwMaskFrame f = {sizeof(f), 1, 1, (uint64_t)(uintptr_t)&screen, 1};
    if (argc == 2 && argv[1][0] == 'r') {
        const int read_points[] = {1, 6, 7};
        for (int point : read_points) {
            assert(vbc_pw_backend_frame(&f) == 1);
            unsigned before = remove_count;
            throw_at        = point;
            assert(vbc_pw_backend_frame(&f) == -1 && remove_count == before + 1 &&
                   oem_visible());
            throw_at = 0;
        }
        assert(vbc_pw_backend_stop() == 0);
        return 0;
    }
    if (argc == 2 && argv[1][0] == 'p') {
        ui_proof = false;
        assert(vbc_pw_backend_frame(&f) == -1 && add_count == 0);
        ui_proof = true;
        assert(vbc_pw_backend_frame(&f) == 1 && add_count == 1);
        ui_proof = false;
        assert(vbc_pw_backend_frame(&f) == -1 && remove_count == 1 && oem_visible());
        ui_proof = true;
        assert(vbc_pw_backend_frame(&f) == 1 && add_count == 2);
        missing = VBC_PW_LOOKUP_NODE_SHARED_BOOST;
        assert(vbc_pw_backend_frame(&f) == -1 && remove_count == 2 && oem_visible());
        missing = nullptr;
        assert(vbc_pw_backend_frame(&f) == 1 && add_count == 3);
        replaced_path = true;
        assert(vbc_pw_backend_frame(&f) == -1 && remove_count == 3 && oem_visible());
        assert(vbc_pw_backend_stop() == 0);
        return 0;
    }
    if (argc == 2 && argv[1][0] == 'o') {
        f.screen_identity = 999; // Caller identity is untrusted; actual Screen wins.
        unsigned before   = release_count;
        assert(vbc_pw_backend_owner_tick(&f) == 1 && add_count == 1);
        assert(release_count > before);
        f.enabled = 0;
        assert(vbc_pw_backend_owner_tick(&f) == 0 && remove_count == 1 &&
               oem_visible());
        throw_at = 6;
        assert(vbc_pw_backend_owner_tick(&f) == -1);
        throw_at = 0;
        assert(vbc_pw_backend_stop() == 0);
        return 0;
    }
    if (argc == 2 && argv[1][0] >= '1' && argv[1][0] <= '5') {
        throw_at = argv[1][0] - '0';
        assert(throw_at >= 1 && throw_at <= 5);
        if (throw_at == 1) {
            assert(vbc_pw_backend_frame(&f) == -1 && add_count == 0);
            throw_at = 0;
            assert(vbc_pw_backend_frame(&f) == 1);
            assert(vbc_pw_backend_stop() == 0);
            return 0;
        }
        if (throw_at >= 4) {
            int saved = throw_at;
            throw_at  = 0;
            assert(vbc_pw_backend_frame(&f) == 1);
            throw_at  = saved;
            f.enabled = 0;
        }
        assert(vbc_pw_backend_frame(&f) == -2);
        unsigned released = release_count, removed = remove_count;
        assert(vbc_pw_backend_frame(&f) == -2);
        assert(vbc_pw_backend_stop() == -2);
        assert(vbc_pw_backend_prepare(resolve, on_ui) == -2);
        assert(release_count == released && remove_count == removed);
        if (throw_at == 1) {
            assert(add_count == 0 && release_count == 2);
        }
        if (throw_at == 2 || throw_at == 3) {
            assert(release_count >= 3 && released_leaves == 0);
        }
        return 0;
    }
    if (argc == 2 && argv[1][0] == 'b') {
        block_mask = true;
        assert(vbc_pw_backend_frame(&f) == -1);
        assert(add_count == 1 && remove_count == 1 && oem_visible());
        block_mask = false;
        assert(vbc_pw_backend_frame(&f) == 1 && !oem_visible());
        assert(vbc_pw_backend_stop() == 0 && oem_visible());
        return 0;
    }
    ui = false;
    assert(vbc_pw_backend_frame(&f) == -1 && add_count == 0);
    ui        = true;
    upcast_ok = false;
    assert(vbc_pw_backend_frame(&f) == -1 && add_count == 0);
    upcast_ok        = true;
    storage_readable = false;
    assert(vbc_pw_backend_frame(&f) == -1 && add_count == 0);
    storage_readable = true;
    visible_storage.descriptor     = &sound;
    assert(vbc_pw_backend_frame(&f) == -1 && add_count == 0);
    visible_storage.descriptor = &visible;
    assert(vbc_pw_backend_frame(&f) == 1 && add_count == 1 && !oem_visible());
    assert(vbc_pw_backend_frame(&f) == 1 && add_count == 1);
    base      = false;
    f.enabled = 0;
    assert(vbc_pw_backend_frame(&f) == 0 && remove_count == 1 && oem_visible() &&
           !base);
    f.enabled = 1;
    assert(vbc_pw_backend_frame(&f) == 1);
    assert(vbc_pw_backend_frame(nullptr) == -1 && remove_count == 2 && oem_visible());
    assert(vbc_pw_backend_frame(&f) == 1);
    unsigned releases_before = release_count;
    f.ui_epoch               = 2;
    assert(vbc_pw_backend_frame(&f) == -1 && oem_visible() &&
           release_count > releases_before);
    assert(vbc_pw_backend_frame(&f) == 1);
    attachment = false;
    assert(vbc_pw_backend_frame(&f) == -1 && oem_visible());
    attachment = true;
    visible_storage.last = visible_storage.first;
    assert(vbc_pw_backend_frame(&f) == 1 && !oem_visible());
    assert(vbc_pw_backend_stop() == 0 && release_count >= 4 && oem_visible());
    assert(visible_storage.last == visible_storage.first);
    assert(vbc_pw_backend_frame(&f) == -1);
}
