#include "readback_forward.h"
extern "C" {
__attribute__((visibility("hidden"))) void *vbc_pw_readback_original;
}
namespace {
VbcPwReadback *adapter;
}
extern "C" int vbc_pw_readback_forward_configure(void *original, VbcPwReadback *r) {
    if (!original || !r || r->size < sizeof(*r) ||
        (r->family != VBC_PW_A9_BUFFER && r->family != VBC_PW_A11_OBJECT) || !r->api.read ||
        !r->api.integer_key || !r->api.pending || !r->api.observe) {
        return -1;
    }
    if (vbc_pw_readback_original) {
        return vbc_pw_readback_original == original && adapter == r ? 0 : -1;
    }
    adapter                  = r;
    vbc_pw_readback_original = original;
    return 0;
}
/* Exact A9 trivial int32 ABI. Exceptions unwind through the compiled frame;
 * there is no catch, fabricated success, copied GNU object or after-callback
 * when the original exits exceptionally. */
extern "C" __attribute__((visibility("hidden"))) int32_t
vbc_pw_readback_a9_forward(void *context, uint32_t key, void *buffer, uint32_t length) {
    typedef int32_t (*Original)(void *, uint32_t, void *, uint32_t);
    adapter->api.pending(adapter->api.user, context, key);
    int32_t result = ((Original)vbc_pw_readback_original)(context, key, buffer, length);
    vbc_pw_readback_a9_after(adapter, context, key, buffer, length, result);
    return result;
}
extern "C" __attribute__((visibility("hidden"))) void vbc_pw_readback_a11_enter(const void *context,
                                                                                uint32_t    key) {
    adapter->api.pending(adapter->api.user, context, key);
}
extern "C" __attribute__((visibility("hidden"))) void
vbc_pw_readback_a11_complete(const void *context, uint32_t key, const void *sret) {
    vbc_pw_readback_a11_after(adapter, context, key, sret);
}
#if defined(__aarch64__) && !defined(__APPLE__)
extern "C" void vbc_pw_readback_a11_forward(void);
#endif
extern "C" void *vbc_pw_readback_forward_entry() {
    if (!adapter || !vbc_pw_readback_original) {
        return nullptr;
    }
    if (adapter->family == VBC_PW_A9_BUFFER) {
        return (void *)&vbc_pw_readback_a9_forward;
    }
#if defined(__aarch64__) && !defined(__APPLE__)
    if (adapter->family == VBC_PW_A11_OBJECT) {
        return (void *)&vbc_pw_readback_a11_forward;
    }
#endif
    return nullptr;
}
