#include "ui_probe_oem.h"
#include "voboost_pw_storage_host_v1.h"
#include <cassert>
#include <cstring>
namespace {
int node_t, node2d_t, screen_t, object_t, empty_t, image_t, abstract_t, shared_t, float_t,
        resource_t, texture_t, brush_t;
unsigned char empty_vtable[272], image_vtable[272];
struct Descriptor {
    int kind;
};
Descriptor image_d = {1}, texture_d = {1}, brush_d = {1}, foreground_d = {1},
           width_d = {2}, height_d = {2};
void      *image_slot = &image_d;
struct Resource {
    int type;
};
Resource off = {1}, white_image = {1}, default_brush = {2}, shadow_brush = {2}, wrong = {9};
struct Node {
    void       *vptr;
    int         kind;
    const char *name;
    Node       *children[3];
    size_t      count;
    Resource   *image;
    Resource   *texture;
    Resource   *brush;
    Resource   *foreground;
    float       width, height;
    bool        components;
};
Node        parent, shadow, ordinary, white;
int         screen, owner, pins;
bool        bad_read, orphan_image;
const char *missing;
bool        bad_float_layout;
int         layout_query(const char *, const char *path, VbcPwStorageFieldV1 *out) {
    *out = {!std::strcmp(path, "$size") ? 1u : bad_float_layout ? 3u : 5u, 4, 0};
    return 0;
}
const VbcPwStorageHostV1 *layout_factory() {
    static VbcPwStorageHostV1 host = {sizeof(host), 1, layout_query};
    return &host;
}
struct View {
    const char *text;
    size_t      size;
};
VbcPwUiShared pin(void *p) {
    if (!p)
        return {nullptr, nullptr};
    ++pins;
    return {p, &owner};
}
void release(void *p) {
    assert(p == &owner && pins > 0);
    --pins;
}
bool equal(View v, const char *s) {
    return std::strlen(s) == v.size && !std::memcmp(v.text, s, v.size);
}
void *cast(const void *p, const void *from, const void *to, ptrdiff_t) {
    if (from == &node_t) {
        auto *n = (const Node *)p;
        if (to == &node2d_t || (to == &empty_t && n->kind == 1) || (to == &image_t && n->kind == 2))
            return const_cast<void *>(p);
    }
    if (from == &abstract_t) {
        auto *d = (const Descriptor *)p;
        if ((to == &shared_t && d->kind == 1) || (to == &float_t && d->kind == 2))
            return const_cast<void *>(p);
    }
    if (from == &resource_t) {
        auto *r = (const Resource *)p;
        if ((to == &texture_t && r->type == 1) || (to == &brush_t && r->type == 2))
            return const_cast<void *>(p);
    }
    return nullptr;
}
bool upcast(const void *from, const void *to, void **p) {
    return p && *p &&
           ((from == &screen_t && to == &object_t) || (from == &node2d_t && to == &node_t));
}
bool named(const void *p, View name) {
    return equal(name, ((const Node *)p)->name);
}
bool attached(const void *p) {
    return p != nullptr;
}
size_t count(const void *p) {
    return ((const Node *)p)->count;
}
VbcPwUiShared child(const void *p, size_t index) {
    auto *n = (const Node *)p;
    assert(index < n->count && index < 3);
    return pin(n->children[index]);
}
const void *begin(const void *) {
    return &owner;
}
const void *end(const void *p) {
    return ((const Node *)p)->components ? (void *)&screen : (void *)&owner;
}
VbcPwUiShared property(const void *p, const void *wrapper) {
    auto *n = (const Node *)p;
    auto *d = *(void *const *)wrapper;
    if (orphan_image && n == &white && d == &image_d)
        return {(void *)1, nullptr};
    return pin(d == &image_d ? n->image
               : d == &texture_d ? n->texture
               : d == &foreground_d ? n->foreground
                                    : n->brush);
}
void *manager(const void *p) {
    assert(p == &screen);
    return &screen;
}
VbcPwUiShared acquire(void *p, View uri) {
    assert(p == &screen);
    if (equal(uri, "kzb://runtimeassets/Brushes/DefaultImage2DBrush"))
        return pin(&default_brush);
    if (equal(uri, "kzb://light_normal/Brushes/Shadow Material Brush"))
        return pin(&shadow_brush);
    if (equal(uri, "kzb://light_normal/Textures/lightWhite/light_低速行驶提示音关闭"))
        return pin(&white_image);
    return pin(&off);
}
void *find(View name) {
    return equal(name, "Texture")                  ? (void *)&texture_d
           : equal(name, "Node2D.BackgroundBrush") ? (void *)&brush_d
           : equal(name, "Node2D.ForegroundBrush") ? (void *)&foreground_d
           : equal(name, "Node.Width")             ? (void *)&width_d
           : equal(name, "Node.Height")            ? (void *)&height_d
                                                   : nullptr;
}
const void * final(const void *p, void *d) {
    auto *n = (const Node *)p;
    return d == &width_d ? &n->width : d == &height_d ? &n->height : nullptr;
}
int read(const void *p, void *out, uint32_t bytes) {
    if (bad_read)
        return -1;
    std::memcpy(out, p, bytes);
    return 0;
}
void *resolve(const char *, const char *n) {
    if (missing && std::strstr(n, missing))
        return nullptr;
    if (!std::strcmp(n, "host"))
        return (void *)layout_factory;
    if (!std::strcmp(n, "__dynamic_cast"))
        return (void *)cast;
    if (std::strstr(n, "__do_upcast"))
        return (void *)upcast;
    if (std::strstr(n, "isNamed"))
        return (void *)named;
    if (std::strstr(n, "isAttached"))
        return (void *)attached;
    if (std::strstr(n, "getChildCount"))
        return (void *)count;
    if (std::strstr(n, "getChildEm"))
        return (void *)child;
    if (std::strstr(n, "beginNodeComponents"))
        return (void *)begin;
    if (std::strstr(n, "endNodeComponents"))
        return (void *)end;
    if (std::strstr(n, "getPropertyI"))
        return (void *)property;
    if (std::strstr(n, "tryAcquireResource"))
        return (void *)acquire;
    if (std::strstr(n, "getResourceManager"))
        return (void *)manager;
    if (std::strstr(n, "findDescriptor"))
        return (void *)find;
    if (std::strstr(n, "getNodeFinalValueSource"))
        return (void *) final;
    if (std::strstr(n, "_M_release"))
        return (void *)release;
    if (!std::strcmp(n, "_ZTVN5kanzi11EmptyNode2DE"))
        return empty_vtable;
    if (!std::strcmp(n, "_ZTVN5kanzi7Image2DE"))
        return image_vtable;
    if (std::strstr(n, "ImageProperty"))
        return &image_slot;
    if (!std::strcmp(n, "_ZTIN5kanzi4NodeE"))
        return &node_t;
    if (!std::strcmp(n, "_ZTIN5kanzi6Node2DE"))
        return &node2d_t;
    if (!std::strcmp(n, "_ZTIN5kanzi6ScreenE"))
        return &screen_t;
    if (!std::strcmp(n, "_ZTIN5kanzi6ObjectE"))
        return &object_t;
    if (!std::strcmp(n, "_ZTIN5kanzi11EmptyNode2DE"))
        return &empty_t;
    if (!std::strcmp(n, "_ZTIN5kanzi7Image2DE"))
        return &image_t;
    if (std::strstr(n, "_ZTI") && std::strstr(n, "AbstractProperty"))
        return &abstract_t;
    if (std::strstr(n, "_ZTI") && std::strstr(n, "PropertyTypeDescriptorISt"))
        return &shared_t;
    if (std::strstr(n, "_ZTI") && std::strstr(n, "PropertyTypeDescriptorIf"))
        return &float_t;
    if (!std::strcmp(n, "_ZTIN5kanzi8ResourceE"))
        return &resource_t;
    if (!std::strcmp(n, "_ZTIN5kanzi7TextureE"))
        return &texture_t;
    if (!std::strcmp(n, "_ZTIN5kanzi5BrushE"))
        return &brush_t;
    return nullptr;
}
void reset() {
    assert(pins == 0);
    parent = {empty_vtable + 16, 1, "SoundEnable", {}, 2, nullptr, nullptr, nullptr, nullptr, 50, 50, false};
    shadow = {empty_vtable + 16, 1, "shadow", {}, 0, nullptr, &off, &shadow_brush, nullptr, 50, 50, false};
    ordinary           = {image_vtable + 16,
                          2,
                          "soundEnable",
                          {},
                          0,
                          &off,
                          nullptr,
                          nullptr,
                          &default_brush,
                          50,
                          50,
                          false};
    white              = {image_vtable + 16,
                          2,
                          "soundEnable_W",
                          {},
                          0,
                          nullptr,
                          nullptr,
                          nullptr,
                          &default_brush,
                          0,
                          0,
                          false};
    parent.children[0] = &shadow;
    parent.children[1] = &ordinary;
    bad_read = orphan_image = false;
    missing                 = nullptr;
}
bool probe() {
    bool ok = vbc_pw_ui_oem_probe(&screen, &parent);
    assert(pins == 0);
    return ok;
}
} // namespace
int main() {
    reset();
    missing = "getChildEm";
    assert(vbc_pw_ui_oem_prepare(resolve, read) == -1);
    missing          = nullptr;
    bad_float_layout = true;
    assert(vbc_pw_ui_oem_prepare(resolve, read) == -1);
    bad_float_layout = false;
    image_d.kind     = 2;
    assert(vbc_pw_ui_oem_prepare(resolve, read) == -1);
    image_d.kind = 1;
    assert(vbc_pw_ui_oem_prepare(resolve, read) == 0 && probe());
    parent.brush = &wrong;
    assert(probe());
    reset();
    parent.texture = &wrong;
    assert(probe());
    reset();
    assert(probe());
    parent.brush = &default_brush;
    assert(probe());
    reset();
    assert(probe());
    parent.texture = &off;
    assert(probe());
    reset();
    parent.vptr = empty_vtable + 24;
    assert(!probe());
    reset();
    assert(probe());
    ordinary.vptr = image_vtable + 24;
    assert(!probe());
    reset();
    ordinary.components = true;
    assert(!probe());
    reset();
    ordinary.image = &wrong;
    assert(!probe());
    reset();
    ordinary.foreground = &wrong;
    assert(!probe());
    reset();
    ordinary.brush = &default_brush;
    assert(!probe());
    reset();
    parent.count       = 3;
    parent.children[1] = &white;
    parent.children[2] = &ordinary;
    assert(probe());
    white.width = 1;
    assert(!probe());
    white.width = 0;
    white.image = &wrong;
    assert(!probe());
    white.image  = nullptr;
    image_d.kind = 2;
    assert(!probe());
    image_d.kind = 1;
    assert(probe());
    width_d.kind = 1;
    assert(!probe());
    width_d.kind = 2;
    orphan_image = true;
    assert(!probe());
    orphan_image = false;
    bad_read     = true;
    assert(!probe());
}
