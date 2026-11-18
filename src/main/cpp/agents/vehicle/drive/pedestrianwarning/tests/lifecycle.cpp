#include "lifecycle.h"
#include <assert.h>
static void          *context = (void *)0x1000;
static VbcPwLifecycle snapshot() {
    VbcPwLifecycle value = {};
    value.size           = sizeof(value);
    vbc_pw_lifecycle_snapshot(&value);
    return value;
}
static void learn(unsigned power, unsigned autocheck, bool readback = true) {
    vbc_pw_lifecycle_begin(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_integer(context, autocheck, 0, 1);
    vbc_pw_lifecycle_end(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_begin(VBC_PW_OPERATION_OPEN, 1);
    vbc_pw_lifecycle_integer(context, power, 17, 1);
    vbc_pw_lifecycle_integer(context, power + 1, 0, 1);
    vbc_pw_lifecycle_integer(context, power + 2, 0, 1);
    vbc_pw_lifecycle_integer(context, power + 3, 1, 1);
    vbc_pw_lifecycle_end(VBC_PW_OPERATION_OPEN, 1);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_begin(VBC_PW_SOUND_READ, 1);
    vbc_pw_lifecycle_read(context, power, 1);
    vbc_pw_lifecycle_read(context, power + 10, 1);
    vbc_pw_lifecycle_read(context, power + 11, 1);
    vbc_pw_lifecycle_read(context, autocheck, 1);
    if (readback) {
        vbc_pw_lifecycle_readback(context, power, 1, 17, 1);
        vbc_pw_lifecycle_readback(context, autocheck, 1, 0, 1);
    }
    vbc_pw_lifecycle_end(VBC_PW_SOUND_READ, 1);
}
int main() {
    assert(vbc_pw_lifecycle_family(VBC_PW_LIFECYCLE_A11_POWER) == 0);
    assert(vbc_pw_lifecycle_snapshot(nullptr) == -1);
    VbcPwLifecycle undersized = {};
    undersized.size           = sizeof(undersized) - 1;
    assert(vbc_pw_lifecycle_snapshot(&undersized) == -1);
    assert(!snapshot().valid); // Late attachment cannot invent prior callbacks.
    vbc_pw_lifecycle_reset(0);
    vbc_pw_lifecycle_begin(VBC_PW_OPERATION_OPEN, 1);
    vbc_pw_lifecycle_integer(context, 44, 17, 1);
    vbc_pw_lifecycle_end(VBC_PW_OPERATION_OPEN, 1);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_reset(context);
    vbc_pw_lifecycle_begin(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_integer(context, 88, 1, 1);
    vbc_pw_lifecycle_end(VBC_PW_DELAY_OPEN, 1);
    assert(!snapshot().valid);
    learn(44, 88);
    vbc_pw_lifecycle_begin(VBC_PW_SOUND_READ, 1);
    vbc_pw_lifecycle_begin(VBC_PW_SOUND_READ, 1);
    assert(!snapshot().valid);
    learn(123, 987, false);
    assert(!snapshot().valid); // Completed calls/writes are not actual stored readback.
    learn(123, 987);
    assert(snapshot().valid && snapshot().power == 17 && snapshot().autocheck == 0);
    vbc_pw_lifecycle_integer(context, 987, 1, 2);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_readback(context, 987, 1, 1, 2);
    assert(snapshot().valid && snapshot().autocheck == 1);
    vbc_pw_lifecycle_integer(context, 123, 9, 2);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_readback(context, 123, 1, 9, 2);
    assert(snapshot().power == 9);
    auto previous = snapshot().epoch;
    vbc_pw_lifecycle_epoch();
    assert(!snapshot().valid && snapshot().context == (uint64_t)(uintptr_t)context &&
           snapshot().epoch > previous);
    vbc_pw_lifecycle_reset(0);
    learn(44, 88);
    assert(snapshot().valid); // Full genuine cycle learns a late-attached context.
    vbc_pw_lifecycle_unknown(context);
    assert(!snapshot().valid);
    auto old = snapshot().epoch;
    vbc_pw_lifecycle_reset(context);
    assert(!snapshot().valid && snapshot().epoch > old);
    learn(44, 88);
    assert(vbc_pw_lifecycle_integer_key(context, 44) == 1);
    assert(vbc_pw_lifecycle_integer_key(context, 999) == 0);
    vbc_pw_lifecycle_readback(context, 44, 0, 0, 1);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_readback(context, 44, 1, 17, 1);
    assert(snapshot().valid); // A fresh getter can recover after read failure.
    learn(44, 88);
    assert(snapshot().valid); // IDs are learned, not firmware constants.
    vbc_pw_lifecycle_other_type(context, 44);
    assert(!snapshot().valid);
    learn(44, 88);
    vbc_pw_lifecycle_integer((void *)0x2000, 44, 17, 1);
    assert(!snapshot().valid);
    learn(44, 88);
    vbc_pw_lifecycle_begin(VBC_PW_OPERATION_CLOSE, 1);
    vbc_pw_lifecycle_end(VBC_PW_OPERATION_CLOSE, 1);
    assert(!snapshot().valid);
    learn(44, 88);
    vbc_pw_lifecycle_begin(VBC_PW_SOUND_READ, 1);
    vbc_pw_lifecycle_read(context, 44, 2);
    vbc_pw_lifecycle_end(VBC_PW_SOUND_READ, 1);
    assert(!snapshot().valid);
    assert(vbc_pw_lifecycle_family(VBC_PW_LIFECYCLE_A9_STATE) == 0);
    vbc_pw_lifecycle_begin(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_integer(context, 555, 40, 1);
    vbc_pw_lifecycle_end(VBC_PW_DELAY_OPEN, 1);
    vbc_pw_lifecycle_begin(VBC_PW_OPERATION_OPEN, 1);
    vbc_pw_lifecycle_integer(context, 555, 10, 1);
    vbc_pw_lifecycle_end(VBC_PW_OPERATION_OPEN, 1);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_readback(context, 555, 1, 10, 1);
    assert(snapshot().valid && snapshot().normal_operation == 1 &&
           snapshot().family == VBC_PW_LIFECYCLE_A9_STATE && snapshot().power == 0 &&
           snapshot().autocheck == 0);
    vbc_pw_lifecycle_pending(context, 555);
    assert(!snapshot().valid);
    vbc_pw_lifecycle_readback(context, 555, 1, 40, 1);
    assert(snapshot().valid && snapshot().normal_operation == 0);
    vbc_pw_lifecycle_begin(VBC_PW_OPERATION_CLOSE, 1);
    vbc_pw_lifecycle_end(VBC_PW_OPERATION_CLOSE, 1);
    assert(!snapshot().valid);
}
