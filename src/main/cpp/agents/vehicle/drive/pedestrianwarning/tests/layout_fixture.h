#ifndef VBC_PW_TEST_LAYOUT_FIXTURE_H
#define VBC_PW_TEST_LAYOUT_FIXTURE_H
#include "layout.h"
#include <cstring>
inline int fixture_layout(const char *type, const char *path, VbcPwLayoutField *out) {
    if (!strcmp(path, "$size"))
        *out = {VBC_PW_LAYOUT_SIZE,
                strstr(type, "PropertyStorage")    ? 64u
                : strstr(type, "ValueSourceEntry") ? 24u
                                                   : 1u,
                0};
    else if (!strcmp(path, "value"))
        *out = {VBC_PW_LAYOUT_BOOL, 1, 0};
    else if (!strcmp(path, "descriptor"))
        *out = {VBC_PW_LAYOUT_POINTER, 8, 8};
    else if (!strcmp(path, "flags"))
        *out = {VBC_PW_LAYOUT_U32, 4, 16};
    else if (strstr(path, "_M_start"))
        *out = {VBC_PW_LAYOUT_POINTER, 8, 24};
    else if (strstr(path, "_M_finish"))
        *out = {VBC_PW_LAYOUT_POINTER, 8, 32};
    else if (strstr(path, "_M_end_of_storage"))
        *out = {VBC_PW_LAYOUT_POINTER, 8, 40};
    else if (!strcmp(path, "valueSource"))
        *out = {VBC_PW_LAYOUT_POINTER, 8, 0};
    else if (!strcmp(path, "owner"))
        *out = {VBC_PW_LAYOUT_POINTER, 8, 8};
    else if (!strcmp(path, "precedence"))
        *out = {VBC_PW_LAYOUT_U32, 4, 16};
    else
        return -1;
    return 0;
}
#endif
