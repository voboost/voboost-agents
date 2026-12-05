#ifndef VOBOOST_MINIMALIST_KANZI_POINT_SCENE_H
#define VOBOOST_MINIMALIST_KANZI_POINT_SCENE_H

#include "point_scene.h"

namespace minimalist {

class KanziPointScene {
  public:
    KanziPointScene()                                   = default;
    KanziPointScene(const KanziPointScene &)            = delete;
    KanziPointScene &operator=(const KanziPointScene &) = delete;

    // The caller must already identify the raised Minimalist theme. Keep the
    // discovered OEM objects pinned until release, and call only on the UI thread.
    // discover also reads the stock OEM display-theme record of this process and
    // refuses every other display; no theme or panel position is written.
    bool        discover(const VbcHostV2 &host) noexcept;
    // The stock Point builds a theme root through kzuPrefabTemplateInstantiate and
    // attaches it only after that call returns. The root is the borrowed pair of
    // the returned NodeSharedPtr: the OEM keeps it alive for the whole call.
    // accepts proves the raised Minimalist structure without changing any state;
    // adopt then pins the root and its stock nodes until release. Both read the
    // stock display-theme record and refuse every other display.
    bool        accepts(const VbcHostV2 &host, const NativeShared &root) noexcept;
    bool        adopt(const VbcHostV2 &host, const NativeShared &root) noexcept;
    const char *discovery_failure() const noexcept {
        return discovery_failure_;
    }
    const void *screen() const noexcept {
        return screen_.node;
    }
    // A Kanzi object of the current scene for domain checks: the attached Screen,
    // or the OEM root while the scene came from the root build.
    const void *anchor() const noexcept {
        return screen_.owner ? screen_.node : stock_[Point].node;
    }
    const PointSceneNodes &nodes() const noexcept {
        return nodes_;
    }

    // Prepare fresh detached branches. CompactPrefabs retains them through release.
    bool prepare(const CompactNodes &compact) noexcept;
    bool set_attached(void *parent, const NativeShared &node, bool add) noexcept;
    // Prove the stock display, ownership and the live #point alias. The caller must
    // also prove the replacement's presentation before suppressing stock graphics.
    bool is_current() const noexcept;
    bool readback() const noexcept;
    bool release() noexcept;

  private:
    using Release = void (*)(void *) noexcept;
    struct Methods {
        // Appthemmgr::getTheme copies the OEM display-theme record into the caller's
        // buffer under the OEM mutex; its first field is the display ID. The OEM
        // call may raise, so every caller runs inside its own try block.
        void (*theme)(void *);
        NativeSharedResult (*screen)();
        NativeSharedResult (*root)(const void *);
        bool (*named)(const void *, NativeStringView);
        bool (*attached)(const void *);
        bool (*visible)(const void *);
        void *(*parent)(const void *);
        void *(*lookup)(void *, NativeStringView);
        size_t (*count)(const void *);
        NativeSharedResult (*child)(const void *, size_t);
        bool (*has_child)(const void *, const void *);
        void (*insert)(void *, size_t, const NativeShared *);
        void (*remove)(void *, const void *);
        void (*set_parent)(void *, void *);
        void *(*cast)(const void *, const void *, const void *, ptrdiff_t);
        bool (*upcast)(const void *, const void *, void **);
        const void *node_type, *node2d_type, *empty_type;
        Release     release;
    };
    enum Stock {
        RootPage,
        MainPoint,
        Point,
        All,
        Animation,
        Speed,
        SpeedBackground,
        Power,
        PowerBackground,
        Navigation,
        SpeedLimit,
        StockCount
    };

    bool         resolve(const VbcHostV2 &host) noexcept;
    NativeShared find_child(void *parent, NativeStringView name) const;
    void        *as_node2d(const void *node) const;
    bool         raised() const;
    // Parent links of the pinned nodes from `first` down; an adopted root is
    // verified without the attached flags, because the OEM attaches it later.
    bool links_current(unsigned first) const;
    // Validates the detached OEM root and fills the pins from Point down. The
    // caller owns the pins, including the borrowed pair at Point.
    bool walk_detached(const NativeShared &root, NativeShared *pins);
    bool         current() const;
    bool         normal() const;
    bool         layout_current() const;
    void         drop_pins() noexcept;

    const char *discovery_failure_ = nullptr;
    Methods api_{};
    void *(*resolver_)(const char *, const char *) = nullptr;
    int (*ui_ready_)()                             = nullptr;
    NativeShared    screen_{};
    NativeShared    stock_[StockCount]{};
    PointSceneNodes nodes_{};
    // The scene came from the OEM root build: its bindings and attachment follow
    // after the edit, so stock visibility is not a precondition.
    bool detached_ = false;
};

} // namespace minimalist

#endif
