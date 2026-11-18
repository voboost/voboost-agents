#include "i18n_resource_origin.h"
#include <cassert>
#include <cstring>
#include <stdexcept>
extern "C" void                 *
test_open_export(void *, const char *,
                                 size_t) __asm__("_ZN5kanzi15ResourceManager20addDirectoryFromFileEN5boost17basic_"
                                                 "string_viewIcSt11char_traitsIcEEE");
extern "C" void test_bind_export(void *, const void *, const char *,
                                 size_t) __asm__("_ZN5kanzi8Resource6setKZBEPK18KzuBinaryDirectoryN"
                                                 "5boost17basic_string_viewIcSt11char_traitsIcEEE");
extern "C" void test_remove_export(void *, void *) __asm__(
        "_ZN5kanzi15ResourceManager15removeDirectoryEP18KzuBinaryDirectory");
namespace {
struct View {
    const char *data;
    size_t      size;
};
static bool        fail, detached, self_resolve, off_ui, revoke_during_lookup;
static unsigned    removed;
static void        bind(void *, const void *, View) {}
static const char *name(const void *) {
    return "gauge";
}
static void *open(void *, View) {
    const char *names[] = {"Locales/english", "Locales/chinese", "Locales/russian"};
    for (unsigned i = 0; i < 3; ++i)
        vbc_i18n_resource_set_kzb((void *)(uintptr_t)(10 + i), (void *)2, names[i],
                                  std::strlen(names[i]));
    if (fail)
        throw std::runtime_error("OEM failure");
    return (void *)2;
}
static void remove(void *, void *) {
    ++removed;
}
static void *directory(const void *manager, View project) {
    assert(manager == (void *)1);
    assert(project.size == 5 && std::memcmp(project.data, "gauge", 5) == 0);
    if (revoke_during_lookup) {
        revoke_during_lookup = false;
        vbc_i18n_remove_directory((void *)1, (void *)2);
    }
    return detached ? nullptr : (void *)2;
}
} // namespace
extern "C" int vbc_host_ui_ready() {
    return !off_ui;
}
extern "C" void *vbc_host_resolve(const char *, const char *symbol) {
    if (std::strstr(symbol, "addDirectoryFromFile"))
        return self_resolve ? (void *)test_open_export : (void *)open;
    if (std::strstr(symbol, "setKZB"))
        return self_resolve ? (void *)test_bind_export : (void *)bind;
    if (std::strstr(symbol, "GetName"))
        return (void *)name;
    if (std::strstr(symbol, "removeDirectory"))
        return self_resolve ? (void *)test_remove_export : (void *)remove;
    if (std::strstr(symbol, "getDirectory"))
        return (void *)directory;
    return nullptr;
}
int main() {
    const char     *path = "/usr/share/theme/0/gauge_normal.kzb";
    VbcLoadedOrigin receipt;
    self_resolve = true;
    assert(!vbc_i18n_directory_from_file((void *)1, path, std::strlen(path)));
    vbc_i18n_resource_set_kzb((void *)10, (void *)2, "Locales/english", 15);
    vbc_i18n_remove_directory((void *)1, (void *)2);
    assert(!removed);
    self_resolve = false;
    fail         = true;
    try {
        vbc_i18n_directory_from_file((void *)1, path, std::strlen(path));
        assert(false);
    } catch (const std::runtime_error &) {}
    assert(!vbc_i18n_resource_origin(1, 2, &receipt));
    fail = false;
    assert(vbc_i18n_directory_from_file((void *)1, path, std::strlen(path)) == (void *)2);
    assert(vbc_i18n_resource_origin(1, 2, &receipt));
    assert(receipt.bindings[2].resource == 12);
    assert(std::strcmp(receipt.source, path) == 0);
    off_ui = true;
    assert(!vbc_i18n_resource_origin(1, 2, &receipt));
    off_ui = false;
    assert(!vbc_i18n_resource_origin(3, 2, &receipt));
    detached = true;
    assert(!vbc_i18n_resource_origin(1, 2, &receipt));
    detached             = false;
    revoke_during_lookup = true;
    assert(!vbc_i18n_resource_origin(1, 2, &receipt));
    assert(removed == 1);
    assert(!vbc_i18n_resource_origin(1, 2, &receipt));
}

extern "C" void vbc_i18n_modern_dictionary_removed(uintptr_t) {}
