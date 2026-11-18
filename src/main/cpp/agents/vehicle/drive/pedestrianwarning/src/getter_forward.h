#ifndef VBC_PW_GETTER_FORWARD_H
#define VBC_PW_GETTER_FORWARD_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Install interposition only after this succeeds and exact named by-value OEM
 * getter capability is proven. Never decode or manufacture its return object. */
int   vbc_pw_getter_configure(void *original, uint64_t (*thread_identity)(void));
void *vbc_pw_getter_entry(void);
#ifdef __cplusplus
}
#endif
#endif
