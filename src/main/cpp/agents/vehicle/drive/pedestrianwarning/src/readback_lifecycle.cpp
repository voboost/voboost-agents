#include "readback_lifecycle.h"
#include "lifecycle.h"
namespace {
int probe(void *user, const char *method, const char *type, const char *member,
          VbcPwTypeField *out) {
    VbcPwReadbackLifecycle *b = (VbcPwReadbackLifecycle *)user;
    return b->probe(b->probe_user, method, type, member, out);
}
void pending(void *, const void *context, uint32_t key) {
    vbc_pw_lifecycle_pending(context, key);
}
void observed(void *user, const void *context, uint32_t key, uint32_t valid, int32_t value) {
    VbcPwReadbackLifecycle *b      = (VbcPwReadbackLifecycle *)user;
    uint64_t                thread = b->thread_identity();
    // Even an unknown/failed result is a genuine completed getter call for shape
    // diagnostics, but it can never set actual stored-value readiness.
    vbc_pw_lifecycle_read(context, key, thread);
    vbc_pw_lifecycle_readback(context, key, valid, value, thread);
}
} // namespace
extern "C" int vbc_pw_readback_lifecycle(VbcPwReadbackLifecycle *b, uint64_t (*thread)(void),
                                         const VbcPwReadbackApi *structural,
                                         VbcPwReadbackApi       *out) {
    if (!b || b->size < sizeof(*b) || b->probe || !thread || !structural ||
        structural->size < sizeof(*structural) || !structural->probe || !structural->read || !out ||
        out->size < sizeof(*out)) {
        return -1;
    }
    b->probe_user      = structural->user;
    b->probe           = structural->probe;
    b->thread_identity = thread;
    *out               = *structural;
    out->user          = b;
    out->probe         = probe;
    out->integer_key   = vbc_pw_lifecycle_integer_key;
    out->pending       = pending;
    out->observe       = observed;
    return 0;
}
