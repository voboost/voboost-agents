#include "ui_probe.h"
namespace {
struct Pin {
    const VbcPwUiApi *api;
    VbcPwUiShared     value;
    Pin(const VbcPwUiApi *a, VbcPwUiShared v) : api(a), value{v.object, v.owner} {}
    ~Pin() {
        if (value.owner) {
            api->release(api->context, value.owner);
        }
    }
    bool valid() const {
        return value.object && value.owner;
    }
};
struct Children {
    const VbcPwUiApi *api;
    VbcPwUiShared     values[3] = {{nullptr, nullptr}, {nullptr, nullptr}, {nullptr, nullptr}};
    explicit Children(const VbcPwUiApi *a) : api(a) {}
    ~Children() {
        for (auto &value : values) {
            if (value.owner) {
                api->release(api->context, value.owner);
            }
        }
    }
};
bool equal(const Pin &a, const Pin &b) {
    return a.valid() && b.valid() && a.value.object == b.value.object;
}
bool shape(const VbcPwUiApi *a, void *n, VbcPwUiClass cls, const char *name) {
    return n && a->attached(a->context, n) && a->exact_class(a->context, n, cls) &&
           a->named(a->context, n, name) && a->no_components(a->context, n);
}
const char *image_failure(const VbcPwUiApi *a, void *n, const Pin &expected, const Pin &brush,
                          bool white) {
    Pin actual(a, a->resource(a->context, n, VBC_PW_UI_IMAGE_RESOURCE));
    if (!actual.valid()) {
        // Only the proved inactive white leaf may omit its image. This uses its
        // own effective dimensions, never inherited visibility hidden by our mask.
        if (!white || actual.value.object || actual.value.owner || !a->zero_area(a->context, n)) {
            return "PW icon effective image missing or malformed";
        }
    } else if (!equal(actual, expected)) {
        return "PW icon effective texture mismatch";
    }
    Pin foreground(a, a->resource(a->context, n, VBC_PW_UI_FOREGROUND_BRUSH));
    if (!equal(foreground, brush)) {
        return "PW icon foreground brush mismatch";
    }
    return nullptr;
}
} // namespace
const char *vbc_pw_ui_failure(const VbcPwUiApi *a, void *screen, void *parent,
                             VbcPwUiNodes *result) {
    if (!a || !screen || !parent || !a->exact_class || !a->named || !a->attached ||
        !a->no_components || !a->child_count || !a->child || !a->resource || !a->acquire ||
        !a->zero_area || !a->release) {
        return "PW visual probe inputs unavailable";
    }
    if (!shape(a, parent, VBC_PW_UI_EMPTY, "SoundEnable")) {
        return "PW SoundEnable container class or name mismatch";
    }
    size_t count = a->child_count(a->context, parent);
    if (count != 2 && count != 3) {
        return "PW SoundEnable child count mismatch";
    }
    const char *ordinary = count == 2
                                   ? "kzb://light_normal/Textures/light_低速行驶提示音关闭"
                                   : "kzb://light_normal/Textures/light/light_低速行驶提示音关闭";
    Pin         expected(a, a->acquire(a->context, screen, ordinary));
    Pin brush(a, a->acquire(a->context, screen, "kzb://runtimeassets/Brushes/DefaultImage2DBrush"));
    Pin expected_shadow(
            a, a->acquire(a->context, screen, "kzb://light_normal/Brushes/Shadow Material Brush"));
    if (!expected.valid() || !brush.valid() || !expected_shadow.valid()) {
        return "PW icon artwork or brush resource unavailable";
    }
    Pin white(
            a,
            count == 3
                    ? a->acquire(a->context, screen,
                                 "kzb://light_normal/Textures/lightWhite/light_低速行驶提示音关闭")
                    : VbcPwUiShared{nullptr, nullptr});
    if (count == 3 && !white.valid()) {
        return "PW alternate theme artwork unavailable";
    }
    Children children(a);
    for (size_t index = 0; index < count; ++index) {
        children.values[index] = a->child(a->context, parent, index);
        if (!children.values[index].object || !children.values[index].owner) {
            return "PW icon child owner unavailable";
        }
    }
    unsigned seen = 0;
    for (size_t index = 0; index < count; ++index) {
        void *n = children.values[index].object;
        if (n == parent || a->child_count(a->context, n) != 0) {
            return "PW icon child is not a leaf";
        }
        unsigned kind = 0;
        if (a->named(a->context, n, "shadow")) {
            kind = 1;
            if (!shape(a, n, VBC_PW_UI_EMPTY, "shadow")) {
                return "PW icon shadow class or name mismatch";
            }
            Pin texture(a, a->resource(a->context, n, VBC_PW_UI_SHADOW_TEXTURE));
            if (!equal(texture, expected)) {
                return "PW icon shadow texture mismatch";
            }
            // The custom shadow brush is separately checked by the actual adapter;
            // a Texture alone cannot prove that an arbitrary brush draws only OFF.
            Pin shadow_brush(a, a->resource(a->context, n, VBC_PW_UI_BACKGROUND_BRUSH));
            if (!equal(shadow_brush, expected_shadow)) {
                return "PW icon shadow brush mismatch";
            }
        } else if (a->named(a->context, n, "soundEnable")) {
            kind = 2;
            if (!shape(a, n, VBC_PW_UI_IMAGE, "soundEnable")) {
                return "PW icon Image2D type or name mismatch";
            }
            if (const char *failure = image_failure(a, n, expected, brush, false)) {
                return failure;
            }
        } else if (count == 3 && a->named(a->context, n, "soundEnable_W")) {
            kind = 4;
            if (!shape(a, n, VBC_PW_UI_IMAGE, "soundEnable_W")) {
                return "PW alternate icon Image2D type or name mismatch";
            }
            if (const char *failure = image_failure(a, n, white, brush, true)) {
                return failure;
            }
        } else {
            return "PW unexpected icon child";
        }
        if (seen & kind) {
            return "PW duplicate icon child";
        }
        seen |= kind;
    }
    // Recheck current membership count after all original getters. The adapter
    // additionally binds each result to the same current pinned Screen/frame.
    if (seen != (count == 2 ? 3u : 7u) || a->child_count(a->context, parent) != count) {
        return "PW icon children changed during proof";
    }
    for (size_t index = 0; index < count; ++index) {
        Pin current(a, a->child(a->context, parent, index));
        if (!current.valid() || current.value.object != children.values[index].object ||
            current.value.owner != children.values[index].owner) {
            return "PW icon child owner changed during proof";
        }
    }
    if (result) {
        for (size_t index = 0; index < count; ++index) {
            result->values[index] = children.values[index];
            children.values[index].owner = nullptr;
        }
        result->count = count;
    }
    return nullptr;
}
