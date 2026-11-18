#include "observer.h"
namespace {
bool             active;
uint64_t         owner, sequence, overwritten, epoch, screen, clock_ns;
uint32_t         count, head;
VbcPwObservation events[VBC_PW_OBSERVER_CAPACITY];
bool             equal(const char *a, const char *b) {
    if (!a || !b) {
        return false;
    }
    for (unsigned n = 0; n < 65; n++) {
        if (a[n] != b[n]) {
            return false;
        }
        if (!b[n]) {
            return true;
        }
    }
    return false;
}
void clear() {
    active = false;
    owner = sequence = overwritten = epoch = screen = clock_ns = 0;
    count = head = 0;
}
} // namespace
extern "C" int vbc_pw_observer_begin(const VbcPwIdentity *id) {
    /* An active owner may only be replaced after explicit end: an accidental
     * second start cannot erase diagnostic evidence or cross process epochs. */
    if (active || !id || id->abi != VBC_PW_OBSERVER_ABI || id->size < sizeof(*id) ||
        !id->process_identity) {
        return -1;
    }
    if (id->owner_light != 1 || id->visible_boolean != 1 || id->sound_integer != 1 ||
        id->source_ownership != 1) {
        return -2;
    }
    clear();
    owner  = id->process_identity;
    active = true;
    return 0;
}
extern "C" int vbc_pw_observer_record(const VbcPwInput *in) {
    if (!active || !in || in->size < sizeof(*in) || in->process_identity != owner ||
        !in->original_completed_on_ui || !in->ui_epoch || !in->screen_identity ||
        !in->monotonic_ns || in->lifecycle_valid > 1) {
        return -1;
    }
    /* Name+probed integer descriptor identifies the semantic property. Numeric
     * IDs vary by firmware and are retained only as diagnostic input. */
    if (!equal(in->name, "soundEnable")) {
        return 1;
    }
    if (in->ui_epoch < epoch ||
        (in->ui_epoch == epoch && screen && screen != in->screen_identity) ||
        in->monotonic_ns < clock_ns) {
        return -1;
    }
    epoch               = in->ui_epoch;
    screen              = in->screen_identity;
    clock_ns            = in->monotonic_ns;
    VbcPwObservation &e = events[head];
    e.sequence          = ++sequence;
    e.process_identity  = owner;
    e.ui_epoch          = epoch;
    e.screen_identity   = screen;
    e.monotonic_ns      = clock_ns;
    e.value             = in->value;
    e.lifecycle_valid   = in->lifecycle_valid;
    e.power             = in->lifecycle_valid ? in->power : 0;
    e.autocheck         = in->lifecycle_valid ? in->autocheck : 0;
    e.theme             = in->theme;
    head                = (head + 1) % VBC_PW_OBSERVER_CAPACITY;
    if (count < VBC_PW_OBSERVER_CAPACITY) {
        ++count;
    } else {
        ++overwritten;
    }
    return 0;
}
extern "C" int vbc_pw_observer_snapshot(VbcPwSnapshot *out) {
    if (!active || !out || out->size < sizeof(*out)) {
        return -1;
    }
    out->count           = count;
    out->overwritten     = overwritten;
    const uint32_t first = (head + VBC_PW_OBSERVER_CAPACITY - count) % VBC_PW_OBSERVER_CAPACITY;
    for (uint32_t i = 0; i < count; i++) {
        out->events[i] = events[(first + i) % VBC_PW_OBSERVER_CAPACITY];
    }
    return 0;
}
extern "C" void vbc_pw_observer_end() {
    clear();
}
