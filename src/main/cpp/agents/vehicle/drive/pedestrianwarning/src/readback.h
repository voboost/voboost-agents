#ifndef VBC_PW_READBACK_H
#define VBC_PW_READBACK_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {
    VBC_PW_A9_BUFFER  = 1,
    VBC_PW_A11_OBJECT = 2
};
enum {
    VBC_PW_TYPE_SINT       = 1,
    VBC_PW_TYPE_BOOL       = 2,
    VBC_PW_TYPE_CHAR_ARRAY = 3,
    VBC_PW_TYPE_UNION      = 4,
    VBC_PW_TYPE_CLASS      = 5,
    VBC_PW_TYPE_GNU_STRING = 6,
    VBC_PW_RETURN_INDIRECT = 7,
    VBC_PW_BUFFER_COPY     = 8
};
typedef struct {
    uint32_t kind, bytes, offset, count;
} VbcPwTypeField;
typedef struct {
    uint32_t size;
    void    *user;
    /* Trusted host must probe the named method's actual ELF/type/behavior owner.
     * No static firmware hash or module-supplied affirmative flags are admission.
     * An absent structural producer leaves this adapter offline. */
    int (*probe)(void *, const char *method, const char *type, const char *member,
                 VbcPwTypeField *);
    int (*read)(const void *source, void *target, uint32_t bytes);
    /* Independently learned semantic property with a current integer type.
     * Unknown/type change must return0; never select by numeric firmware ID. */
    int (*integer_key)(const void *context, uint32_t key);
    /* Nonthrowing host callback clears old proof BEFORE original getter. A thrown
     * original must leave unknown, without inspecting any unfinished object. */
    void (*pending)(void *user, const void *context, uint32_t key);
    void (*observe)(void *user, const void *context, uint32_t key, uint32_t valid, int32_t value);
} VbcPwReadbackApi;
typedef struct {
    uint32_t         size, family;
    VbcPwReadbackApi api;
} VbcPwReadback;
int vbc_pw_readback_prepare(VbcPwReadback *, uint32_t family, const VbcPwReadbackApi *);
/* Invoke only AFTER the original getter returned normally, before its caller
 * resumes. Neither adapter copies, destroys or takes ownership of an object. */
int vbc_pw_readback_a9_after(VbcPwReadback *, const void *context, uint32_t key, const void *buffer,
                             uint32_t length, int32_t result);
int vbc_pw_readback_a11_after(VbcPwReadback *, const void *context, uint32_t key,
                              const void *original_sret);
#ifdef __cplusplus
}
#endif
#endif
