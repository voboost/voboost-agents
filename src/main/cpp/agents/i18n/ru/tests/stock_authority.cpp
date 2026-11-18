#include "i18n_resource_origin.h"
#include "voboost_locale_object_host_v1.h"
#include "voboost_stock_locale_host_v2.h"
#include <cassert>
#include <cstddef>
#include <cstring>
extern "C" const VbcStockLocaleHostV2 *vbc_stock_locale_host_v2();
namespace {
struct View {
    const char *data;
    size_t      size;
};
struct Shared {
    void *object, *owner;
    ~Shared() {}
};
struct Text {
    const char *data;
    size_t      size;
};
struct Key {
    Text text;
    char reserved[32];
};
struct Node {
    Node *next;
    Key   key;
    Text  value;
};
static_assert(offsetof(Node, value) == 0x38, "fixture models observed mapnode scalar seam");
struct Dictionary {
    Node *head;
};
static Node       ennode          = {nullptr, {{"speed", 5}, {}}, {"Speed %d", 8}};
static Node       runode          = {nullptr, {{"speed", 5}, {}}, {u8"Скорость %d", 18}};
static Dictionary dictionaries[3] = {{&ennode}, {nullptr}, {&runode}};
static int        screen_value, manager_value, root_value, selector_value, descriptor, type;
static void      *property = &descriptor;
static Shared     selected = {&dictionaries[2], &dictionaries[2]};
static int        identity = 1;
static bool       provider = true;
static bool       ui       = true, missing_source, changed, missing_method;
static uint64_t   epoch    = 1;
static unsigned   acquired, released;
static Shared     pin(void *o) {
    ++acquired;
    return {o, o};
}
static Shared screen() {
    return pin(&screen_value);
}
static void release(void *) {
    ++released;
}
static void *manager(const void *) {
    return &manager_value;
}
static Shared root(void *) {
    return pin(&root_value);
}
static Shared find(const void *, View v) {
    assert(v.size == 7);
    return pin(&selector_value);
}
static Shared acquire(void *, View v) {
    for (unsigned i = 0; i < 3; ++i) {
        const char *tail = i == 0 ? "english" : i == 1 ? "chinese" : "russian";
        if (v.size >= 7 && std::memcmp(v.data + v.size - 7, tail, 7) == 0)
            return pin(&dictionaries[i]);
    }
    return {nullptr, nullptr};
}
static bool loaded(const void *) {
    return true;
}
static void *cast(const void *o, const void *, const void *, ptrdiff_t) {
    return const_cast<void *>(o);
}
static const void * final(const void *o, void *p) {
    assert(o == &selector_value && p == property);
    return &selected;
}
static const char *cstr(const void *t) {
    return static_cast<const Text *>(t)->data;
}
static size_t size(const void *t) {
    return static_cast<const Text *>(t)->size;
}
static const void *begin(const void *d) {
    return static_cast<const Dictionary *>(d)->head;
}
static const void *end(const void *) {
    return nullptr;
}
static void origin(VbcLoadedOrigin *out) {
    *out           = VbcLoadedOrigin();
    out->kind      = 1;
    out->manager   = (uintptr_t)&manager_value;
    out->directory = 42;
    out->epoch     = epoch;
    std::strcpy(out->source, "/usr/share/theme/0/gauge.kzb");
    for (unsigned i = 0; i < 3; ++i) {
        out->bindings[i].resource = (uintptr_t)&dictionaries[i];
        std::strcpy(out->bindings[i].uri, i == 0   ? "kzb://gauge/Locales/english"
                                          : i == 1 ? "kzb://gauge/Locales/chinese"
                                                   : "kzb://gauge/Locales/russian");
    }
}
} // namespace
static int fixture_ui() {
    return ui ? 1 : 0;
}
static void *property_object(VbcLocaleObjectKindV1 k, void *p) {
    assert(k == VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT && p == &selector_value);
    return p;
}
static const void *object_descriptor(VbcLocaleObjectKindV1) {
    return &property;
}
extern "C" const VbcLocaleObjectHostV1 *vbc_locale_object_host_v1() {
    static const VbcLocaleObjectHostV1 a = {1,       sizeof(a), property_object, object_descriptor,
                                            nullptr, nullptr,   fixture_ui};
    return &a;
}
extern "C" uint32_t vbc_locale_current_owner() {
    return 1;
}
extern "C" int vbc_locale_prepare_identity(uint32_t) {
    return identity;
}
extern "C" int vbc_locale_owner_identity(uint32_t) {
    return identity;
}
extern "C" int vbc_i18n_exception_provider_ready() {
    return provider ? 1 : 0;
}
extern "C" int vbc_host_ui_ready() {
    return ui;
}
extern "C" int vbc_i18n_resource_origin_at(uintptr_t, unsigned index, VbcLoadedOrigin *out) {
    if (index || missing_source)
        return 0;
    origin(out);
    return 1;
}
extern "C" int vbc_i18n_resource_origin(uintptr_t, uintptr_t, VbcLoadedOrigin *out) {
    if (changed)
        ++epoch;
    origin(out);
    return 1;
}
extern "C" void *vbc_host_resolve(const char *, const char *s) {
    if (missing_method && std::strstr(s, "beginUrls"))
        return nullptr;
    if (std::strcmp(s, "_Z20getApplicationScreenv") == 0)
        return (void *)screen;
    if (std::strstr(s, "_M_release"))
        return (void *)release;
    if (std::strstr(s, "getResourceManager"))
        return (void *)manager;
    if (std::strstr(s, "tryAcquireResource"))
        return (void *)acquire;
    if (std::strstr(s, "acquireResourceDictionary"))
        return (void *)root;
    if (std::strstr(s, "findDictionary"))
        return (void *)find;
    if (std::strstr(s, "isLoaded"))
        return (void *)loaded;
    if (std::strcmp(s, "__dynamic_cast") == 0)
        return (void *)cast;
    if (std::strstr(s, "getFinalValueSource"))
        return (void *) final;
    if (std::strstr(s, "c_strEv"))
        return (void *)cstr;
    if (std::strstr(s, "4sizeEv"))
        return (void *)size;
    if (std::strstr(s, "beginUrls"))
        return (void *)begin;
    if (std::strstr(s, "endUrls"))
        return (void *)end;
    if (std::strstr(s, "SelectedDictionaryProperty"))
        return &property;
    if (std::strstr(s, "_ZTI"))
        return &type;
    return nullptr;
}
int main(int argc, char **argv) {
    assert(argc == 2);
    const char *scenario = argv[1];
    runode.value.size    = std::strlen(runode.value.data);
    missing_method       = std::strcmp(scenario, "missing-method") == 0;
    const auto *api      = vbc_stock_locale_host_v2();
    assert(api->abi == 2);
    auto preparation = api->prepare(VBC_LOCALE_GAUGE);
    if (missing_method) {
        assert(preparation == VBC_LOCALE_UNSUPPORTED);
        return 0;
    }
    assert(preparation == VBC_LOCALE_OK);
    if (std::strcmp(scenario, "missing-key") == 0)
        dictionaries[2].head = nullptr;
    if (std::strcmp(scenario, "bad-format") == 0) {
        runode.value.data = u8"Скорость %s";
        runode.value.size = std::strlen(runode.value.data);
    }
    if (std::strcmp(scenario, "han") == 0) {
        runode.value.data = u8"速度 %d";
        runode.value.size = std::strlen(runode.value.data);
    }
    if (std::strcmp(scenario, "off-ui") == 0)
        ui = false;
    if (std::strcmp(scenario, "missing-source") == 0)
        missing_source = true;
    if (std::strcmp(scenario, "stale-origin") == 0)
        changed = true;
    if (std::strcmp(scenario, "cycle") == 0)
        runode.next = &runode;
    if (std::strcmp(scenario, "waiting-identity") == 0)
        identity = -1;
    if (std::strcmp(scenario, "provider-unready") == 0)
        provider = false;
    VbcStockLocaleSnapshotV2 receipt = {};
    receipt.size                     = sizeof(receipt);
    auto result                      = api->observe(&receipt);
    if (std::strcmp(scenario, "waiting-identity") == 0 ||
        std::strcmp(scenario, "provider-unready") == 0) {
        assert(result == VBC_LOCALE_WAITING_IDENTITY && acquired == 0);
        return 0;
    }
    if (std::strcmp(scenario, "success") == 0) {
        assert(result == VBC_LOCALE_OK);
        assert(receipt.english_entries == 1 && receipt.russian_entries == 1 &&
               receipt.matched_entries == 1);
        assert(receipt.dictionary_identity[2] == (uintptr_t)&dictionaries[2]);
        // Same dictionary objects and same origin epoch must not conceal a content mutation.
        runode.value.data = u8"Скорость %s";
        runode.value.size = std::strlen(runode.value.data);
        receipt.size      = sizeof(receipt);
        assert(api->observe(&receipt) != VBC_LOCALE_OK && !receipt.screen_identity);
    } else {
        assert(result != VBC_LOCALE_OK);
        assert(!receipt.screen_identity);
    }
    assert(acquired == released);
}
