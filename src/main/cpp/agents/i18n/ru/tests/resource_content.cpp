#include "../src/resource_content.h"
#include <atomic>
#include <cassert>
#include <cstdlib>
#include <cstring>
#include <new>
#include <stdexcept>
#include <string>
#include <thread>
static std::atomic<unsigned> barrier;
static bool                  block_data;
static bool current = true, ui = true, missing = false, badtype = false, throw_ctor = false,
            throw_find = false, throw_data = false, stale_find = false, has_key = true;
static unsigned    constructed, destroyed, calls;
static std::string payload = "actual engine value";
static void        ctor(void *p, const char *key) {
    ++calls;
    if (throw_ctor)
        throw std::runtime_error("ctor");
    new (p) std::string(key);
    ++constructed;
}
static bool contains(const void *, const void *) {
    return has_key;
}
static void destroy(void *p) {
    ((std::string *)p)->~basic_string();
    ++destroyed;
}
static size_t size(const void *p) {
    return ((const std::string *)p)->size();
}
static const char *data(const void *p) {
    if (block_data) {
        barrier.store(1);
        while (barrier.load() != 2)
            std::this_thread::yield();
    }
    if (throw_data)
        throw std::runtime_error("data");
    return ((const std::string *)p)->data();
}
extern "C" void vbc_resource_content_find_sret(void *, const void *, const void *key, void *out) {
    assert(*(const std::string *)key == "test");
    ++calls;
    if (throw_find)
        throw std::runtime_error("find");
    new (out) std::string(payload);
    ++constructed;
    if (stale_find)
        current = false;
}
static int ready() {
    return ui;
}
static int alive() {
    return current;
}
static int function(const char *, const void *) {
    return 1;
}
static int query(const char *type, const char *member, VbcResourceContentField *f) {
    *f       = {};
    f->count = 1;
    if (badtype)
        return 0;
    if (!std::strcmp(member, "$storageAlignment")) {
        f->kind  = 11;
        f->bytes = 32;
        return 1;
    }
    if (!std::strcmp(member, "$memberOnlyCleanup")) {
        f->kind = 10;
        return 1;
    }
    if (!std::strcmp(type, "std::__cxx11::string")) {
        f->kind  = 6;
        f->bytes = 32;
        return 1;
    }
    if (!std::strcmp(member, "$class")) {
        f->kind  = 5;
        f->bytes = 48;
        return 1;
    }
    if (!std::strcmp(member, "m_id")) {
        f->kind  = 6;
        f->bytes = 32;
        return 1;
    }
    if (!std::strcmp(member, "m_hash")) {
        f->kind   = 9;
        f->bytes  = 8;
        f->offset = 32;
        return 1;
    }
    if (!std::strcmp(member, "m_isURL")) {
        f->kind   = 2;
        f->bytes  = 1;
        f->offset = 40;
        return 1;
    }
    return 0;
}
static void *resolve(const char *lib, const char *symbol) {
    if (missing)
        return nullptr;
    if (lib && !std::strcmp(lib, "voboost.gnu.exceptions.v1"))
        return (void *)1;
    if (std::strstr(symbol, "Dictionary8contains"))
        return (void *)contains;
    if (std::strstr(symbol, "ResourceIDC1"))
        return (void *)ctor;
    if (std::strstr(symbol, "Dictionary4find"))
        return (void *)1;
    if (std::strstr(symbol, "D1Ev"))
        return (void *)destroy;
    if (std::strstr(symbol, "4dataEv"))
        return (void *)data;
    if (std::strstr(symbol, "4sizeEv"))
        return (void *)size;
    return nullptr;
}
int main(int argc, char **argv) {
    assert(argc == 2);
    int       n                     = std::atoi(argv[1]);
    VbcHostV2 host                  = {};
    host.abi                        = VBC_HOST_ABI_V2;
    host.size                       = sizeof(host);
    host.resolve                    = resolve;
    host.ui_ready                   = ready;
    VbcResourceContentProofV1 proof = {1, sizeof(proof), query, function, alive};
    if (n == 1)
        missing = true;
    if (n == 2)
        badtype = true;
    int initialized = vbc_resource_content_initialize(&host, &proof);
    if (n == 1 || n == 2) {
        assert(!initialized && calls == 0);
        return 0;
    }
    assert(initialized);
    auto                   api  = vbc_resource_content_v1();
    VbcPrivateLocaleTextV1 out  = {"bad", 3};
    int                    dict = 1;
    if (n == 3)
        throw_ctor = true;
    if (n == 4)
        throw_find = true;
    if (n == 5)
        throw_data = true;
    if (n == 6)
        stale_find = true;
    if (n == 7)
        payload.assign(16385, 'x');
    if (n == 8)
        ui = false;
    if (n == 9)
        has_key = false;
    if (n == 10) {
        block_data = true;
        std::thread worker([&] {
            VbcPrivateLocaleTextV1 v = {};
            assert(api->read_value(&dict, {"test", 4}, &v));
        });
        while (barrier.load() != 1)
            std::this_thread::yield();
        assert(!vbc_resource_content_initialize(&host, &proof));
        assert(!api->read_value(&dict, {"test", 4}, &out));
        barrier.store(2);
        worker.join();
        assert(constructed == destroyed);
        return 0;
    }
    int ok = api->read_value(&dict, {"test", 4}, &out);
    if (n == 0) {
        assert(ok && std::string(out.data, out.size) == payload);
        assert(constructed == 3 && destroyed == 3);
        assert(api->compatible(&dict, nullptr, 0) == 0);
        VbcPrivateLocaleEntryV1 e = {{"test", 4}, {"translated", 10}};
        assert(api->compatible(&dict, &e, 1) == 1);
        payload = "value %1 and %s";
        e.value = {"translated %s %1", 16};
        assert(api->compatible(&dict, &e, 1) == 1);
        e.value = {"wrong %d", 8};
        assert(api->compatible(&dict, &e, 1) == 0);
    } else {
        assert(!ok && !out.data && !out.size);
        assert(constructed == destroyed);
    }
    if (n >= 3 && n <= 5) {
        unsigned before = calls;
        assert(!api->read_value(&dict, {"test", 4}, &out));
        assert(calls == before);
        assert(!vbc_resource_content_initialize(&host, &proof));
    }
    return 0;
}
