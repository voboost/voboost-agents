#ifndef VBC_PW_UI_PROBE_H
#define VBC_PW_UI_PROBE_H
#include <stddef.h>
#include <stdint.h>
/* Nontrivial GNU return type: the original AArch64 getters use x8 sret and
 * retain the owner. release must run once, including exceptional exits. */
struct VbcPwUiShared {
    void *object, *owner;
    ~VbcPwUiShared() {}
};
enum VbcPwUiClass {
    VBC_PW_UI_EMPTY = 1,
    VBC_PW_UI_IMAGE = 2
};
enum VbcPwUiResource {
    VBC_PW_UI_IMAGE_RESOURCE = 1,
    VBC_PW_UI_SHADOW_TEXTURE = 2,
    VBC_PW_UI_BACKGROUND_BRUSH = 3,
    VBC_PW_UI_FOREGROUND_BRUSH = 4
};
struct VbcPwUiApi {
    void *context;
    bool (*exact_class)(void *, void *, VbcPwUiClass);
    bool (*named)(void *, void *, const char *);
    bool (*attached)(void *, void *);
    bool (*no_components)(void *, void *);
    size_t (*child_count)(void *, void *);
    VbcPwUiShared (*child)(void *, void *, size_t);
    VbcPwUiShared (*resource)(void *, void *, VbcPwUiResource);
    VbcPwUiShared (*acquire)(void *, void *, const char *);
    bool (*zero_area)(void *, void *);
    void (*release)(void *, void *);
};
struct VbcPwUiNodes {
    size_t count;
    VbcPwUiShared values[3];
};
/* Borrow a pinned Screen and SoundEnable container. Success can transfer
 * strong references to the proven glyph leaves into an initially empty result.
 * The caller releases them on the same UI thread with the OEM release API. */
const char *vbc_pw_ui_failure(const VbcPwUiApi *, void *screen, void *parent,
                             VbcPwUiNodes *result = nullptr);
inline bool vbc_pw_ui_probe(const VbcPwUiApi *api, void *screen, void *parent) {
    return vbc_pw_ui_failure(api, screen, parent) == nullptr;
}
#endif
