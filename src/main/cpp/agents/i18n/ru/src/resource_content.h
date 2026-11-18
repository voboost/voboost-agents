#ifndef VBC_PRIVATE_RESOURCE_CONTENT_H
#define VBC_PRIVATE_RESOURCE_CONTENT_H
#include "resource_host.h"
/* Producer must bind these metadata facts to the current mapped executable and
 * original functions, not a profile. Absent producer means unsupported. */
struct VbcResourceContentField {
    uint32_t kind, bytes, offset, count;
};
struct VbcResourceContentProofV1 {
    uint32_t abi, size;
    int (*query)(const char *type, const char *member, VbcResourceContentField *);
    int (*function)(const char *symbol, const void *address);
    int (*current)();
};
extern "C" int vbc_resource_content_initialize(const VbcHostV2 *,
                                               const VbcResourceContentProofV1 *);
/* read_value output is copied, borrowed only until the next read_value call.
 * ResourceHost compares immediately; callers must copy before another read. */
extern "C" const VbcPrivateLocaleContentV1 *vbc_resource_content_v1();
#endif
