#include "getter_forward.h"
#include "lifecycle.h"
extern "C" {
__attribute__((visibility("hidden"))) void *vbc_pw_getter_original;
}
namespace {
uint64_t (*thread_identity)();
}
extern "C" int vbc_pw_getter_configure(void *original, uint64_t (*thread)(void)) {
    if (!original || !thread) {
        return -1;
    }
    // Single initialization before interposition is published. A different
    // original cannot silently retarget an already installed forwarder.
    if (vbc_pw_getter_original) {
        return vbc_pw_getter_original == original && thread_identity == thread ? 0 : -1;
    }
    thread_identity        = thread;
    vbc_pw_getter_original = original;
    return 0;
}
extern "C" __attribute__((visibility("hidden"))) void vbc_pw_getter_before(const void *context,
                                                                           uint32_t    key) {
    vbc_pw_lifecycle_read(context, key, thread_identity());
}
#if defined(__aarch64__) && !defined(__APPLE__)
extern "C" void  vbc_pw_getter_tail(void);
extern "C" void *vbc_pw_getter_entry() {
    return vbc_pw_getter_original ? (void *)&vbc_pw_getter_tail : nullptr;
}
#else
extern "C" void *vbc_pw_getter_entry() {
    return nullptr;
}
#endif
