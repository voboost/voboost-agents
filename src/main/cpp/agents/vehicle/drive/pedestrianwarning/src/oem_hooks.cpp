#include "oem_hooks.h"
#include "lifecycle.h"
namespace {
enum {
    ContextInit,
    ContextD1,
    ContextD2,
    DelayOpen,
    OperationOpen,
    OperationClose,
    StateInitOpen,
    StateExitOpen,
    AutocheckOpen,
    UpdateInteger,
    UpdateFloat,
    UpdateOther,
    SoundRead,
    Count
};
const char *names[Count] = {"_ZN12CContextData4initEv",
                            "_ZN12CContextDataD1Ev",
                            "_ZN12CContextDataD2Ev",
                            "_ZN20CStateAutocheckDelay4openEj",
                            "_ZN15CStateOperation4openEj",
                            "_ZN15CStateOperation5closeEj",
                            "_ZN10CStateInit4openEj",
                            "_ZN10CStateExit4openEj",
                            "_ZN15CStateAutocheck4openEj",
                            "_ZN12CContextData6updateEji",
                            "_ZN12CContextData6updateEjf",
                            "_ZN12CContextData6updateEjPv",
                            "_Z25dataprocesser_soundEnablePvjPFbP19_vehicleconf_StructEj"};
void       *original[Count];
uint64_t (*thread_identity)();
bool     configured;
uint32_t active_count;
void     init(void *self) {
    vbc_pw_lifecycle_reset(nullptr);
    ((void (*)(void *))original[ContextInit])(self);
    vbc_pw_lifecycle_reset(self);
}
void destroy(void *self, unsigned index) {
    vbc_pw_lifecycle_reset(nullptr);
    ((void (*)(void *))original[index])(self);
}
void d1(void *self) {
    destroy(self, ContextD1);
}
void d2(void *self) {
    destroy(self, ContextD2);
}
void state(void *self, uint32_t value, unsigned index, uint32_t marker) {
    uint64_t thread = thread_identity();
    vbc_pw_lifecycle_begin(marker, thread);
    ((void (*)(void *, uint32_t))original[index])(self, value);
    vbc_pw_lifecycle_end(marker, thread);
    // No catch: an original exception leaves the active capture unknown and
    // unwinds unchanged. No successful end/readback may be manufactured.
}
void delay(void *self, uint32_t value) {
    state(self, value, DelayOpen, VBC_PW_DELAY_OPEN);
}
void operation(void *self, uint32_t value) {
    state(self, value, OperationOpen, VBC_PW_OPERATION_OPEN);
}
void close(void *self, uint32_t value) {
    state(self, value, OperationClose, VBC_PW_OPERATION_CLOSE);
}
void epoch(void *self, uint32_t value, unsigned index) {
    vbc_pw_lifecycle_epoch();
    ((void (*)(void *, uint32_t))original[index])(self, value);
}
void state_init(void *self, uint32_t value) {
    epoch(self, value, StateInitOpen);
}
void state_exit(void *self, uint32_t value) {
    epoch(self, value, StateExitOpen);
}
void autocheck(void *self, uint32_t value) {
    epoch(self, value, AutocheckOpen);
}
void integer(void *self, uint32_t key, int32_t value) {
    vbc_pw_lifecycle_integer(self, key, value, thread_identity());
    ((void (*)(void *, uint32_t, int32_t))original[UpdateInteger])(self, key, value);
    // An original may do nested reads before committing its write. They cannot
    // remain successful readback of the post-call stored value.
    vbc_pw_lifecycle_pending(self, key);
}
void floating(void *self, uint32_t key, float value) {
    vbc_pw_lifecycle_other_type(self, key);
    ((void (*)(void *, uint32_t, float))original[UpdateFloat])(self, key, value);
}
void other(void *self, uint32_t key, void *value) {
    vbc_pw_lifecycle_other_type(self, key);
    ((void (*)(void *, uint32_t, void *))original[UpdateOther])(self, key, value);
}
int32_t sound(void *data, uint32_t length, void *callback, uint32_t argument) {
    uint64_t thread = thread_identity();
    vbc_pw_lifecycle_begin(VBC_PW_SOUND_READ, thread);
    int32_t result = ((int32_t (*)(void *, uint32_t, void *, uint32_t))original[SoundRead])(
            data, length, callback, argument);
    vbc_pw_lifecycle_end(VBC_PW_SOUND_READ, thread);
    return result;
}
VbcPwOemHook hooks[Count]   = {};
void        *entries[Count] = {(void *)&init,       (void *)&d1,         (void *)&d2,
                               (void *)&delay,      (void *)&operation,  (void *)&close,
                               (void *)&state_init, (void *)&state_exit, (void *)&autocheck,
                               (void *)&integer,    (void *)&floating,   (void *)&other,
                               (void *)&sound};
} // namespace
extern "C" int vbc_pw_oem_hooks_prepare(uint32_t family, VbcPwBindOriginal bind, void *user,
                                        uint64_t (*thread)(void)) {
    // A9 uses constructor + single state-machine readback, not A11 init/sound
    // handler. Its normal predicate never fabricates power17/autocheck0.
    if ((family != VBC_PW_A11_OBJECT && family != VBC_PW_A9_BUFFER) || configured || !bind ||
        !thread) {
        return -1;
    }
    uint32_t count           = family == VBC_PW_A9_BUFFER ? SoundRead : Count;
    void    *resolved[Count] = {};
    for (unsigned i = 0; i < count; i++) {
        const char *name = family == VBC_PW_A9_BUFFER && i == ContextInit ? "_ZN12CContextDataC1Ev"
                                                                          : names[i];
        if (bind(user, name, i == SoundRead ? VBC_PW_TYPE_SINT : VBC_PW_RETURN_VOID,
                 &resolved[i]) != 0 ||
            !resolved[i]) {
            return -2;
        }
        for (unsigned j = 0; j < Count; j++) {
            if (resolved[i] == entries[j]) {
                return -2;
            }
        }
    }
    if (vbc_pw_lifecycle_family(family) != 0) {
        return -2;
    }
    for (unsigned i = 0; i < count; i++) {
        original[i] = resolved[i];
        hooks[i]    = {family == VBC_PW_A9_BUFFER && i == ContextInit ? "_ZN12CContextDataC1Ev"
                                                                      : names[i],
                    entries[i]};
    }
    thread_identity = thread;
    active_count    = count;
    configured      = true;
    return 0;
}
extern "C" const VbcPwOemHook *vbc_pw_oem_hooks(uint32_t *count) {
    if (!count) {
        return nullptr;
    }
    *count = configured ? active_count : 0;
    return configured ? hooks : nullptr;
}
