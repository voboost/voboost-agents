#include "layout.h"
#include <cassert>
#include <cstring>
namespace {
unsigned calls, bad;
int      query(void *, const char *type, const char *path, VbcPwLayoutField *out) {
    ++calls;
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
    if (calls == bad)
        out->offset++;
    return 0;
}
} // namespace
int main() {
    assert(vbc_pw_layout_admit(nullptr, nullptr) == -1);
    assert(vbc_pw_layout_admit(query, nullptr) == 0 && calls == 13);
    for (unsigned i = 1; i <= 13; i++) {
        calls = 0;
        bad   = i;
        assert(vbc_pw_layout_admit(query, nullptr) == -1 && calls == i);
    }
}
