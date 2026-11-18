#include "mask.h"
#include <cassert>
namespace {
unsigned adds, removes;
bool base = true, local = false, fail_remove = false, fail_read = false;
void    *source;
void    *cookie;
void     add(void *, void *, void *s, uint32_t p, void *c) {
    assert(p == 2);
    assert(!source);
    source = s;
    cookie = c;
    ++adds;
}
void remove(void *, void *, void *s, void *c) {
    assert(s == source && c == cookie);
    ++removes;
    if (!fail_remove) {
        source = nullptr;
        cookie = nullptr;
    }
}
const void *top(const void *, void *) {
    return local ? &base : source ? source : &base;
}
const void * final (const void *p, void *d) {
    return top(p, d);
}
int contains(const void *, void *, const void *s, const void *c) {
    return source == s && cookie == c;
}
int read_boolean(const void *p, unsigned char *out) {
    if (fail_read) {
        return -1;
    }
    *out = *static_cast<const unsigned char *>(p);
    return 0;
}
} // namespace
int main() {
    VbcPwIdentity id  = {1, sizeof(id), 1, 1, 1, 1, 1};
    VbcPwMaskApi api = {sizeof(api), 1, add, remove, top, final, contains, read_boolean};
    VbcPwMask m   = {};
    m.size            = sizeof(m);
    int obj, desc;
    auto bad   = id;
    bad.sound_integer = 0;
    assert(vbc_pw_mask_begin(&m, &bad, &api, &obj, &desc, 1, 2) == -1);
    assert(vbc_pw_mask_begin(&m, &id, &api, &obj, &desc, 1, 2) == 0);
    VbcPwMaskFrame f = {sizeof(f), 1, 1, 2, 1};
    assert(vbc_pw_mask_frame(&m, &f) == 1 && adds == 1 && !*static_cast<unsigned char *>(source));
    assert(vbc_pw_mask_frame(&m, &f) == 1 && adds == 1);
    base      = false;
    f.enabled = 0;
    assert(vbc_pw_mask_frame(&m, &f) == 0 && !source &&
           !base); // Latest OEM baseline, not captured true.
    base      = true;
    f.enabled = 1;
    assert(vbc_pw_mask_frame(&m, &f) == 1);
    local                = true;
    assert(vbc_pw_mask_frame(&m, &f) == VBC_PW_MASK_NOT_EFFECTIVE && !source);
    local = false;
    fail_read = true;
    assert(vbc_pw_mask_frame(&m, &f) == VBC_PW_MASK_READBACK_FAILED && !source);
    fail_read = false;
    assert(vbc_pw_mask_frame(&m, &f) == 1);
    for (unsigned cycle = 0; cycle < 32; ++cycle) {
        f.enabled = 0;
        base = (cycle & 1) != 0;
        assert(vbc_pw_mask_frame(&m, &f) == 0 && !source);
        assert(final (&obj, &desc) == &base);
        f.enabled = 1;
        assert(vbc_pw_mask_frame(&m, &f) == 1 && source);
    }
    f.ui_epoch = 2;
    assert(vbc_pw_mask_frame(&m, &f) == -1 && !source && !m.active);
    assert(vbc_pw_mask_begin(&m, &id, &api, &obj, &desc, 2, 2) == 0);
    f.ui_epoch = 2;
    assert(vbc_pw_mask_frame(&m, &f) == 1);
    fail_remove = true;
    local       = true;
    assert(vbc_pw_mask_end(&m) == -2 && m.reload_required && m.attached);
    fail_remove = false;
    local       = false;
    assert(vbc_pw_mask_end(&m) == -2 && !m.attached);
    assert(removes > 0);
}
