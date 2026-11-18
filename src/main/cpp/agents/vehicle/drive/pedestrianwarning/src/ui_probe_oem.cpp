#include "ui_probe_oem.h"
#include "voboost_pw_storage_host_v1.h"
namespace {
struct View {
    const char *text;
    size_t      size;
};
using Cast      = void *(*)(const void *, const void *, const void *, ptrdiff_t);
using Upcast    = bool (*)(const void *, const void *, void **);
using Named     = bool (*)(const void *, View);
using Attached  = bool (*)(const void *);
using Count     = size_t (*)(const void *);
using Child     = VbcPwUiShared (*)(const void *, size_t);
using Endpoints = const void *(*)(const void *);
using Property  = VbcPwUiShared (*)(const void *, const void *);
using Acquire   = VbcPwUiShared (*)(void *, View);
using Manager   = void *(*)(const void *);
using Find      = void *(*)(View);
using Final     = const void *(*)(const void *, void *);
using Release   = void (*)(void *);
Cast      cast;
Upcast    upcast;
Named     named;
Attached  attached;
Count     count;
Child     child;
Endpoints begin_components, end_components;
Property  property;
Acquire   acquire;
Manager   manager;
Find      find;
Final     final;
Release   release;
void     *node_type, *node2d_type, *screen_type, *object_type, *empty_type, *image_type;
void     *abstract_type, *shared_type, *float_type, *resource_type, *texture_type, *brush_type;
void     *empty_vtable, *image_vtable, *image_slot, *image_descriptor, *texture_descriptor,
        *brush_descriptor, *foreground_descriptor, *width_descriptor, *height_descriptor;
int (*read_memory)(const void *, void *, uint32_t);
bool ready;
View view(const char *s) {
    size_t n = 0;
    while (s[n]) {
        ++n;
    }
    return {s, n};
}
bool exact(void *, void *n, VbcPwUiClass kind) {
    const void *type     = kind == VBC_PW_UI_EMPTY ? empty_type : image_type;
    void       *complete = cast(n, node_type, type, -1);
    if (!complete) {
        return false;
    }
    void *vptr = nullptr;
    if (read_memory(complete, static_cast<void *>(&vptr), sizeof(vptr)) != 0) {
        return false;
    }
    // Both actual A9/A11 constructors load genuine exported class ZTV via its
    // relocation and store ZTV+16 at complete-this+0. Compare only that value:
    // no vtable[-1], secondary-vptr walk or guessed object member dereference.
    const void *expected =
            (const unsigned char *)(kind == VBC_PW_UI_EMPTY ? empty_vtable : image_vtable) + 16;
    return vptr == expected;
}
bool is_named(void *, void *n, const char *s) {
    return named(n, view(s));
}
bool is_attached(void *, void *n) {
    return attached(n);
}
bool no_components(void *, void *n) {
    return begin_components(n) == end_components(n);
}
void *as_2d(void *n) {
    return cast(n, node_type, node2d_type, -1);
}
size_t child_count(void *, void *n) {
    void *p = as_2d(n);
    return p ? count(p) : SIZE_MAX;
}
VbcPwUiShared get_child(void *, void *n, size_t index) {
    void *p = as_2d(n);
    if (!p) {
        return {nullptr, nullptr};
    }
    VbcPwUiShared value = child(p, index);
    if (!value.object || !value.owner) {
        if (value.owner) {
            release(value.owner);
        }
        return {nullptr, nullptr};
    }
    if (value.object) {
        void *base = value.object;
        if (!upcast(node2d_type, node_type, &base) || !base) {
            if (value.owner) {
                release(value.owner);
            }
            return {nullptr, nullptr};
        }
        value.object = base;
    }
    return value;
}
VbcPwUiShared get_resource(void *, void *n, VbcPwUiResource kind) {
    void *descriptor = nullptr;
    if (kind == VBC_PW_UI_IMAGE_RESOURCE) {
        if (read_memory(image_slot, static_cast<void *>(&descriptor), sizeof(descriptor)) != 0) {
            return {n, nullptr};
        }
    } else {
        const char *name = kind == VBC_PW_UI_SHADOW_TEXTURE ? "Texture"
                           : kind == VBC_PW_UI_FOREGROUND_BRUSH ? "Node2D.ForegroundBrush"
                                                               : "Node2D.BackgroundBrush";
        descriptor = find(view(name));
    }
    if (!descriptor || !cast(descriptor, abstract_type, shared_type, -1)) {
        return {n, nullptr};
    }
    // Actual PropertyType<shared<Resource>> wrapper is one descriptor pointer.
    // Each descriptor was checked with original GNU RTTI before this call.
    VbcPwUiShared value = property(n, static_cast<const void *>(&descriptor));
    if ((value.object == nullptr) != (value.owner == nullptr)) {
        if (value.owner) {
            release(value.owner);
        }
        return {n, nullptr};
    }
    const bool is_brush = kind == VBC_PW_UI_BACKGROUND_BRUSH ||
                          kind == VBC_PW_UI_FOREGROUND_BRUSH;
    if (value.object &&
        !cast(value.object, resource_type, is_brush ? brush_type : texture_type, -1)) {
        // Preserve a nonempty malformed result so white-zero-size handling cannot
        // reinterpret a wrong-type resource as a genuinely absent image.
        if (value.owner) {
            release(value.owner);
        }
        return {value.object, nullptr};
    }
    return value;
}
VbcPwUiShared acquire_resource(void *, void *s, const char *uri) {
    void *object = s;
    if (!upcast(screen_type, object_type, &object) || !object) {
        return {nullptr, nullptr};
    }
    void *rm = manager(object);
    return rm ? acquire(rm, view(uri)) : VbcPwUiShared{nullptr, nullptr};
}
bool zero_area(void *, void *n) {
    void *width_type = find(view("Node.Width")), *height_type = find(view("Node.Height"));
    if (!width_type || !height_type || !cast(width_type, abstract_type, float_type, -1) ||
        !cast(height_type, abstract_type, float_type, -1)) {
        return false;
    }
    const void *w = final(n, width_type), *h = final(n, height_type);
    float       width = 1, height = 1;
    return w && h && read_memory(w, &width, sizeof(width)) == 0 &&
           read_memory(h, &height, sizeof(height)) == 0 && width == 0 && height == 0;
}
void release_owner(void *, void *p) {
    release(p);
}
VbcPwUiApi api = {nullptr,          exact,       is_named,     is_attached,
                  no_components,    child_count, get_child,    get_resource,
                  acquire_resource, zero_area,   release_owner};
} // namespace
int vbc_pw_ui_oem_prepare(VbcPwResolve r, int (*reader)(const void *, void *, uint32_t)) {
    ready = false;
    if (!r || !reader) {
        return -1;
    }
    read_memory                       = reader;
    auto                      factory = (VbcPwStorageFactoryV1)r(VBC_PW_STORAGE_HOST_PATH, "host");
    const VbcPwStorageHostV1 *layout  = factory ? factory() : nullptr;
    if (!layout || layout->abi != 1 || layout->size < sizeof(*layout) || !layout->query) {
        return -1;
    }
    VbcPwStorageFieldV1 size = {}, value = {};
    const char         *float_source = "kanzi::PropertyTypeDescriptor<float>::TypedValueSource";
    if (layout->query(float_source, "$size", &size) != 0 || size.kind != 1 || size.bytes != 4 ||
        size.offset != 0 || layout->query(float_source, "value", &value) != 0 || value.kind != 5 ||
        value.bytes != 4 || value.offset != 0) {
        return -1;
    }
    const char *u = "/lib64/libkzcoreui.so", *c = "/lib64/libkzcore.so",
               *g = "/usr/lib64/libstdc++.so.6";
    cast          = (Cast)r(g, "__dynamic_cast");
    upcast        = (Upcast)r(g, "_ZNK10__cxxabiv117__class_type_info11__do_upcastEPKS0_PPv");
    named = (Named)r(u, "_ZNK5kanzi4Node7isNamedEN5boost17basic_string_viewIcSt11char_traitsIcEEE");
    attached         = (Attached)r(u, "_ZNK5kanzi4Node10isAttachedEv");
    count            = (Count)r(u, "_ZNK5kanzi6Node2D13getChildCountEv");
    child            = (Child)r(u, "_ZNK5kanzi6Node2D8getChildEm");
    begin_components = (Endpoints)r(u, "_ZNK5kanzi4Node19beginNodeComponentsEv");
    end_components   = (Endpoints)r(u, "_ZNK5kanzi4Node17endNodeComponentsEv");
    property = (Property)r(u, "_ZNK5kanzi4Node11getPropertyISt10shared_ptrINS_8ResourceEEEENS_"
                              "12PropertyTypeIT_vE6Traits10ReturnTypeERKS7_");
    acquire  = (Acquire)r(u, "_ZN5kanzi15ResourceManager18tryAcquireResourceEN5boost17basic_string_"
                              "viewIcSt11char_traitsIcEEE");
    manager  = (Manager)r(u, "_ZNK5kanzi6Object18getResourceManagerEv");
    find  = (Find)r(c, "_ZN5kanzi30AbstractPropertyTypeDescriptor14findDescriptorEN5boost17basic_"
                        "string_viewIcSt11char_traitsIcEEE");
    final = (Final)r(
            u, "_ZNK5kanzi4Node23getNodeFinalValueSourceERNS_30AbstractPropertyTypeDescriptorE");
    release       = (Release)r(nullptr,
                               "_ZNSt16_Sp_counted_baseILN9__gnu_cxx12_Lock_policyE2EE10_M_releaseEv");
    node_type     = r(u, "_ZTIN5kanzi4NodeE");
    node2d_type   = r(u, "_ZTIN5kanzi6Node2DE");
    screen_type   = r(u, "_ZTIN5kanzi6ScreenE");
    object_type   = r(u, "_ZTIN5kanzi6ObjectE");
    empty_type    = r(u, "_ZTIN5kanzi11EmptyNode2DE");
    image_type    = r(u, "_ZTIN5kanzi7Image2DE");
    empty_vtable  = r(u, "_ZTVN5kanzi11EmptyNode2DE");
    image_vtable  = r(u, "_ZTVN5kanzi7Image2DE");
    abstract_type = r(c, "_ZTIN5kanzi30AbstractPropertyTypeDescriptorE");
    shared_type   = r(u, "_ZTIN5kanzi22PropertyTypeDescriptorISt10shared_ptrINS_8ResourceEEEE");
    float_type    = r(u, "_ZTIN5kanzi22PropertyTypeDescriptorIfEE");
    resource_type = r(u, "_ZTIN5kanzi8ResourceE");
    texture_type  = r(u, "_ZTIN5kanzi7TextureE");
    brush_type    = r(u, "_ZTIN5kanzi5BrushE");
    image_slot    = r(u, "_ZN5kanzi7Image2D13ImagePropertyE");
    if (!cast || !upcast || !named || !attached || !count || !child || !begin_components ||
        !end_components || !property || !acquire || !manager || !find || !final || !release ||
        !node_type || !node2d_type || !screen_type || !object_type || !empty_type || !image_type ||
        !empty_vtable || !image_vtable || !abstract_type || !shared_type || !float_type ||
        !resource_type || !texture_type || !brush_type || !image_slot) {
        return -1;
    }
    if (reader(image_slot, static_cast<void *>(&image_descriptor), sizeof(image_descriptor)) != 0 ||
        !image_descriptor || !cast(image_descriptor, abstract_type, shared_type, -1)) {
        return -1;
    }
    texture_descriptor = find(view("Texture"));
    brush_descriptor   = find(view("Node2D.BackgroundBrush"));
    foreground_descriptor = find(view("Node2D.ForegroundBrush"));
    width_descriptor   = find(view("Node.Width"));
    height_descriptor  = find(view("Node.Height"));
    if (!texture_descriptor || !brush_descriptor || !foreground_descriptor ||
        !width_descriptor || !height_descriptor ||
        !cast(texture_descriptor, abstract_type, shared_type, -1) ||
        !cast(brush_descriptor, abstract_type, shared_type, -1) ||
        !cast(foreground_descriptor, abstract_type, shared_type, -1) ||
        !cast(width_descriptor, abstract_type, float_type, -1) ||
        !cast(height_descriptor, abstract_type, float_type, -1)) {
        return -1;
    }
    ready = true;
    return 0;
}
const char *vbc_pw_ui_oem_failure(void *screen, void *node, VbcPwUiNodes *result) {
    return ready ? vbc_pw_ui_failure(&api, screen, node, result) : "PW visual capability not ready";
}
