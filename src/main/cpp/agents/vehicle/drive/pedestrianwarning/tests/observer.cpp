#include "observer.h"
#include <cassert>
#include <cstring>
int main() {
    VbcPwIdentity id  = {1, sizeof(id), 1, 1, 1, 1, 17};
    VbcPwInput    e   = {sizeof(e), 299, "soundEnable", 17, 1, 33, 100, 1, 0, 99, 99, 0, 1};
    VbcPwSnapshot out = {};
    out.size          = sizeof(out);
    assert(vbc_pw_observer_record(&e) == -1);
    auto bad          = id;
    bad.sound_integer = 0;
    assert(vbc_pw_observer_begin(&bad) == -2);
    bad                 = id;
    bad.visible_boolean = 0;
    assert(vbc_pw_observer_begin(&bad) == -2);
    bad     = id;
    bad.abi = 0;
    assert(vbc_pw_observer_begin(&bad) == -1);
    assert(vbc_pw_observer_begin(&id) == 0);
    assert(vbc_pw_observer_begin(&id) == -1);
    auto original = e;
    assert(vbc_pw_observer_record(&e) == 0);
    assert(std::memcmp(&e, &original, sizeof(e)) == 0);
    assert(vbc_pw_observer_snapshot(&out) == 0 && out.count == 1);
    assert(out.events[0].lifecycle_valid == 0 && out.events[0].power == 0 &&
           out.events[0].autocheck == 0);
    e.property_id = 303;
    e.name        = "turnRight";
    assert(vbc_pw_observer_record(&e) == 1);
    e      = original;
    e.name = "other";
    assert(vbc_pw_observer_record(&e) == 1);
    e                          = original;
    e.original_completed_on_ui = 0;
    assert(vbc_pw_observer_record(&e) == -1);
    e                  = original;
    e.process_identity = 18;
    assert(vbc_pw_observer_record(&e) == -1);
    e                 = original;
    e.screen_identity = 34;
    assert(vbc_pw_observer_record(&e) == -1);
    e              = original;
    e.monotonic_ns = 99;
    assert(vbc_pw_observer_record(&e) == -1);
    e          = original;
    e.ui_epoch = 0;
    assert(vbc_pw_observer_record(&e) == -1);
    e       = original;
    e.theme = 1;
    assert(vbc_pw_observer_record(&e) == 0);
    e                 = original;
    e.ui_epoch        = 2;
    e.screen_identity = 34;
    e.monotonic_ns    = 101;
    e.lifecycle_valid = 1;
    e.power           = 17;
    e.autocheck       = 1;
    assert(vbc_pw_observer_record(&e) == 0);
    assert(vbc_pw_observer_snapshot(&out) == 0);
    assert(out.events[2].autocheck == 1); // Preserve self-test, no mask/filter.
    e.ui_epoch = 1;
    assert(vbc_pw_observer_record(&e) == -1);
    e.ui_epoch = 2;
    for (unsigned i = 0; i < 70; i++) {
        e.monotonic_ns++;
        e.value = static_cast<int>(i);
        assert(vbc_pw_observer_record(&e) == 0);
    }
    assert(vbc_pw_observer_snapshot(&out) == 0 && out.count == 64 && out.overwritten == 9);
    assert(out.events[0].sequence == 10 && out.events[63].sequence == 73 &&
           out.events[63].value == 69);
    out.size = 0;
    assert(vbc_pw_observer_snapshot(&out) == -1);
    vbc_pw_observer_end();
    out.size = sizeof(out);
    assert(vbc_pw_observer_snapshot(&out) == -1);
    assert(vbc_pw_observer_record(&e) == -1);
    assert(vbc_pw_observer_begin(&id) == 0);
    assert(vbc_pw_observer_snapshot(&out) == 0 && out.count == 0 && out.overwritten == 0);
    vbc_pw_observer_end();
}
