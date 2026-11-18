#include "mask.h"
namespace {
bool identity(const VbcPwIdentity *i, const VbcPwMaskApi *a) {
    return i && i->abi == 1 && i->size >= sizeof(*i) && i->process_identity &&
           i->owner_light == 1 && i->visible_boolean == 1 && i->sound_integer == 1 &&
           i->source_ownership == 1 && a && a->size >= sizeof(*a) &&
           a->boolean_source_abi_verified == 1 && a->add && a->remove && a->top && a->final_value &&
           a->contains && a->read_boolean;
}
int restore(VbcPwMask *m) {
    if (!m->attached) {
        return 0;
    }
    m->api.remove(m->property_object, m->visible_descriptor, &m->hidden, m);
    if (m->api.contains(m->property_object, m->visible_descriptor, &m->hidden, m) != 0) {
        m->reload_required = 1;
        return -2;
    }
    m->attached = 0;
    return 0;
}
} // namespace
extern "C" int vbc_pw_mask_begin(VbcPwMask *m, const VbcPwIdentity *i, const VbcPwMaskApi *a,
                                 void *obj, void *desc, uint64_t epoch, uint64_t screen) {
    if (!m || m->size < sizeof(*m) || m->active || m->attached || m->reload_required ||
        !identity(i, a) || !obj || !desc || !epoch || !screen) {
        return -1;
    }
    m->api                = *a;
    m->property_object    = obj;
    m->visible_descriptor = desc;
    m->ui_epoch           = epoch;
    m->screen_identity    = screen;
    m->process_identity   = i->process_identity;
    m->hidden             = 0;
    m->active             = 1;
    return 0;
}
extern "C" int vbc_pw_mask_frame(VbcPwMask *m, const VbcPwMaskFrame *f) {
    if (!m || m->size < sizeof(*m) || !m->active || m->reload_required) {
        return -1;
    }
    if (!f || f->size < sizeof(*f) || f->process_identity != m->process_identity ||
        f->ui_epoch != m->ui_epoch || f->screen_identity != m->screen_identity) {
        /* Host still pins the old node: restore it before accepting another epoch. */
        int result = restore(m);
        m->active  = 0;
        return result < 0 ? result : -1;
    }
    if (f->enabled != 1) {
        return restore(m);
    }
    if (!m->attached) {
        /* StateManager precedence2 shadows class/style/state sources without
         * overwriting local3. OEM add rejects Local3 for externally owned sources. */
        m->api.add(m->property_object, m->visible_descriptor, &m->hidden, 2, m);
        m->attached = 1;
    }
    const void *top = m->api.top(m->property_object, m->visible_descriptor);
    const void *actual = m->api.final_value(m->property_object, m->visible_descriptor);
    unsigned char boolean = 255;
    if (top == &m->hidden && actual && m->api.read_boolean(actual, &boolean) == 0 &&
        boolean == 0) {
        return 1;
    }
    int result = restore(m);
    if (result < 0) {
        return result;
    }
    return top == &m->hidden ? VBC_PW_MASK_READBACK_FAILED : VBC_PW_MASK_NOT_EFFECTIVE;
}
extern "C" int vbc_pw_mask_end(VbcPwMask *m) {
    if (!m || m->size < sizeof(*m)) {
        return -1;
    }
    int result = restore(m);
    if (result < 0) {
        return result;
    }
    m->active = 0;
    return m->reload_required ? -2 : 0;
}
