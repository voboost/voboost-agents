#include "voboost_locale_object_host_v1.h"
#include <cassert>
#include <cstddef>
#include <cstring>
#include <string>
extern "C" int                          vbc_locale_object_probe_prepare();
extern "C" const VbcLocaleObjectHostV1 *vbc_locale_object_host_v1();
namespace {
struct Shared {
    void *object, *owner;
    ~Shared() {}
};
struct View {
    const char *data;
    size_t      size;
};
alignas(void *) unsigned char screen_data[128], selector_data[128], root_data[32], locale_desc[32],
        selected_desc[32];
void *tables[3][4]{};
struct Type {
    const void *vptr;
    const char *name;
} types[8];
void       *locale_slot = locale_desc, *selected_slot = selected_desc;
bool        ui       = true, wrong_desc, upcast_fail;
bool        provider = true, attached_value = true;
unsigned    resolves;
std::string throwing;
int         identity = 1;
unsigned    pins, releases, upcasts;
const char *missing;
Shared      pin(void *p) {
    ++pins;
    return {p, p};
}
Shared screen() {
    if (throwing == "screen")
        throw 1;
    return pin(screen_data);
}
void release(void *) {
    ++releases;
}
Shared root(void *p) {
    assert(p == screen_data);
    return pin(root_data);
}
Shared find(const void *p, View v) {
    if (throwing == "find")
        throw 1;
    assert(p == root_data && v.size == 7);
    return pin(selector_data);
}
void *cast(const void *p, const void *source, const void *target, ptrdiff_t) {
    if (throwing == "cast")
        throw 1;
    if (source == &types[2] && target == &types[1])
        return p == selector_data ? selector_data : nullptr;
    assert(source == &types[4]);
    if (wrong_desc)
        return nullptr;
    if (target == &types[5] && p == locale_desc)
        return locale_desc;
    if (target == &types[6] && p == selected_desc)
        return selected_desc;
    return nullptr;
}
bool upcast(const void *source, const void *target, void **object) {
    if (throwing == "upcast")
        throw 1;
    if (target == &types[7]) {
        assert(source == &types[0] && *object == screen_data);
        *object = screen_data + 16;
        return true;
    }
    ++upcasts;
    assert(target == &types[3]);
    if (upcast_fail)
        return false;
    if (source == &types[0] && *object == screen_data) {
        *object = screen_data + 32;
        return true;
    }
    if (source == &types[1] && *object == selector_data) {
        *object = selector_data + 24;
        return true;
    }
    return false;
}
bool attached(const void *p) {
    assert(p == screen_data + 16);
    if (throwing == "attached")
        throw 1;
    return attached_value;
}
void callable() {}
} // namespace
extern "C" int vbc_i18n_exception_provider_ready() {
    return provider ? 1 : 0;
}
extern "C" int vbc_host_ui_frame() {
    return ui;
}
extern "C" uint32_t vbc_locale_current_owner() {
    return identity == 1 ? 1 : 0;
}
extern "C" int vbc_locale_prepare_current() {
    return identity;
}
extern "C" int vbc_locale_owner_identity(uint32_t owner) {
    return owner == 1 ? identity : 0;
}
extern "C" void *vbc_host_resolve(const char *, const char *symbol) {
    ++resolves;
    if (missing && std::strstr(symbol, missing))
        return nullptr;
    if (!std::strcmp(symbol, "_Z20getApplicationScreenv"))
        return (void *)screen;
    if (std::strstr(symbol, "_M_release"))
        return (void *)release;
    if (std::strstr(symbol, "acquireResourceDictionary"))
        return (void *)root;
    if (std::strstr(symbol, "findDictionary"))
        return (void *)find;
    if (!std::strcmp(symbol, "__dynamic_cast"))
        return (void *)cast;
    if (std::strstr(symbol, "__do_upcast"))
        return (void *)upcast;
    if (std::strstr(symbol, "isAttached"))
        return (void *)attached;
    const char *names[] = {"_ZTIN5kanzi6ScreenE",
                           "_ZTIN5kanzi26ResourceDictionarySelectorE",
                           "_ZTIN5kanzi18ResourceDictionaryE",
                           "_ZTIN5kanzi14PropertyObjectE",
                           "_ZTIN5kanzi30AbstractPropertyTypeDescriptorE",
                           ("_ZTIN5kanzi22PropertyTypeDescriptorINSt7__cxx1112basic_"
                            "stringIcSt11char_traitsIcESaIcEEEEE"),
                           "_ZTIN5kanzi22PropertyTypeDescriptorISt10shared_ptrINS_8ResourceEEEE",
                           "_ZTIN5kanzi4NodeE"};
    for (unsigned i = 0; i < 8; i++)
        if (!std::strcmp(symbol, names[i]))
            return &types[i];
    const char *vtables[] = {"_ZTVN10__cxxabiv117__class_type_infoE",
                             "_ZTVN10__cxxabiv120__si_class_type_infoE",
                             "_ZTVN10__cxxabiv121__vmi_class_type_infoE"};
    for (unsigned i = 0; i < 3; i++)
        if (!std::strcmp(symbol, vtables[i]))
            return tables[i];
    if (std::strstr(symbol, "LocaleProperty"))
        return &locale_slot;
    if (std::strstr(symbol, "SelectedDictionaryProperty"))
        return &selected_slot;
    if (std::strstr(symbol, "getFinalValueSource") || std::strstr(symbol, "setProperty") ||
        std::strstr(symbol, "c_strEv"))
        return (void *)callable;
    return nullptr;
}
int main(int argc, char **argv) {
    assert(argc == 2);
    std::string mode = argv[1];
    for (unsigned i = 0; i < 8; i++)
        types[i] = {tables[i % 3] + 2, "fixture"};
    if (mode == "missing-method")
        missing = "__do_upcast";
    if (mode == "missing-node-rtti")
        missing = "_ZTIN5kanzi4NodeE";
    if (mode == "missing-rtti")
        missing = "_ZTIN5kanzi14PropertyObjectE";
    if (mode == "wrong-rtti")
        types[3].vptr = screen_data;
    if (mode == "wrong-descriptor")
        wrong_desc = true;
    if (mode == "provider-unready")
        provider = false;
    if (mode == "throw-prepare")
        throwing = "cast";
    bool expected = mode != "missing-method" && mode != "missing-rtti" && mode != "wrong-rtti" &&
                    mode != "wrong-descriptor" && mode != "provider-unready" &&
                    mode != "throw-prepare" && mode != "missing-node-rtti";
    assert((vbc_locale_object_probe_prepare() == 1) == expected);
    if (!expected) {
        assert(!upcasts);
        if (mode == "provider-unready")
            assert(resolves == 0);
        return 0;
    }
    auto api = vbc_locale_object_host_v1();
    assert(api->abi == 1 && api->size == sizeof(*api));
    if (mode.rfind("throw-", 0) == 0) {
        throwing = mode.substr(6);
        assert(!api->property_object(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT, selector_data));
        assert(pins == releases);
        return 0;
    }
    if (mode == "detached-screen")
        attached_value = false;
    if (mode == "provider-lost")
        provider = false;
    if (mode == "stale-descriptor")
        locale_slot = selected_desc;

    if (mode == "off-ui")
        ui = false;
    if (mode == "identity-unready")
        identity = -1;
    if (mode == "upcast-failure")
        upcast_fail = true;
    if (mode == "detached-screen" || mode == "provider-lost" || mode == "stale-descriptor" ||
        mode == "off-ui" || mode == "identity-unready" || mode == "upcast-failure") {
        assert(!api->property_object(VBC_LOCALE_SCREEN_OBJECT, screen_data));
        assert(pins == releases);
        return 0;
    }
    assert(api->property_object(VBC_LOCALE_SCREEN_OBJECT, screen_data) == screen_data + 32);
    assert(api->property_object(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT, selector_data) ==
           selector_data + 24);
    unsigned before = upcasts;
    assert(!api->property_object(VBC_LOCALE_SCREEN_OBJECT, nullptr));
    assert(!api->property_object(VBC_LOCALE_SCREEN_OBJECT, (void *)0x1000));
    assert(!api->property_object(VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT, (void *)0x1000));
    assert(!api->property_object((VbcLocaleObjectKindV1)0, screen_data));
    assert(upcasts == before && pins == releases);
}
