#include "readback.h"
namespace {
const char *a9  = "_ZN12CContextData7getDataEjPvj";
const char *a11 = "_ZN12CContextData7getDataEjP15CTupMemTemplate";
bool field(const VbcPwReadbackApi &a, const char *method, const char *type, const char *member,
           uint32_t kind, uint32_t bytes, uint32_t offset, uint32_t count = 1) {
    VbcPwTypeField f = {};
    return a.probe(a.user, method, type, member, &f) == 0 && f.kind == kind && f.bytes == bytes &&
           f.offset == offset && f.count == count;
}
bool ready(VbcPwReadback *r, uint32_t family) {
    return r && r->size >= sizeof(*r) && r->family == family && r->api.read && r->api.integer_key &&
           r->api.observe;
}
int unknown(VbcPwReadback *r, const void *context, uint32_t key) {
    r->api.observe(r->api.user, context, key, 0, 0);
    return 0;
}
bool offset(const void *base, uint32_t at, const void **out) {
    uintptr_t value = (uintptr_t)base;
    if (!value || value > UINTPTR_MAX - at) {
        return false;
    }
    *out = (const void *)(value + at);
    return true;
}
int integer(VbcPwReadback *r, const void *context, uint32_t key, const void *data) {
    unsigned char bytes[4] = {};
    if (r->api.read(data, bytes, 4) != 0) {
        return unknown(r, context, key);
    }
    uint32_t u = (uint32_t)bytes[0] | ((uint32_t)bytes[1] << 8) | ((uint32_t)bytes[2] << 16) |
                 ((uint32_t)bytes[3] << 24);
    // The capability is explicitly a little-endian int32 value; no union/string
    // reinterpretation, aliasing, local object reconstruction or ownership change.
    int32_t value;
    __builtin_memcpy(&value, &u, 4);
    r->api.observe(r->api.user, context, key, 1, value);
    return 1;
}
} // namespace
extern "C" int vbc_pw_readback_prepare(VbcPwReadback *r, uint32_t family,
                                       const VbcPwReadbackApi *a) {
    if (!r || r->size < sizeof(*r) || r->family || !a || a->size < sizeof(*a) || !a->probe ||
        !a->read || !a->integer_key || !a->pending || !a->observe) {
        return -1;
    }
    bool admitted = false;
    if (family == VBC_PW_A9_BUFFER) {
        admitted = field(*a, a9, "", "$return", VBC_PW_TYPE_SINT, 4, 0) &&
                   field(*a, a9, "_Data_Union", "", VBC_PW_TYPE_UNION, 16, 0) &&
                   field(*a, a9, "_Data_Union", "dataIntSign", VBC_PW_TYPE_SINT, 4, 0) &&
                   field(*a, a9, "", "$copyToCallerBuffer", VBC_PW_BUFFER_COPY, 16, 0);
    } else if (family == VBC_PW_A11_OBJECT) {
        admitted = field(*a, a11, "", "$return", VBC_PW_RETURN_INDIRECT, 56, 0) &&
                   field(*a, a11, "CTupMemTemplate", "", VBC_PW_TYPE_CLASS, 56, 0) &&
                   field(*a, a11, "CTupMemTemplate", "buf", VBC_PW_TYPE_CHAR_ARRAY, 8, 0, 8) &&
                   field(*a, a11, "CTupMemTemplate", "prebuf", VBC_PW_TYPE_CHAR_ARRAY, 8, 8, 8) &&
                   field(*a, a11, "CTupMemTemplate", "m_valid", VBC_PW_TYPE_BOOL, 1, 16) &&
                   field(*a, a11, "CTupMemTemplate", "updateFlag", VBC_PW_TYPE_BOOL, 1, 17) &&
                   field(*a, a11, "CTupMemTemplate", "m_string", VBC_PW_TYPE_GNU_STRING, 32, 24);
    }
    if (!admitted) {
        return -2;
    }
    r->api    = *a;
    r->family = family;
    return 0;
}
extern "C" int vbc_pw_readback_a9_after(VbcPwReadback *r, const void *context, uint32_t key,
                                        const void *buffer, uint32_t length, int32_t result) {
    if (!ready(r, VBC_PW_A9_BUFFER)) {
        return -1;
    }
    // Actual A9 returns -2 for an unchanged value AFTER copying the union; it is
    // successful readback. -1/lock/bounds failure must never decode stale bytes.
    if (!context || !buffer || length < 16 || (result != 0 && result != -2) ||
        r->api.integer_key(context, key) != 1) {
        return unknown(r, context, key);
    }
    return integer(r, context, key, buffer);
}
extern "C" int vbc_pw_readback_a11_after(VbcPwReadback *r, const void *context, uint32_t key,
                                         const void *original_sret) {
    if (!ready(r, VBC_PW_A11_OBJECT)) {
        return -1;
    }
    const void *valid = nullptr;
    if (!context || !offset(original_sret, 16, &valid) || r->api.integer_key(context, key) != 1) {
        return unknown(r, context, key);
    }
    unsigned char flag = 0;
    if (r->api.read(valid, &flag, 1) != 0 || flag != 1) {
        return unknown(r, context, key);
    }
    return integer(r, context, key, original_sret);
}
