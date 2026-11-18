#include "dictionary_reader.h"
#include "voboost_locale_object_host_v1.h"
#include <cassert>
#include <cstring>
#include <stdexcept>
#include <string>
extern "C" const VbcLocaleDictionaryReaderV1 *vbc_locale_dictionary_reader_v1();
namespace {
struct View {
    const char *data;
    size_t      size;
};
struct Shared {
    void *object, *owner;
    ~Shared() {}
};
struct Pair {
    void *object, *owner;
};
static unsigned char screen_object[16], root_object[16], selector_object[64], selected_object[16],
        other_object[16];
static void             *property_descriptor = root_object;
static int               dict_type, selector_type, resource_type;
static Pair              selected{selected_object, &dict_type};
static unsigned          releases, acquisitions;
static bool              ready = true, loaded_ok = true, throw_find, wrong_screen, malformed;
static VbcLocaleResultV1 observation = VBC_LOCALE_OK;
static Shared            screen() {
    return {wrong_screen ? other_object : screen_object, screen_object};
}
static void release(void *) {
    ++releases;
}
static int ui_ready() {
    return ready;
}
static VbcLocaleResultV1 prepare(VbcLocaleOwnerV1 owner) {
    assert(owner == VBC_LOCALE_POINT);
    return observation;
}
static VbcLocaleResultV1 observe(VbcLocaleOwnerV1 owner, VbcLocaleObservationV1 *out) {
    assert(owner == VBC_LOCALE_POINT);
    out->screen_identity = reinterpret_cast<uintptr_t>(screen_object);
    out->capabilities    = VBC_LOCALE_CAN_OBSERVE;
    if (malformed)
        std::memset(out->locale, 'x', sizeof(out->locale));
    else
        std::strcpy(out->locale, "russian");
    return observation;
}
static const VbcLocaleHostV1 *entry() {
    static VbcLocaleHostV1 api = {1, sizeof(api), observe, prepare};
    return &api;
}
static Shared acquire_dictionary(void *node) {
    assert(node == screen_object);
    ++acquisitions;
    return {root_object, root_object};
}
static Shared find_dictionary(const void *root, View name) {
    assert(root == root_object && name.size == 7 && std::string(name.data, name.size) == "Locales");
    if (throw_find)
        throw std::runtime_error("resource unavailable");
    return {selector_object, selector_object};
}
static void *cast(const void *object, const void *source, const void *target, ptrdiff_t hint) {
    assert(hint == 0);
    if (source == &dict_type) {
        assert(target == &selector_type && object == selector_object);
    } else {
        assert(source == &resource_type && target == &dict_type);
    }
    return const_cast<void *>(object);
}
static const void *value(const void *object, void *descriptor) {
    assert(object == selector_object + 24 && descriptor == property_descriptor);
    return &selected;
}
static void *manager(const void *object) {
    assert(object == screen_object);
    return root_object;
}
static Shared acquire_resource(void *object, View name) {
    assert(object == root_object &&
           std::string(name.data, name.size) == "kzb://gauge/Locales/russian");
    return {selected_object, selected_object};
}
static bool loaded(const void *object) {
    assert(object == selected_object);
    return loaded_ok;
}
static void *property_object(VbcLocaleObjectKindV1 kind, void *p) {
    assert(kind == VBC_LOCALE_DICTIONARY_SELECTOR_OBJECT && p == selector_object);
    return static_cast<unsigned char *>(p) + 24;
}
static const void *object_descriptor(VbcLocaleObjectKindV1) {
    return &property_descriptor;
}
static int prepare_current() {
    return 1;
}
static uint32_t current_owner() {
    return VBC_LOCALE_POINT;
}
static const VbcLocaleObjectHostV1 *object_entry() {
    static const VbcLocaleObjectHostV1 a = {
            1,       sizeof(a), property_object, object_descriptor, prepare_current, current_owner,
            ui_ready};
    return &a;
}
static void *resolve(const char *, const char *name) {
    if (!std::strcmp(name, "vbc_locale_object_host_v1"))
        return (void *)object_entry;
    if (std::strcmp(name, "vbc_locale_host_v1") == 0)
        return (void *)entry;
    if (std::strcmp(name, "_Z20getApplicationScreenv") == 0)
        return (void *)screen;
    if (std::strstr(name, "_M_release"))
        return (void *)release;
    if (std::strstr(name, "acquireResourceDictionary"))
        return (void *)acquire_dictionary;
    if (std::strstr(name, "findDictionary"))
        return (void *)find_dictionary;
    if (std::strcmp(name, "__dynamic_cast") == 0)
        return (void *)cast;
    if (std::strstr(name, "getFinalValueSource"))
        return (void *)value;
    if (std::strstr(name, "getResourceManager"))
        return (void *)manager;
    if (std::strstr(name, "tryAcquireResource"))
        return (void *)acquire_resource;
    if (std::strstr(name, "isLoaded"))
        return (void *)loaded;
    if (std::strcmp(name, "_ZTIN5kanzi18ResourceDictionaryE") == 0)
        return &dict_type;
    if (std::strcmp(name, "_ZTIN5kanzi26ResourceDictionarySelectorE") == 0)
        return &selector_type;
    if (std::strcmp(name, "_ZTIN5kanzi8ResourceE") == 0)
        return &resource_type;
    assert(std::strstr(name, "SelectedDictionaryProperty"));
    return &property_descriptor;
}
} // namespace
int main() {
    const auto *api  = vbc_locale_dictionary_reader_v1();
    VbcHostV2   host = {};
    host.abi         = 2;
    host.size        = sizeof(host);
    host.resolve     = resolve;
    host.ui_ready    = ui_ready;
    assert(api->initialize(nullptr));
    assert(!api->initialize(&host));
    VbcLocaleDictionaryObservationV1 out = {};
    out.size                             = sizeof(out);
    const char *uri                      = "kzb://gauge/Locales/russian";
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_OK &&
           out.dictionary_verified == 1);
    assert(api->resources_ready(VBC_VIEW_LOCALE_RU, uri) == VBC_LOCALE_OK);
    assert(out.dictionary_identity == reinterpret_cast<uintptr_t>(selected_object));
    assert(std::strcmp(out.resource_uri, uri) == 0 && releases == 6);
    // Node.Locale remains Russian while the actual selected resource is wrong.
    selected.object = other_object;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_READBACK_FAILED &&
           out.dictionary_verified == 0);
    assert(out.dictionary_identity == 0 && out.resource_uri[0] == 0);
    selected.object = selected_object;
    loaded_ok       = false;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_READBACK_FAILED &&
           out.dictionary_verified == 0);
    loaded_ok        = true;
    ready            = false;
    const auto prior = acquisitions;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_WAITING_UI &&
           acquisitions == prior);
    ready       = true;
    observation = VBC_LOCALE_WAITING_IDENTITY;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_WAITING_IDENTITY &&
           acquisitions == prior);
    observation = VBC_LOCALE_OK;
    malformed   = true;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_READBACK_FAILED);
    malformed    = false;
    wrong_screen = true;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_WAITING_UI);
    wrong_screen      = false;
    throw_find        = true;
    const auto before = releases;
    assert(api->observe(VBC_VIEW_LOCALE_RU, uri, &out) == VBC_LOCALE_READBACK_FAILED &&
           releases == before + 3);
    throw_find = false;
    for (const char *invalid :
         {"file:///russian", "kzb://gauge/Locales/english", "kzb://gauge/Locales/russian\n"})
        assert(api->observe(VBC_VIEW_LOCALE_RU, invalid, &out) == VBC_LOCALE_UNSUPPORTED &&
               out.dictionary_verified == 0);
}
