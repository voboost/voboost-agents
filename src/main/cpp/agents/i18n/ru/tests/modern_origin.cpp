#include <cassert>
#include <cstring>
#include <stdexcept>
#ifndef MODERN_ORIGIN_SOURCE
#define MODERN_ORIGIN_SOURCE "../../../../voboost-inject/cluster/service/i18n_modern_origin.cpp"
#endif
#include MODERN_ORIGIN_SOURCE
extern "C" void test_destroy(void *) __asm__("_ZN5kanzi18ResourceDictionaryD1Ev");
static int      mode, calls;
static int      resource_objects[3];
static int      manager_object, file_object, domain_object;
static void    *current_file(const void *, View, size_t index) {
    return index == 0 ? &file_object : nullptr;
}
static int published() {
    VbcLoadedOrigin receipt{};
    return vbc_i18n_resource_origin((uintptr_t)&manager_object, (uintptr_t)&file_object, &receipt);
}
extern "C" unsigned pthread_self() {
    return 1;
}
extern "C" int vbc_host_ui_ready() {
    return 1;
}
static void  ctor(void *, void *, void *) {}
static void  url(void *, View) {}
static void *cast_resource(void *p, const void *, const void *, long) {
    return p;
}
static Shared load(void *, View, void *, void *, void *) {
    const char *u     = (mode == 3)   ? "kzb://project/chinese"
                        : (mode == 4) ? "kzb://project/russian"
                                      : "kzb://project/english";
    std::size_t index = mode == 3 ? 1 : mode == 4 ? 2 : 0;
    vbc_modern_url_export(&resource_objects[index], u, std::strlen(u));
    return {&resource_objects[index], &domain_object};
}
static void add(void *, View) {
    ++calls;
    vbc_modern_ctor_export(&file_object, &domain_object, nullptr);
    if (mode != 2) {
        auto object = vbc_modern_load_export(&domain_object, "english", 7, &file_object, nullptr,
                                             nullptr);
        (void)object;
    }
    if (mode == 0 || mode == 1) {
        int saved = mode;
        mode      = 3;
        {
            auto o = vbc_modern_load_export(&domain_object, "chinese", 7, &file_object, nullptr,
                                            nullptr);
            (void)o;
        }
        mode = 4;
        {
            auto o = vbc_modern_load_export(&domain_object, "russian", 7, &file_object, nullptr,
                                            nullptr);
            (void)o;
        }
        mode = saved;
    }
    if (mode == 1)
        throw std::runtime_error("OEM original failure");
}
extern "C" void *vbc_host_resolve(const char *, const char *name) {
    if (std::strstr(name, "getKzbFile"))
        return (void *)current_file;
    if (!std::strcmp(name, add_name))
        return (void *)add;
    if (!std::strcmp(name, ctor_name))
        return (void *)ctor;
    if (!std::strcmp(name, load_name))
        return (void *)load;
    if (!std::strcmp(name, url_name))
        return (void *)url;
    if (!std::strcmp(name, "__dynamic_cast"))
        return (void *)cast_resource;
    if (!std::strncmp(name, "_ZTI", 4))
        return &domain_object;
    return nullptr;
}
int main() {
    mode = 1;
    try {
        vbc_modern_add_export(&manager_object, "/real.kzb", 9);
        assert(false);
    } catch (const std::runtime_error &) {}
    assert(calls == 1 && !published() && pending == nullptr);
    mode = 2;
    vbc_modern_add_export(&manager_object, "/real.kzb", 9);
    assert(calls == 2 && !published()); // pointer reuse cannot resurrect failed attempt
    mode = 0;
    vbc_modern_add_export(&manager_object, "/real.kzb", 9);
    assert(calls == 3 && published());
    test_destroy(&resource_objects[0]);
    int before = published();
    assert(before == 0);
    mode = 2;
    vbc_modern_add_export(&manager_object, "/real.kzb", 9);
    assert(published() == before);
    mode = 0;
    vbc_modern_add_export(&manager_object, "/real.kzb", 9);
    assert(published());
    for (unsigned i = 0; i < 65; ++i)
        factory_receipt((uintptr_t)&file_object, 0x10000 + i * 8);
    assert(!published());
}
