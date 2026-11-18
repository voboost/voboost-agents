#include "lifecycle.h"
namespace {
unsigned lock, lost;
struct State {
    uint64_t epoch, context, thread;
    uint32_t marker, count, keys[4], power_key, auto_key;
    uint32_t family, state_key;
    int32_t  values[4], power, autocheck;
    int32_t  delay_value, normal_value, state_value;
    bool     delay, operation, reads, conflict, power_seen, auto_seen, state_seen;
} s;
bool enter(bool writer = true) {
    for (unsigned i = 0; i < 8; i++) {
        unsigned expected = 0;
        if (__atomic_compare_exchange_n(&lock, &expected, 1, false, __ATOMIC_ACQUIRE,
                                        __ATOMIC_RELAXED)) {
            return true;
        }
    }
    if (writer) {
        __atomic_store_n(&lost, 1, __ATOMIC_RELEASE);
    }
    return false;
}
void leave() {
    __atomic_store_n(&lock, 0, __ATOMIC_RELEASE);
}
void invalidate() {
    s.delay = s.operation = s.reads = s.power_seen = s.auto_seen = s.state_seen = false;
    s.conflict                                                                  = true;
}
void reset(uint64_t context) {
    uint64_t epoch  = s.epoch;
    uint32_t family = s.family;
    if (epoch >= 9007199254740991ULL) {
        invalidate();
        return;
    }
    s         = {};
    s.family  = family;
    s.epoch   = epoch + 1;
    s.context = context;
    __atomic_store_n(&lost, 0, __ATOMIC_RELEASE);
}
bool actual(const void *context) {
    return context && s.context == (uint64_t)(uintptr_t)context;
}
} // namespace
extern "C" int vbc_pw_lifecycle_family(uint32_t family) {
    if (family < 1 || family > 2 || !enter()) {
        return -1;
    }
    s.family = family;
    reset(0);
    leave();
    return 0;
}
extern "C" void vbc_pw_lifecycle_reset(const void *context) {
    if (!enter()) {
        return;
    }
    reset((uint64_t)(uintptr_t)context);
    leave();
}
extern "C" void vbc_pw_lifecycle_epoch() {
    if (!enter()) {
        return;
    }
    reset(s.context);
    leave();
}
extern "C" void vbc_pw_lifecycle_unknown(const void *context) {
    if (!enter()) {
        return;
    }
    if (actual(context)) {
        invalidate();
    }
    leave();
}
extern "C" void vbc_pw_lifecycle_begin(uint32_t marker, uint64_t thread) {
    if (!enter()) {
        return;
    }
    if (!thread || marker < 1 || marker > 4 || s.marker) {
        invalidate();
        s.marker = 0;
        leave();
        return;
    }
    if (marker == VBC_PW_DELAY_OPEN) {
        reset(s.context); // Real self-test start is a new lifecycle, including reused pointers.
    }
    if (marker == VBC_PW_OPERATION_OPEN) {
        s.operation = s.reads = s.state_seen = false;
    }
    if (marker == VBC_PW_OPERATION_CLOSE) {
        s.operation = s.reads = s.state_seen = false;
    }
    s.marker = marker;
    s.thread = thread;
    s.count  = 0;
    for (unsigned i = 0; i < 4; i++) {
        s.keys[i]   = 0;
        s.values[i] = 0;
    }
    leave();
}
extern "C" void vbc_pw_lifecycle_integer(const void *context, uint32_t key, int32_t value,
                                         uint64_t thread) {
    if (!enter()) {
        return;
    }
    if (!s.context && context && s.marker == VBC_PW_DELAY_OPEN && thread == s.thread &&
        s.count == 0) {
        s.context = (uint64_t)(uintptr_t)context;
    }
    if (!actual(context)) {
        invalidate();
        leave();
        return;
    }
    // Pending writes invalidate prior readback even if the write later silently
    // fails. Only a successful getter can publish the stored scalar again.
    if (s.family == VBC_PW_LIFECYCLE_A11_POWER && s.delay && key == s.auto_key) {
        s.auto_seen = false;
    }
    if (s.family == VBC_PW_LIFECYCLE_A11_POWER && s.operation && key == s.power_key) {
        s.power_seen = false;
    }
    if (s.family == VBC_PW_LIFECYCLE_A9_STATE && s.delay && key == s.state_key) {
        s.state_seen = false;
    }
    if (s.marker == VBC_PW_DELAY_OPEN || s.marker == VBC_PW_OPERATION_OPEN) {
        if (thread != s.thread || s.count >= 4) {
            invalidate();
            leave();
            return;
        }
        s.keys[s.count]   = key;
        s.values[s.count] = value;
        ++s.count;
    }
    leave();
}
extern "C" void vbc_pw_lifecycle_other_type(const void *context, uint32_t key) {
    if (!enter()) {
        return;
    }
    if (actual(context) &&
        ((s.delay && key == s.auto_key) || (s.operation && key == s.power_key) ||
         (s.family == VBC_PW_LIFECYCLE_A9_STATE && s.delay && key == s.state_key) || s.marker)) {
        invalidate();
    }
    leave();
}
extern "C" void vbc_pw_lifecycle_read(const void *context, uint32_t key, uint64_t thread) {
    if (!enter()) {
        return;
    }
    if (s.marker == VBC_PW_SOUND_READ) {
        if (!actual(context) || thread != s.thread || s.count >= 4) {
            invalidate();
            leave();
            return;
        }
        s.keys[s.count++] = key;
    }
    leave();
}
extern "C" int vbc_pw_lifecycle_integer_key(const void *context, uint32_t key) {
    if (!enter(false)) {
        return 0;
    }
    bool known = actual(context) && !s.conflict && !__atomic_load_n(&lost, __ATOMIC_ACQUIRE) &&
                 ((s.family == VBC_PW_LIFECYCLE_A11_POWER &&
                   ((s.delay && key == s.auto_key) || (s.operation && key == s.power_key))) ||
                  (s.family == VBC_PW_LIFECYCLE_A9_STATE && s.delay && key == s.state_key));
    leave();
    return known ? 1 : 0;
}
extern "C" void vbc_pw_lifecycle_pending(const void *context, uint32_t key) {
    if (!enter()) {
        return;
    }
    if (!actual(context)) {
        invalidate();
        leave();
        return;
    }
    if (s.family == VBC_PW_LIFECYCLE_A11_POWER && s.delay && key == s.auto_key) {
        s.auto_seen = false;
    }
    if (s.family == VBC_PW_LIFECYCLE_A11_POWER && s.operation && key == s.power_key) {
        s.power_seen = false;
    }
    if (s.family == VBC_PW_LIFECYCLE_A9_STATE && s.delay && key == s.state_key) {
        s.state_seen = false;
    }
    leave();
}
extern "C" void vbc_pw_lifecycle_readback(const void *context, uint32_t key, uint32_t valid,
                                          int32_t value, uint64_t thread) {
    if (!enter()) {
        return;
    }
    if (!actual(context) || !thread || valid > 1 || (s.marker && s.thread != thread)) {
        invalidate();
        leave();
        return;
    }
    if (s.family == VBC_PW_LIFECYCLE_A11_POWER && s.delay && key == s.auto_key) {
        s.auto_seen = valid == 1;
        if (valid) {
            s.autocheck = value;
        }
    }
    if (s.family == VBC_PW_LIFECYCLE_A11_POWER && s.operation && key == s.power_key) {
        s.power_seen = valid == 1;
        if (valid) {
            s.power = value;
        }
    }
    if (s.family == VBC_PW_LIFECYCLE_A9_STATE && s.delay && s.operation && key == s.state_key) {
        s.state_seen = valid == 1;
        if (valid) {
            s.state_value = value;
        }
    }
    leave();
}
extern "C" void vbc_pw_lifecycle_end(uint32_t marker, uint64_t thread) {
    if (!enter()) {
        return;
    }
    if (marker != s.marker || thread != s.thread || s.conflict) {
        invalidate();
        s.marker = 0;
        leave();
        return;
    }
    if (s.family == VBC_PW_LIFECYCLE_A9_STATE && marker == VBC_PW_DELAY_OPEN) {
        if (s.count != 1) {
            invalidate();
        } else {
            s.state_key   = s.keys[0];
            s.delay_value = s.values[0];
            s.delay       = true;
            s.state_seen  = false;
        }
    } else if (s.family == VBC_PW_LIFECYCLE_A9_STATE && marker == VBC_PW_OPERATION_OPEN) {
        if (!s.delay || s.count != 1 || s.keys[0] != s.state_key || s.values[0] == s.delay_value) {
            invalidate();
        } else {
            s.normal_value = s.values[0];
            s.operation    = true;
            s.state_seen   = false;
        }
    } else if (s.family == VBC_PW_LIFECYCLE_A11_POWER && marker == VBC_PW_DELAY_OPEN) {
        if (s.count != 1 || s.values[0] != 0) {
            invalidate();
        } else {
            s.auto_key  = s.keys[0];
            s.auto_seen = false;
            s.delay     = true;
        }
    } else if (s.family == VBC_PW_LIFECYCLE_A11_POWER && marker == VBC_PW_OPERATION_OPEN) {
        bool shape = s.delay && s.count == 4 && s.values[0] == 17 && s.values[1] == 0 &&
                     s.values[2] == 0 && s.values[3] == 1;
        for (unsigned i = 0; i < 4; i++) {
            for (unsigned j = 0; j < i; j++) {
                if (s.keys[i] == s.keys[j]) {
                    shape = false;
                }
            }
        }
        if (!shape || s.keys[0] == s.auto_key) {
            invalidate();
        } else {
            s.power_key  = s.keys[0];
            s.power_seen = false;
            s.operation  = true;
        }
    } else if (s.family == VBC_PW_LIFECYCLE_A11_POWER && marker == VBC_PW_SOUND_READ) {
        bool shape = s.operation && s.delay && s.count == 4 && s.keys[0] == s.power_key &&
                     s.keys[3] == s.auto_key;
        for (unsigned i = 0; i < 4; i++) {
            for (unsigned j = 0; j < i; j++) {
                if (s.keys[i] == s.keys[j]) {
                    shape = false;
                }
            }
        }
        if (!shape) {
            invalidate();
        } else {
            s.reads = true;
        }
    }
    s.marker = 0;
    s.thread = 0;
    s.count  = 0;
    leave();
}
extern "C" int vbc_pw_lifecycle_snapshot(VbcPwLifecycle *out) {
    if (!out || out->size < sizeof(*out)) {
        return -1;
    }
    out->valid            = 0;
    out->normal_operation = 0;
    if (!enter(false)) {
        return 0;
    }
    out->epoch     = s.epoch;
    out->context   = s.context;
    out->power     = s.power;
    out->autocheck = s.autocheck;
    out->family    = s.family;
    bool values    = s.family == VBC_PW_LIFECYCLE_A11_POWER ? s.reads && s.power_seen && s.auto_seen
                     : s.family == VBC_PW_LIFECYCLE_A9_STATE ? s.state_seen
                                                             : false;
    bool valid     = s.context && s.epoch && !s.marker && !s.conflict &&
                 !__atomic_load_n(&lost, __ATOMIC_ACQUIRE) && s.delay && s.operation && values;
    if (valid) {
        out->normal_operation = s.family == VBC_PW_LIFECYCLE_A9_STATE
                                        ? (s.state_value == s.normal_value ? 1 : 0)
                                        : (s.power == 17 && s.autocheck == 0 ? 1 : 0);
    }
    out->valid = valid ? 1 : 0;
    leave();
    return valid ? 1 : 0;
}
