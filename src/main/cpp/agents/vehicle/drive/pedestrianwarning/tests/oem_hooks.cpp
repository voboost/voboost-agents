#include "oem_hooks.h"
#include "lifecycle.h"
#include <assert.h>
#include <stdexcept>
#include <string.h>
namespace {
uint32_t            family, calls, count;
bool                deny, throw_operation;
void               *context = (void *)0x1000;
void               *state   = (void *)0x2000;
const VbcPwOemHook *hooks;
void (*update)(void *, uint32_t, int32_t);
bool eq(const char *a, const char *b) {
    return !strcmp(a, b);
}
void init(void *self) {
    assert(self == context);
    ++calls;
}
void integer(void *self, uint32_t, int32_t) {
    assert(self == context);
    ++calls;
}
void floating(void *self, uint32_t, float value) {
    assert(self == context && value == 1.5f);
    ++calls;
}
void other(void *self, uint32_t, void *value) {
    assert(self == context && value == (void *)0x3000);
    ++calls;
}
void delay(void *self, uint32_t input) {
    assert(self == state && input == 7);
    ++calls;
    update(context, family == 1 ? 555 : 987, family == 1 ? 40 : 0);
}
void operation(void *self, uint32_t input) {
    assert(self == state && input == 7);
    ++calls;
    if (family == 1)
        update(context, 555, 10);
    else
        for (unsigned i = 0; i < 4; i++)
            update(context, 123 + i, i == 0 ? 17 : i == 3 ? 1 : 0);
    if (throw_operation)
        throw std::runtime_error("OEM operation failed");
}
void close(void *self, uint32_t input) {
    assert(self == state && input == 7);
    ++calls;
}
int32_t sound(void *data, uint32_t length, void *callback, uint32_t argument) {
    assert(data == (void *)0x4000 && length == 99 && callback == (void *)0x5000 && argument == 71);
    ++calls;
    unsigned keys[] = {123, 133, 134, 987};
    for (unsigned key : keys) {
        vbc_pw_lifecycle_read(context, key, 1);
        vbc_pw_lifecycle_readback(context, key, 1, key == 123 ? 17 : 0, 1);
    }
    return 42;
}
uint64_t thread() {
    return 1;
}
int bind(void *, const char *method, uint32_t return_kind, void **out) {
    if (deny)
        return -1;
    if (eq(method, "_Z25dataprocesser_soundEnablePvjPFbP19_vehicleconf_StructEj")) {
        assert(return_kind == VBC_PW_TYPE_SINT);
        *out = (void *)&sound;
        return 0;
    }
    assert(return_kind == VBC_PW_RETURN_VOID);
    if (strstr(method, "ContextData4init") || strstr(method, "ContextDataC1") ||
        strstr(method, "ContextDataD"))
        *out = (void *)&init;
    else if (strstr(method, "updateEji"))
        *out = (void *)&integer;
    else if (strstr(method, "updateEjf"))
        *out = (void *)&floating;
    else if (strstr(method, "updateEjPv"))
        *out = (void *)&other;
    else if (strstr(method, "AutocheckDelay4open"))
        *out = (void *)&delay;
    else if (strstr(method, "Operation4open"))
        *out = (void *)&operation;
    else
        *out = (void *)&close;
    return 0;
}
void *entry(const char *name) {
    for (unsigned i = 0; i < count; i++)
        if (eq(hooks[i].method, name))
            return hooks[i].entry;
    return nullptr;
}
VbcPwLifecycle snapshot() {
    VbcPwLifecycle value = {};
    value.size           = sizeof(value);
    vbc_pw_lifecycle_snapshot(&value);
    return value;
}
} // namespace
int main(int argc, char **) {
    family = argc > 1 ? VBC_PW_A9_BUFFER : VBC_PW_A11_OBJECT;
    assert(!vbc_pw_oem_hooks(&count) && count == 0);
    assert(vbc_pw_oem_hooks_prepare(0, bind, nullptr, thread) == -1);
    deny = true;
    assert(vbc_pw_oem_hooks_prepare(family, bind, nullptr, thread) == -2);
    assert(!vbc_pw_oem_hooks(&count) && count == 0);
    deny = false;
    assert(vbc_pw_oem_hooks_prepare(family, bind, nullptr, thread) == 0);
    hooks = vbc_pw_oem_hooks(&count);
    assert(hooks && count == (family == 1 ? 12 : 13));
    update = (void (*)(void *, uint32_t, int32_t))entry("_ZN12CContextData6updateEji");
    assert(update);
    auto initialize = (void (*)(void *))entry(family == 1 ? "_ZN12CContextDataC1Ev"
                                                          : "_ZN12CContextData4initEv");
    initialize(context);
    assert(calls == 1 && !snapshot().valid);
    auto delay_hook     = (void (*)(void *, uint32_t))entry("_ZN20CStateAutocheckDelay4openEj");
    auto operation_hook = (void (*)(void *, uint32_t))entry("_ZN15CStateOperation4openEj");
    delay_hook(state, 7);
    operation_hook(state, 7);
    assert(!snapshot().valid);
    if (family == 1) {
        vbc_pw_lifecycle_readback(context, 555, 1, 10, 1);
        assert(snapshot().valid && snapshot().normal_operation == 1 && snapshot().power == 0);
    } else {
        auto sound_hook = (int32_t (*)(void *, uint32_t, void *, uint32_t))entry(
                "_Z25dataprocesser_soundEnablePvjPFbP19_vehicleconf_StructEj");
        unsigned before = calls;
        assert(sound_hook((void *)0x4000, 99, (void *)0x5000, 71) == 42 && calls == before + 1);
        assert(snapshot().valid && snapshot().normal_operation == 1 && snapshot().power == 17);
    }
    auto float_hook = (void (*)(void *, uint32_t, float))entry("_ZN12CContextData6updateEjf");
    float_hook(context, family == 1 ? 555 : 123, 1.5f);
    assert(!snapshot().valid);
    initialize(context);
    delay_hook(state, 7);
    throw_operation = true;
    bool threw      = false;
    try {
        operation_hook(state, 7);
    } catch (const std::runtime_error &) {
        threw = true;
    }
    assert(threw && !snapshot().valid); // Unchanged original unwind, no successful end/readback.
    auto epoch = snapshot().epoch;
    initialize(context);
    assert(snapshot().epoch > epoch && !snapshot().valid);
    assert(vbc_pw_oem_hooks_prepare(family, bind, nullptr, thread) == -1);
}
