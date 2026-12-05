#ifndef VOBOOST_MINIMALIST_COMPACT_PREFABS_H
#define VOBOOST_MINIMALIST_COMPACT_PREFABS_H

#include "voboost_cluster_v2.h"

namespace minimalist {

// Borrowed GNU shared_ptr representation. CompactPrefabs owns the references.
struct NativeShared {
    void *node  = nullptr;
    void *owner = nullptr;
};

// A nontrivial return forces the AArch64 indirect result. The component releases each owner.
struct NativeSharedResult {
    NativeShared value;
    ~NativeSharedResult() {}
};

static_assert(sizeof(NativeShared) == 2 * sizeof(void *));
static_assert(sizeof(NativeSharedResult) == sizeof(NativeShared));

struct NativeStringView {
    const char *data;
    size_t      size;
};

// Both roots belong to the right block of the same OEM lowered scene.
struct CompactRightBlock {
    NativeShared power;
    NativeShared drive_mode;
};

// The raised Minimalist keeps its stock speed: Point draws the readings and
// Gauge draws the speed ring, so a detached speed branch would duplicate it.
struct CompactNodes {
    CompactRightBlock right;
};

constexpr unsigned compact_branches = 2;

class CompactPrefabs {
  public:
    CompactPrefabs()                                  = default;
    CompactPrefabs(const CompactPrefabs &)            = delete;
    CompactPrefabs &operator=(const CompactPrefabs &) = delete;

    // The resource manager borrows the private KZB. Once retained, bytes must stay valid and
    // unchanged until the owner process exits, including after release() or a failed prepare().
    // A non-retained buffer can be released. Use fresh stock bytes to retry after rollback.
    bool prepare_stock(const VbcHostV2 &host, const void *screen) noexcept;

    bool prepare(const VbcHostV2 &host, const void *screen, unsigned char *bytes,
                 size_t size) noexcept;

    // The embedding agent must detach its nodes before releasing the preparation references.
    // Only the owning UI thread may call these methods.
    bool                release() noexcept;
    const CompactNodes &nodes() const noexcept {
        return nodes_;
    }
    bool retains(const unsigned char *bytes) const noexcept {
        return bytes && retained_bytes_ == bytes;
    }

  private:
    struct Methods {
        const void *(*application_domain)();
        const void *(*object_domain)(const void *);
        void *(*resource_manager)(const void *);
        const void *(*memory_manager)(const void *);
        void *(*find_directory)(const void *, NativeStringView);
        int (*create_directory)(const void *, const unsigned char *, uint32_t, void **, void **);
        const char *(*directory_name)(const void *);
        void (*add_directory)(void *, void *);
        void (*remove_directory)(void *, void *);
        int (*destroy_directory)(void *);
        NativeSharedResult (*acquire)(void *, NativeStringView);
        const void *(*template_type)(const void *);
        const void *(*empty_metaclass)();
        NativeSharedResult (*instantiate)(void *, const NativeShared *);
        const void *(*parent)(const void *);
        bool (*attached)(const void *);
        bool (*named)(const void *, NativeStringView);
        void *(*cast)(const void *, const void *, const void *, ptrdiff_t);
        const void *node_type;
        const void *empty_type;
        void (*release)(void *);
    };

    bool resolve_methods(const VbcHostV2 &host) noexcept;
    bool mount(void *manager, unsigned char *bytes, size_t size) noexcept;
    void rollback_mount() noexcept;
    void clear_mount() noexcept;
    void release_references() noexcept;

    Methods methods_{};
    void *(*resolver_)(const char *, const char *) = nullptr;
    int (*ui_ready_)()                             = nullptr;
    void                *manager_                  = nullptr;
    void                *directory_                = nullptr;
    unsigned char *retained_bytes_           = nullptr;
    size_t               retained_size_            = 0;
    bool                 mounted_                  = false;
    NativeShared         templates_[compact_branches]{};
    CompactNodes         nodes_{};
};

} // namespace minimalist

#endif
