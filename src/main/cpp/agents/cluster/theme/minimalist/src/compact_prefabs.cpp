#include "compact_prefabs.h"
#include "private_kzb.h"

#if defined(VOBOOST_QNX_BARE_LINK) || defined(__QNXNTO__)
#include "../../../../i18n/ru/src/exception_forward.h"
#endif

namespace minimalist {
namespace {
constexpr char kanzi[] = "/lib64/libkzcoreui.so";
constexpr char gnu[]   = "/usr/lib64/libstdc++.so.6";

template <size_t N> constexpr NativeStringView view(const char (&text)[N]) {
    return {text, N - 1};
}

bool matches(const char *name, NativeStringView expected) {
    if (!name) {
        return false;
    }
    for (size_t i = 0; i < expected.size; ++i) {
        if (name[i] != expected.data[i]) {
            return false;
        }
    }
    return name[expected.size] == '\0';
}

constexpr auto             project    = view(private_project);
constexpr NativeStringView branches[] = {view("power"), view("powerMode")};
static_assert(sizeof(branches) / sizeof(*branches) == compact_branches);

NativeStringView branch_url(NativeStringView name, char (&output)[96]) {
    constexpr auto protocol = view("kzb://");
    constexpr auto folder   = view("/Prefabs/point/point/all/");
    static_assert(protocol.size + project.size + folder.size + sizeof("powerMode") <= 96);
    const NativeStringView parts[] = {protocol, project, folder, name};
    size_t                 length  = 0;
    for (const auto &part : parts) {
        for (size_t i = 0; i < part.size; ++i) {
            output[length++] = part.data[i];
        }
    }
    output[length] = '\0';
    return {output, length};
}
} // namespace

bool CompactPrefabs::resolve_methods(const VbcHostV2 &host) noexcept {
    if (resolver_) {
        return resolver_ == host.resolve && ui_ready_ == host.ui_ready;
    }

#if defined(VOBOOST_QNX_BARE_LINK) || defined(__QNXNTO__)
    if (vbc_i18n_exception_prepare(host.resolve) != 0) {
        return false;
    }
#endif

    Methods api{};
#define RESOLVE(field, library, symbol)                                                            \
    api.field = reinterpret_cast<decltype(api.field)>(host.resolve(library, symbol));              \
    if (!api.field) {                                                                              \
        return false;                                                                              \
    }
    RESOLVE(application_domain, nullptr, "_Z20getApplicationDomainv");
    RESOLVE(object_domain, kanzi, "_ZNK5kanzi6Object9getDomainEv");
    RESOLVE(resource_manager, kanzi, "_ZNK5kanzi6Domain18getResourceManagerEv");
    RESOLVE(memory_manager, kanzi, "_ZNK5kanzi15ResourceManager16getMemoryManagerEv");
    RESOLVE(find_directory, kanzi,
            "_ZNK5kanzi15ResourceManager12getDirectoryEN5boost17basic_string_viewIcSt11char_traits"
            "IcEEE");
    RESOLVE(create_directory, kanzi,
            "_Z34kzuBinaryDirectoryCreateFromMemoryPK16KzcMemoryManagerPKhjPP18KzuBinaryDirectory"
            "PP15KzuBinarySource");
    RESOLVE(directory_name, kanzi, "_Z25kzuBinaryDirectoryGetNamePK18KzuBinaryDirectory");
    RESOLVE(add_directory, kanzi, "_ZN5kanzi15ResourceManager12addDirectoryEP18KzuBinaryDirectory");
    RESOLVE(remove_directory, kanzi,
            "_ZN5kanzi15ResourceManager15removeDirectoryEP18KzuBinaryDirectory");
    RESOLVE(destroy_directory, kanzi, "_Z24kzuBinaryDirectoryDeleteP18KzuBinaryDirectory");
    RESOLVE(acquire, kanzi,
            "_ZN5kanzi15ResourceManager15acquireResourceINS_18PrefabTemplateNodeEEESt10shared_"
            "ptrIT_"
            "EN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    RESOLVE(template_type, kanzi,
            "_Z34kzuPrefabTemplateNodeGetObjectTypePKN5kanzi18PrefabTemplateNodeE");
    RESOLVE(empty_metaclass, kanzi, "_ZN5kanzi11EmptyNode2D18getStaticMetaclassEv");
    RESOLVE(instantiate, kanzi,
            "_Z32kzuPrefabTemplateNodeInstantiatePN5kanzi18PrefabTemplateNodeESt10shared_ptrINS_4"
            "NodeEE");
    RESOLVE(parent, kanzi, "_ZNK5kanzi4Node9getParentEv");
    RESOLVE(attached, kanzi, "_ZNK5kanzi4Node10isAttachedEv");
    RESOLVE(named, kanzi,
            "_ZNK5kanzi4Node7isNamedEN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    RESOLVE(node_type, kanzi, "_ZTIN5kanzi4NodeE");
    RESOLVE(empty_type, kanzi, "_ZTIN5kanzi11EmptyNode2DE");
    RESOLVE(cast, gnu, "__dynamic_cast");
    RESOLVE(release, gnu, "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv");
#undef RESOLVE
    methods_  = api;
    resolver_ = host.resolve;
    ui_ready_ = host.ui_ready;
    return true;
}

void CompactPrefabs::clear_mount() noexcept {
    retained_bytes_ = nullptr;
    retained_size_  = 0;
    directory_      = nullptr;
    manager_        = nullptr;
    mounted_        = false;
}

void CompactPrefabs::rollback_mount() noexcept {
    // Before any resource is acquired the directory can be deleted once we have proved
    // the manager no longer indexes it. If an OEM call fails during rollback, retain it.
    if (!directory_) {
        return;
    }
    try {
        if (methods_.find_directory(manager_, project) == directory_) {
            methods_.remove_directory(manager_, directory_);
        }
        if (methods_.find_directory(manager_, project) != directory_ &&
            methods_.destroy_directory(directory_) == 0) {
            clear_mount();
        }
    } catch (...) {
        return;
    }
}

bool CompactPrefabs::mount(void *manager, unsigned char *bytes, size_t size) noexcept {
    try {
        if (retained_bytes_) {
            return mounted_ && retained_bytes_ == bytes && retained_size_ == size &&
                   manager_ == manager && methods_.find_directory(manager, project) == directory_;
        }
        if (methods_.find_directory(manager, project)) {
            return false;
        }
        const void *memory = methods_.memory_manager(manager);
        if (!memory || !prepare_private_kzb(bytes, size)) {
            return false;
        }

        manager_         = manager;
        retained_bytes_  = bytes;
        retained_size_   = size;
        void     *source = nullptr;
        const int result = methods_.create_directory(memory, bytes, static_cast<uint32_t>(size),
                                                     &directory_, &source);
        if (!directory_ && !source) {
            clear_mount();
            return false;
        }
        if (result == 0 && directory_ && source &&
            matches(methods_.directory_name(directory_), project)) {
            // addDirectory registers the directory and then loads its metadata. It can
            // throw after insertion, so its exception follows the same rollback path.
            methods_.add_directory(manager, directory_);
            if (methods_.find_directory(manager, project) == directory_) {
                mounted_ = true;
                return true;
            }
        }
    } catch (...) {
        if (mounted_) {
            return false;
        }
    }
    rollback_mount();
    return false;
}

void CompactPrefabs::release_references() noexcept {
    NativeShared *nodes[] = {&nodes_.right.power, &nodes_.right.drive_mode};
    for (size_t i = compact_branches; i > 0; --i) {
        auto &node = *nodes[i - 1];
        if (node.owner) {
            methods_.release(node.owner);
        }
        node = {};
    }
    for (size_t i = compact_branches; i > 0; --i) {
        auto &prefab = templates_[i - 1];
        if (prefab.owner) {
            methods_.release(prefab.owner);
        }
        prefab = {};
    }
}

bool CompactPrefabs::release() noexcept {
    if (!nodes_.right.power.owner) {
        return true;
    }
    if (!ui_ready_ || ui_ready_() != 1) {
        return false;
    }
    const NativeShared *nodes[] = {&nodes_.right.power, &nodes_.right.drive_mode};
    try {
        for (auto node : nodes) {
            if (methods_.parent(node->node) || methods_.attached(node->node)) {
                return false;
            }
        }
    } catch (...) {
        return false;
    }
    release_references();
    return true;
}

bool CompactPrefabs::prepare_stock(const VbcHostV2 &host, const void *screen) noexcept {
    if (nodes_.right.power.owner || host.abi != VBC_HOST_ABI_V2 || host.size < sizeof(host) ||
        !host.resolve || !host.ui_ready || host.ui_ready() != 1 || !screen) {
        return false;
    }
    if (retained_bytes_) {
        return prepare(host, screen, retained_bytes_, retained_size_);
    }

    constexpr char libc[] = "/lib64/libc.so.4";
    auto open_file = reinterpret_cast<int (*)(const char *, int, ...)>(host.resolve(libc, "open"));
    auto seek_file = reinterpret_cast<int64_t (*)(int, int64_t, int)>(host.resolve(libc, "lseek"));
    auto read_file = reinterpret_cast<ptrdiff_t (*)(int, void *, size_t)>(host.resolve(libc, "read"));
    auto close_file = reinterpret_cast<int (*)(int)>(host.resolve(libc, "close"));
    auto allocate = reinterpret_cast<void *(*)(size_t)>(host.resolve(libc, "malloc"));
    auto deallocate = reinterpret_cast<void (*)(void *)>(host.resolve(libc, "free"));
    if (!open_file || !seek_file || !read_file || !close_file || !allocate || !deallocate) {
        return false;
    }

    int fd = open_file("/usr/share/theme/3/point_normal_drop.kzb", 0);
    if (fd < 0) {
        return false;
    }
    const auto length = seek_file(fd, 0, 2);
    if (length <= 0 || static_cast<uint64_t>(length) > maximum_kzb_bytes ||
        seek_file(fd, 0, 0) != 0) {
        close_file(fd);
        return false;
    }
    const auto size = static_cast<size_t>(length);
    auto *bytes = static_cast<unsigned char *>(allocate(size));
    size_t used = 0;
    if (bytes) {
        while (used < size) {
            const auto count = read_file(fd, bytes + used, size - used);
            if (count <= 0 || static_cast<size_t>(count) > size - used) {
                break;
            }
            used += static_cast<size_t>(count);
        }
    }
    const int closed = close_file(fd);
    const bool ready = bytes && used == size && closed == 0 && prepare(host, screen, bytes, size);
    if (bytes && !retains(bytes)) {
        deallocate(bytes);
    }
    return ready;
}

bool CompactPrefabs::prepare(const VbcHostV2 &host, const void *screen, unsigned char *bytes,
                             size_t size) noexcept {
    if (nodes_.right.power.owner || host.abi != VBC_HOST_ABI_V2 || host.size < sizeof(host) ||
        !host.resolve || !host.ui_ready || host.ui_ready() != 1 || !screen || !bytes ||
        size == 0 || size > maximum_kzb_bytes || !resolve_methods(host)) {
        return false;
    }
    try {
        const void *domain = methods_.application_domain();
        if (!domain || methods_.object_domain(screen) != domain) {
            return false;
        }
        void       *manager = methods_.resource_manager(domain);
        const void *type    = methods_.empty_metaclass();
        if (!manager || !type || !mount(manager, bytes, size)) {
            return false;
        }

        NativeShared      *nodes[] = {&nodes_.right.power, &nodes_.right.drive_mode};
        const NativeShared no_root{};
        for (size_t i = 0; i < compact_branches; ++i) {
            char  url[96];
            auto &prefab = templates_[i];
            prefab       = methods_.acquire(manager, branch_url(branches[i], url)).value;
            if (!prefab.node || !prefab.owner || methods_.template_type(prefab.node) != type) {
                release_references();
                return false;
            }
            auto &node = *nodes[i];
            node       = methods_.instantiate(prefab.node, &no_root).value;
            if (!node.node || !node.owner ||
                methods_.cast(node.node, methods_.node_type, methods_.empty_type, 0) != node.node ||
                methods_.parent(node.node) || methods_.attached(node.node) ||
                !methods_.named(node.node, branches[i])) {
                release_references();
                return false;
            }
        }
        return true;
    } catch (...) {
        release_references();
        return false;
    }
}

} // namespace minimalist
