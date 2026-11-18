#ifndef VBC_PW_LAYOUT_H
#define VBC_PW_LAYOUT_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {
    VBC_PW_LAYOUT_SIZE    = 1,
    VBC_PW_LAYOUT_POINTER = 2,
    VBC_PW_LAYOUT_U32     = 3,
    VBC_PW_LAYOUT_BOOL    = 4
};
typedef struct {
    uint32_t kind, bytes, offset;
} VbcPwLayoutField;
/* Host queries must originate in the actual mapped owner's bounded type
 * evidence. Module-supplied affirmative flags are not an admission source. */
typedef int (*VbcPwLayoutQuery)(void *, const char *type, const char *path, VbcPwLayoutField *);
int vbc_pw_layout_admit(VbcPwLayoutQuery, void *user);
#ifdef __cplusplus
}
#endif
#endif
