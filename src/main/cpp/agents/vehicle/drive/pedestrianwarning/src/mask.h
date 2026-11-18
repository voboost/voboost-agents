#ifndef VBC_PW_VISUAL_MASK_H
#define VBC_PW_VISUAL_MASK_H
#include "observer.h"
#ifdef __cplusplus
extern "C" {
#endif
/* Exact target symbol adapter. All arguments are borrowed on admitted UI owner.
 * property_object belongs to the proven PW icon container. The owner pins it
 * through the return of remove. */
typedef struct {
    uint32_t size;
    uint32_t boolean_source_abi_verified;
    void (*add)(void *, void *, void *, uint32_t, void *);
    void (*remove)(void *, void *, void *, void *);
    const void *(*top)(const void *, void *);
    const void *(*final_value)(const void *, void *);
    /* Exact owner probe must search all source entries, not just current top. */
    int (*contains)(const void *, void *, const void *, const void *);
    int (*read_boolean)(const void *, unsigned char *);
} VbcPwMaskApi;
typedef struct {
    uint32_t size;
    uint64_t process_identity, ui_epoch, screen_identity;
    uint32_t enabled;
} VbcPwMaskFrame;
/* One instance for the proven PW icon. No allocation or saved OEM baseline. */
typedef struct {
    uint32_t size, active, attached, reload_required;
    uint64_t process_identity, ui_epoch, screen_identity;
    void         *property_object, *visible_descriptor;
    VbcPwMaskApi api;
    unsigned char hidden;
} VbcPwMask;
/* The backend proves the exact attached icon container before initialization. */
int vbc_pw_mask_begin(VbcPwMask *, const VbcPwIdentity *, const VbcPwMaskApi *,
                      void *property_object, void *visible_descriptor, uint64_t ui_epoch,
                      uint64_t screen_identity);
enum VbcPwMaskFailure {
    VBC_PW_MASK_NOT_EFFECTIVE = -3,
    VBC_PW_MASK_READBACK_FAILED = -4,
};
/* 0=no mask (restored), 1=our source currently masks Node.Visible;
 * negative=unsupported/restore failure. This is never physical PW state. */
int vbc_pw_mask_frame(VbcPwMask *, const VbcPwMaskFrame *);
/* Remove exactly our source+cookie; latest OEM sources remain in place.
 * No writes of an old boolean, no removeLocalValue, no CAN/OEM command. */
int vbc_pw_mask_end(VbcPwMask *);
#ifdef __cplusplus
}
#endif
#endif
