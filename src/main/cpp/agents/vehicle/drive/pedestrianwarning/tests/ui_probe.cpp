#include "ui_probe.h"
#include <cassert>
#include <cstring>
namespace {
struct Node {
    const char  *name;
    VbcPwUiClass cls;
    bool         attached = true, components = false, exact = true;
    Node        *children[3] = {};
    size_t       count       = 0;
    void        *image       = nullptr;
    void        *brush       = nullptr;
    void        *foreground  = nullptr;
    void        *texture     = nullptr;
    bool         zero        = false;
};
int  off, white_resource, default_brush, shadow_brush, fault, screen, owner;
Node parent = {"SoundEnable", VBC_PW_UI_EMPTY}, shadow = {"shadow", VBC_PW_UI_EMPTY},
     ordinary = {"soundEnable", VBC_PW_UI_IMAGE}, white = {"soundEnable_W", VBC_PW_UI_IMAGE};
int           pins, gets, throws_at;
bool          mutate_count, replace_child, malformed_parent;
VbcPwUiShared pin(void *p) {
    if (!p)
        return {nullptr, nullptr};
    ++pins;
    return {p, &owner};
}
bool exact(void *, void *p, VbcPwUiClass c) {
    auto *n = (Node *)p;
    return n->exact && n->cls == c;
}
bool named(void *, void *p, const char *s) {
    return !std::strcmp(((Node *)p)->name, s);
}
bool attached(void *, void *p) {
    return ((Node *)p)->attached;
}
bool components(void *, void *p) {
    return !((Node *)p)->components;
}
size_t count(void *, void *p) {
    return ((Node *)p)->count;
}
VbcPwUiShared child(void *, void *p, size_t index) {
    auto *n = (Node *)p;
    assert(index < n->count && index < 3);
    return pin(n->children[index]);
}
VbcPwUiShared resource(void *, void *p, VbcPwUiResource kind) {
    if (++gets == throws_at)
        throw 7;
    auto *n = (Node *)p;
    if (mutate_count && n == &ordinary)
        parent.count = 4;
    if (malformed_parent && n == &parent)
        return {&fault, nullptr};
    if (replace_child && n == &ordinary)
        parent.children[1] = &white;
    return pin(kind == VBC_PW_UI_IMAGE_RESOURCE ? n->image
               : kind == VBC_PW_UI_BACKGROUND_BRUSH ? n->brush
               : kind == VBC_PW_UI_FOREGROUND_BRUSH ? n->foreground
                                                    : n->texture);
}
VbcPwUiShared acquire(void *, void *s, const char *uri) {
    assert(s == &screen);
    if (std::strstr(uri, "DefaultImage2DBrush"))
        return pin(&default_brush);
    if (std::strstr(uri, "Shadow Material Brush"))
        return pin(&shadow_brush);
    if (std::strstr(uri, "lightWhite"))
        return pin(&white_resource);
    return pin(&off);
}
bool zero(void *, void *p) {
    return ((Node *)p)->zero;
}
void release(void *, void *p) {
    assert(p == &owner && pins > 0);
    --pins;
}
VbcPwUiApi api = {nullptr, exact,    named,   attached, components, count,
                  child,   resource, acquire, zero,     release};
void       reset(bool three = false) {
    assert(pins == 0);
    parent             = {"SoundEnable", VBC_PW_UI_EMPTY};
    shadow             = {"shadow", VBC_PW_UI_EMPTY};
    ordinary           = {"soundEnable", VBC_PW_UI_IMAGE};
    white              = {"soundEnable_W", VBC_PW_UI_IMAGE};
    parent.children[0] = &shadow;
    parent.children[1] = &ordinary;
    parent.count       = 2;
    shadow.texture     = &off;
    shadow.brush       = &shadow_brush;
    ordinary.image     = &off;
    ordinary.foreground = &default_brush;
    white.image        = &white_resource;
    white.foreground = &default_brush;
    if (three) {
        parent.children[1] = &white;
        parent.children[2] = &ordinary;
        parent.count       = 3;
    }
    gets = throws_at = 0;
    mutate_count = replace_child = malformed_parent = false;
}
bool probe() {
    bool result = vbc_pw_ui_probe(&api, &screen, &parent);
    assert(pins == 0);
    return result;
}
} // namespace
int main() {
    reset();
    VbcPwUiNodes leaves = {};
    assert(vbc_pw_ui_failure(&api, &screen, &parent, &leaves) == nullptr);
    assert(leaves.count == 2 && leaves.values[0].object == &shadow &&
           leaves.values[1].object == &ordinary);
    for (size_t index = 0; index < leaves.count; ++index) {
        release(nullptr, leaves.values[index].owner);
    }
    assert(pins == 0);
    reset(true);
    assert(probe());
    Node *nodes[] = {&parent, &shadow, &ordinary};
    for (Node *n : nodes) {
        reset();
        n->exact = false;
        assert(!probe());
        reset();
        n->components = true;
        assert(!probe());
        reset();
        n->attached = false;
        assert(!probe());
    }
    reset();
    parent.count = 100000;
    assert(!probe() && gets == 0);
    reset();
    parent.brush = &fault;
    assert(probe());
    reset();
    parent.texture = &fault;
    assert(probe());
    reset();
    malformed_parent = true;
    assert(probe());
    reset();
    assert(probe());
    parent.brush = &fault;
    assert(probe());
    reset();
    assert(probe());
    parent.texture = &fault;
    assert(probe());
    reset();
    parent.children[1] = &shadow;
    assert(!probe());
    reset();
    ordinary.count = 1;
    assert(!probe());
    reset();
    ordinary.image = &fault;
    assert(!probe());
    reset();
    ordinary.brush = &default_brush;
    assert(probe());
    ordinary.brush = &fault;
    assert(probe());
    reset(true);
    ordinary.brush = white.brush = &default_brush;
    assert(probe());
    white.brush = &fault;
    assert(probe());
    reset();
    ordinary.foreground = &fault;
    assert(!probe());
    reset();
    shadow.texture = &fault;
    assert(!probe());
    reset();
    shadow.brush = &fault;
    assert(!probe());
    reset();
    ordinary.name = "fault";
    assert(!probe());
    reset();
    assert(probe());
    ordinary.image = &fault;
    assert(!probe()); // fresh after a valid prior frame
    reset(true);
    white.image = nullptr;
    white.zero  = true;
    assert(probe());
    white.zero = false;
    assert(!probe());
    reset(true);
    white.image = &fault;
    white.zero  = true;
    assert(!probe()); // zero-size does not excuse wrong image
    reset(true);
    white.foreground = &fault;
    assert(!probe());
    reset();
    mutate_count = true;
    assert(!probe());
    reset();
    replace_child = true;
    assert(!probe()); // same count, changed current child identity
    for (int point = 1; point <= 6; ++point) {
        reset(true);
        throws_at   = point;
        bool caught = false;
        try {
            probe();
        } catch (int) {
            caught = true;
        }
        assert(caught && pins == 0);
    }
    auto bad  = api;
    bad.child = nullptr;
    assert(!vbc_pw_ui_probe(&bad, &screen, &parent));
}
