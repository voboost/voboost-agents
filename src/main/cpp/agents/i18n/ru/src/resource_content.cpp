#include "resource_content.h"
#include "exception_forward.h"
#include <stddef.h>
#include <stdint.h>
extern "C" void vbc_resource_content_find_sret(void *, const void *, const void *, void *);
namespace {
using Ctor     = void (*)(void *, const char *);
using Destroy  = void (*)(void *);
using Contains = bool (*)(const void *, const void *);
using Data     = const char *(*)(const void *);
using Size     = size_t (*)(const void *);
static const VbcHostV2                 *host;
static const VbcResourceContentProofV1 *proof;
static Contains                         contains;
static Ctor                             ctor;
static Destroy                          destroy;
static Data                             data;
static Size                             size;
static void                            *find;
static unsigned char                    entered;
static bool                             poisoned;
struct Guard {
    bool held;
    Guard() : held(!__atomic_test_and_set(&entered, __ATOMIC_ACQUIRE)) {}
    ~Guard() {
        if (held) {
            __atomic_clear(&entered, __ATOMIC_RELEASE);
        }
    }
};
static char       copied[16385];
static const char ctor_name[]     = "_ZN5kanzi10ResourceIDC1EPKc";
static const char find_name[]     = "_ZNK5kanzi18ResourceDictionary4findB5cxx11ERKNS_10ResourceIDE";
static const char contains_name[] = "_ZNK5kanzi18ResourceDictionary8containsERKNS_10ResourceIDE";
static const char destroy_name[]  = "_ZNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEED1Ev";
static const char data_name[]     = "_ZNKSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEE4dataEv";
static const char size_name[]     = "_ZNKSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEE4sizeEv";
static bool       field(const char *type, const char *member, uint32_t kind, uint32_t bytes,
                        uint32_t offset) {
    VbcResourceContentField f = {};
    return proof->query(type, member, &f) == 1 && f.kind == kind && f.bytes == bytes &&
           f.offset == offset && f.count == 1;
}
static bool alive() {
    return !poisoned && host && proof && proof->current() == 1 && host->ui_ready();
}

struct Object {
    alignas(32) unsigned char bytes[48];
    bool constructed = false;
    ~Object() {
        if (constructed) {
            destroy(bytes);
        }
    }
};
struct String {
    alignas(32) unsigned char bytes[32];
    bool constructed = false;
    ~String() {
        if (constructed) {
            destroy(bytes);
        }
    }
};
static int read_locked(const void *dictionary, VbcPrivateLocaleTextV1 key,
                       VbcPrivateLocaleTextV1 *out) {
    if (out) {
        *out = {};
    }
    if (!out || !dictionary || !alive() || !key.data || !key.size || key.size > 255) {
        return 0;
    }
    char nul[256];
    for (size_t i = 0; i < key.size; ++i) {
        if (!key.data[i]) {
            return 0;
        }
        nul[i] = key.data[i];
    }
    nul[key.size] = 0;

    try {
        Object id;
        ctor(id.bytes, nul);
        id.constructed = true;
        if (!alive() || !contains(dictionary, id.bytes) || !alive()) {
            return 0;
        }
        String value;
        vbc_resource_content_find_sret(find, dictionary, id.bytes, value.bytes);
        value.constructed = true;
        if (!alive()) {
            return 0;
        }
        size_t n = size(value.bytes);
        if (n > 16384) {
            return 0;
        }
        const char *p = data(value.bytes);
        if (!p && n) {
            return 0;
        }
        for (size_t i = 0; i < n; ++i) {
            if (!p[i]) {
                return 0;
            }
            copied[i] = p[i];
        }
        copied[n] = 0;
        if (!alive()) {
            return 0;
        }
        *out = {copied, n};
        return 1;
    } catch (...) {
        poisoned = true;
        *out     = {};
        return 0;
    }
}
static int read(const void *dictionary, VbcPrivateLocaleTextV1 key, VbcPrivateLocaleTextV1 *out) {
    if (out) {
        *out = {};
    }
    Guard guard;
    if (!guard.held) {
        return 0;
    }
    return read_locked(dictionary, key, out);
}
/* Signed data-only pack fixes its inventory. Every requested live string must
 * exist with preserved format; extra stock entries do not alter these lookups. */
struct Token {
    const char *data;
    size_t      size;
};
static bool digit(char c) {
    return c >= '0' && c <= '9';
}
static bool oneof(char c, const char *set) {
    for (size_t i = 0; set[i]; ++i) {
        if (c == set[i]) {
            return true;
        }
    }
    return false;
}
static bool tokens(VbcPrivateLocaleTextV1 text, Token *out, size_t &count) {
    count = 0;
    if (!text.data || text.size > 16384) {
        return false;
    }
    size_t at = 0;
    while (at < text.size) {
        if (text.data[at] != '%') {
            ++at;
            continue;
        }
        size_t start = at++;
        if (at < text.size && text.data[at] == '%') {
            ++at;
            continue;
        }
        size_t end = at;
        if (end < text.size && text.data[end] >= '1' && text.data[end] <= '9') {
            while (end < text.size && digit(text.data[end])) {
                ++end;
            }
        }
        size_t scan = end > at && end < text.size && text.data[end] == '$' ? end + 1 : at;
        while (scan < text.size && oneof(text.data[scan], "-+ #0")) {
            ++scan;
        }
        while (scan < text.size && digit(text.data[scan])) {
            ++scan;
        }
        if (scan < text.size && text.data[scan] == '.') {
            size_t dot    = scan++;
            size_t digits = scan;
            while (scan < text.size && digit(text.data[scan])) {
                ++scan;
            }
            if (scan == digits) {
                scan = dot;
            }
        }
        size_t stop = scan < text.size && oneof(text.data[scan], "sdiufFeEgGxXoc")
                              ? scan + 1
                              : (end > start + 1 ? end : 0);
        if (stop) {
            if (count == 64 || stop - start > 128) {
                return false;
            }
            out[count++] = {text.data + start, stop - start};
            at           = stop;
        }
    }
    return true;
}
static bool same_format(VbcPrivateLocaleTextV1 a, VbcPrivateLocaleTextV1 b) {
    Token  left[64], right[64];
    size_t n, m;
    if (!tokens(a, left, n) || !tokens(b, right, m) || n != m) {
        return false;
    }
    bool used[64] = {};
    for (size_t i = 0; i < n; ++i) {
        bool found = false;
        for (size_t j = 0; j < m; ++j) {
            if (used[j] || left[i].size != right[j].size) {
                continue;
            }
            size_t k = 0;
            while (k < left[i].size && left[i].data[k] == right[j].data[k]) {
                ++k;
            }
            if (k == left[i].size) {
                used[j] = true;
                found   = true;
                break;
            }
        }
        if (!found) {
            return false;
        }
    }
    return true;
}
static int compatible(const void *dictionary, const VbcPrivateLocaleEntryV1 *entries,
                      size_t count) {
    Guard guard;
    if (!guard.held) {
        return 0;
    }
    if (!entries || !count || count > 4096 || !alive()) {
        return 0;
    }
    size_t total = 0;
    for (size_t i = 0; i < count; ++i) {
        const auto &e = entries[i];
        if (!e.value.data || e.value.size > 16384 ||
            total > static_cast<size_t>(16) * 1024 * 1024 - e.value.size) {
            return 0;
        }
        total += e.value.size;
        VbcPrivateLocaleTextV1 actual = {};
        if (!read_locked(dictionary, e.key, &actual) || !same_format(actual, e.value) || !alive()) {
            return 0;
        }
    }
    return 1;
}

} // namespace
extern "C" int vbc_resource_content_initialize(const VbcHostV2                 *h,
                                               const VbcResourceContentProofV1 *p) {
    Guard guard;
    if (!guard.held || poisoned) {
        return 0;
    }
    host  = nullptr;
    proof = nullptr;
    if (!h || h->abi != VBC_HOST_ABI_V2 || h->size < sizeof(*h) || !h->resolve || !h->ui_ready ||
        !p || p->abi != 1 || p->size < sizeof(*p) || !p->query || !p->function || !p->current) {
        return 0;
    }
    proof = p;
    // All offsets/sizes are proved by actual A9/A11 gauge DWARF. No layout fallback.
    if (!field("ResourceID", "$class", 5, 48, 0) || !field("ResourceID", "m_id", 6, 32, 0) ||
        !field("ResourceID", "m_hash", 9, 8, 32) || !field("ResourceID", "m_isURL", 2, 1, 40) ||
        !field("ResourceID", "$memberOnlyCleanup", 10, 0, 0) ||
        !field("ResourceID", "$storageAlignment", 11, 32, 0) ||
        !field("std::__cxx11::string", "$class", 6, 32, 0) ||
        !field("std::__cxx11::string", "$storageAlignment", 11, 32, 0)) {
        return 0;
    }
    auto resolve = h->resolve;
    // Shared GNU provider must be ready before any potentially throwing OEM call.
    if (vbc_i18n_exception_prepare(resolve) != 0) {
        return 0;
    }
    contains = (Contains)resolve("/lib64/libkzcoreui.so", contains_name);
    ctor     = (Ctor)resolve("/lib64/libkzcoreui.so", ctor_name);
    find     = resolve("/lib64/libkzcoreui.so", find_name);
    destroy  = (Destroy)resolve("/usr/lib64/libstdc++.so.6", destroy_name);
    data     = (Data)resolve("/usr/lib64/libstdc++.so.6", data_name);
    size     = (Size)resolve("/usr/lib64/libstdc++.so.6", size_name);
    if (!contains || !ctor || !find || !destroy || !data || !size ||
        p->function(contains_name, (void *)contains) != 1 ||
        p->function(ctor_name, (void *)ctor) != 1 || p->function(find_name, find) != 1 ||
        p->function(destroy_name, (void *)destroy) != 1 ||
        p->function(data_name, (void *)data) != 1 || p->function(size_name, (void *)size) != 1 ||
        p->current() != 1) {
        return 0;
    }
    try {
        Object     sample;
        const char key[] = "voboost_resource_contract_probe_longer_than_sso_123";
        ctor(sample.bytes, key);
        sample.constructed = true;
        size_t      n      = size(sample.bytes);
        const char *p      = data(sample.bytes);
        if (n != sizeof(key) - 1 || !p) {
            return 0;
        }
        for (size_t i = 0; i < n; ++i) {
            if (p[i] != key[i]) {
                return 0;
            }
        }
        if (proof->current() != 1) {
            return 0;
        }
    } catch (...) {
        poisoned = true;
        return 0;
    }
    host = h;
    return 1;
}
extern "C" const VbcPrivateLocaleContentV1 *vbc_resource_content_v1() {
    static const VbcPrivateLocaleContentV1 api = {1, sizeof(api), compatible, read};
    return &api;
}
