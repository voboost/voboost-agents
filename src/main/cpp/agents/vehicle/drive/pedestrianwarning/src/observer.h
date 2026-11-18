#ifndef VBC_PW_VISUAL_OBSERVER_H
#define VBC_PW_VISUAL_OBSERVER_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Read-only instrumentation, not a suppression capability. Host forwards only
 * after the original OEM callback returned on its verified UI thread. No OEM
 * pointers or C++ objects are retained. A successful record proves an observed
 * callback, never rendered visibility, PW state, or mask application. */
#define VBC_PW_OBSERVER_ABI 1u
#define VBC_PW_OBSERVER_CAPACITY 64u
typedef struct {
    uint32_t abi, size;
    /* Structural receipt produced from actual owner/symbol/type probes. */
    uint32_t owner_light, visible_boolean, sound_integer, source_ownership;
    uint64_t process_identity;
} VbcPwIdentity;
typedef struct {
    uint32_t    size, property_id;
    const char *name;
    uint64_t    process_identity, ui_epoch, screen_identity, monotonic_ns;
    int32_t     value;
    /* Unknown is explicit: lifecycle_valid=0, never inferred from value. */
    uint32_t lifecycle_valid;
    int32_t  power, autocheck;
    uint32_t theme;
    /* true only on owner's verified current UI frame after original callback. */
    uint32_t original_completed_on_ui;
} VbcPwInput;
typedef struct {
    uint64_t sequence, process_identity, ui_epoch, screen_identity, monotonic_ns;
    int32_t  value, power, autocheck;
    uint32_t lifecycle_valid, theme;
} VbcPwObservation;
typedef struct {
    uint32_t         size, count;
    uint64_t         overwritten;
    VbcPwObservation events[VBC_PW_OBSERVER_CAPACITY];
} VbcPwSnapshot;
/* Calls are serialized by the host UI owner, including begin/end/snapshot.
 * No allocation, filesystem work, blocking, or application state writes. */
int  vbc_pw_observer_begin(const VbcPwIdentity *identity);
int  vbc_pw_observer_record(const VbcPwInput *input);
int  vbc_pw_observer_snapshot(VbcPwSnapshot *output);
void vbc_pw_observer_end(void);
#ifdef __cplusplus
}
#endif
#endif
