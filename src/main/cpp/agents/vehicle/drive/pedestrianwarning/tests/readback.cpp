#include "readback.h"
#include "lifecycle.h"
#include "readback_forward.h"
#include "readback_lifecycle.h"
#include <assert.h>
#include <stdexcept>
#include <string.h>
namespace {
uint32_t             family, broken, seen, valid, reads, calls, mode;
uint32_t             pending_calls;
int32_t              value;
const unsigned char *base;
uint32_t             extent;
void                *context = (void *)0x1000;
bool                 equal(const char *a, const char *b) {
    return strcmp(a, b) == 0;
}
int probe(void *, const char *method, const char *type, const char *member, VbcPwTypeField *out) {
    if (broken == 1)
        return -1;
    VbcPwTypeField f = {};
    if (family == VBC_PW_A9_BUFFER) {
        if (!equal(method, "_ZN12CContextData7getDataEjPvj"))
            return -1;
        if (equal(member, "$return"))
            f = {VBC_PW_TYPE_SINT, 4, 0, 1};
        else if (equal(member, "$copyToCallerBuffer"))
            f = {VBC_PW_BUFFER_COPY, 16, 0, 1};
        else if (equal(type, "_Data_Union") && !*member)
            f = {VBC_PW_TYPE_UNION, 16, 0, 1};
        else if (equal(member, "dataIntSign"))
            f = {VBC_PW_TYPE_SINT, 4, 0, 1};
        else
            return -1;
    } else {
        if (!equal(method, "_ZN12CContextData7getDataEjP15CTupMemTemplate"))
            return -1;
        if (equal(member, "$return"))
            f = {VBC_PW_RETURN_INDIRECT, 56, 0, 1};
        else if (!*member && equal(type, "CTupMemTemplate"))
            f = {VBC_PW_TYPE_CLASS, 56, 0, 1};
        else if (equal(member, "buf"))
            f = {VBC_PW_TYPE_CHAR_ARRAY, 8, 0, 8};
        else if (equal(member, "prebuf"))
            f = {VBC_PW_TYPE_CHAR_ARRAY, 8, 8, 8};
        else if (equal(member, "m_valid"))
            f = {VBC_PW_TYPE_BOOL, 1, 16, 1};
        else if (equal(member, "updateFlag"))
            f = {VBC_PW_TYPE_BOOL, 1, 17, 1};
        else if (equal(member, "m_string"))
            f = {VBC_PW_TYPE_GNU_STRING, 32, 24, 1};
        else
            return -1;
    }
    if (broken == 2)
        ++f.offset;
    if (broken == 3)
        ++f.bytes;
    if (broken == 4)
        f.kind = 0;
    *out = f;
    return 0;
}
int read(const void *source, void *target, uint32_t bytes) {
    ++reads;
    uintptr_t at = (uintptr_t)source, start = (uintptr_t)base;
    if (!base || at < start || at - start > extent || bytes > extent - (at - start))
        return -1;
    // Neither adapter is allowed to inspect/copy GNU string storage.
    assert(at - start + bytes <= 17);
    memcpy(target, source, bytes);
    return 0;
}
int integer_key(const void *c, uint32_t key) {
    return c == context && key == 123 ? 1 : 0;
}
void observed(void *, const void *, uint32_t, uint32_t ok, int32_t result) {
    ++seen;
    valid = ok;
    value = result;
}
void pending(void *, const void *, uint32_t) {
    ++pending_calls;
}
VbcPwReadbackApi api() {
    VbcPwReadbackApi a = {};
    a.size             = sizeof(a);
    a.probe            = probe;
    a.read             = read;
    a.integer_key      = integer_key;
    a.pending          = pending;
    a.observe          = observed;
    return a;
}
VbcPwReadback prepare(uint32_t f) {
    family          = f;
    broken          = 0;
    auto          a = api();
    VbcPwReadback r = {};
    r.size          = sizeof(r);
    assert(vbc_pw_readback_prepare(&r, f, &a) == 0);
    return r;
}
int32_t original(void *c, uint32_t key, void *buffer, uint32_t length) {
    ++calls;
    assert(c == context && key == 123 && length == 16);
    if (mode == 3)
        throw std::runtime_error("OEM exception");
    if (mode == 2)
        return -1;
    memset(buffer, 0, 16);
    ((unsigned char *)buffer)[0] = 17;
    return mode == 1 ? -2 : 0;
}
uint64_t thread() {
    return 1;
}
} // namespace
int main() {
    for (uint32_t f = 1; f <= 2; f++)
        for (broken = 1; broken <= 4; broken++) {
            family          = f;
            VbcPwReadback r = {};
            r.size          = sizeof(r);
            auto a          = api();
            assert(vbc_pw_readback_prepare(&r, f, &a) < 0);
            assert(!r.family);
        }
    auto          a9 = prepare(VBC_PW_A9_BUFFER);
    unsigned char buffer[56];
    memset(buffer, 0xa5, sizeof(buffer));
    buffer[0] = 17;
    buffer[1] = buffer[2] = buffer[3] = 0;
    base                              = buffer;
    extent                            = sizeof(buffer);
    reads = seen = 0;
    assert(vbc_pw_readback_a9_after(&a9, context, 123, buffer, 16, -2) == 1 && valid &&
           value == 17 && reads == 1);
    reads = 0;
    assert(vbc_pw_readback_a9_after(&a9, context, 123, buffer, 16, -1) == 0 && !valid && !reads);
    assert(vbc_pw_readback_a9_after(&a9, context, 123, buffer, 15, 0) == 0 && !valid && !reads);
    assert(vbc_pw_readback_a9_after(&a9, context, 124, buffer, 16, 0) == 0 && !valid && !reads);
    auto a11   = prepare(VBC_PW_A11_OBJECT);
    buffer[16] = 1;
    reads      = 0;
    assert(vbc_pw_readback_a11_after(&a11, context, 123, buffer) == 1 && valid && value == 17 &&
           reads == 2);
    for (unsigned i = 24; i < sizeof(buffer); i++)
        assert(buffer[i] == 0xa5); // Original caller owns string storage untouched.
    buffer[16] = 0;
    reads      = 0;
    assert(vbc_pw_readback_a11_after(&a11, context, 123, buffer) == 0 && !valid && reads == 1);
    buffer[16] = 2;
    assert(vbc_pw_readback_a11_after(&a11, context, 123, buffer) == 0 && !valid);
    assert(vbc_pw_readback_a11_after(&a9, context, 123, buffer) == -1);
    assert(vbc_pw_readback_a9_after(&a11, context, 123, buffer, 16, 0) == -1);
    assert(vbc_pw_readback_a11_after(&a11, context, 123, (void *)(UINTPTR_MAX - 8)) == 0 && !valid);
    // Complete call-shape + actual-result bridge; middle getter IDs are observed
    // for shape but never decoded as integer lifecycle properties.
    family                        = VBC_PW_A11_OBJECT;
    broken                        = 0;
    VbcPwReadbackLifecycle bridge = {};
    bridge.size                   = sizeof(bridge);
    auto             structural   = api();
    VbcPwReadbackApi bound        = {};
    bound.size                    = sizeof(bound);
    assert(vbc_pw_readback_lifecycle(&bridge, thread, &structural, &bound) == 0);
    VbcPwReadback live = {};
    live.size          = sizeof(live);
    assert(vbc_pw_readback_prepare(&live, VBC_PW_A11_OBJECT, &bound) == 0);
    assert(vbc_pw_lifecycle_family(VBC_PW_LIFECYCLE_A11_POWER) == 0);
    vbc_pw_lifecycle_reset(context);
    vbc_pw_lifecycle_begin(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_integer(context, 987, 0, 1);
    vbc_pw_lifecycle_end(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_begin(VBC_PW_OPERATION_OPEN, 1);
    for (unsigned i = 0; i < 4; i++)
        vbc_pw_lifecycle_integer(context, 123 + i, i == 0 ? 17 : i == 3 ? 1 : 0, 1);
    vbc_pw_lifecycle_end(VBC_PW_OPERATION_OPEN, 1);
    VbcPwLifecycle state = {};
    state.size           = sizeof(state);
    assert(vbc_pw_lifecycle_snapshot(&state) == 0);
    vbc_pw_lifecycle_begin(VBC_PW_SOUND_READ, 1);
    unsigned keys[] = {123u, 133u, 134u, 987u};
    for (unsigned key : keys) {
        memset(buffer, 0, sizeof(buffer));
        buffer[0]  = key == 123 ? 17 : 0;
        buffer[16] = 1;
        bound.pending(bound.user, context, key);
        assert(vbc_pw_readback_a11_after(&live, context, key, buffer) ==
               (key == 123 || key == 987 ? 1 : 0));
    }
    vbc_pw_lifecycle_end(VBC_PW_SOUND_READ, 1);
    assert(vbc_pw_lifecycle_snapshot(&state) == 1 && state.power == 17 && state.autocheck == 0);
    bound.pending(bound.user, context, 123);
    assert(vbc_pw_lifecycle_snapshot(&state) == 0);
    buffer[0] = 17;
    assert(vbc_pw_readback_a11_after(&live, context, 123, buffer) == 1);
    assert(vbc_pw_lifecycle_snapshot(&state) == 1);
    buffer[16] = 0;
    assert(vbc_pw_readback_a11_after(&live, context, 123, buffer) == 0);
    assert(vbc_pw_lifecycle_snapshot(&state) == 0);
    assert(!vbc_pw_readback_forward_entry());
    assert(vbc_pw_readback_forward_configure((void *)&original, &a9) == 0);
    auto forward = (int32_t (*)(void *, uint32_t, void *, uint32_t))vbc_pw_readback_forward_entry();
    assert(forward);
    for (mode = 0; mode <= 2; mode++) {
        calls = seen   = 0;
        int32_t result = forward(context, 123, buffer, 16);
        assert(calls == 1 && seen == 1);
        assert(result == (mode == 0 ? 0 : mode == 1 ? -2 : -1));
        assert(valid == (mode != 2));
    }
    mode  = 3;
    calls = seen = pending_calls = 0;
    bool thrown                  = false;
    try {
        forward(context, 123, buffer, 16);
    } catch (const std::runtime_error &) {
        thrown = true;
    }
    assert(thrown && calls == 1 && !seen &&
           pending_calls == 1); // Unknown before original throws; no failed-result read.
    assert(vbc_pw_readback_forward_configure((void *)&original, &a11) == -1);
}
