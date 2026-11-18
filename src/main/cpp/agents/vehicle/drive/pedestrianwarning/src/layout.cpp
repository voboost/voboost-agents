#include "layout.h"
namespace {
struct Requirement {
    const char *type;
    const char *path;
    uint32_t    kind, bytes, offset;
};
const Requirement requirements[] = {
        {"kanzi::AbstractPropertyTypeDescriptor::PropertyStorage", "$size", VBC_PW_LAYOUT_SIZE, 64,
         0},
        {"kanzi::AbstractPropertyTypeDescriptor::PropertyStorage", "descriptor",
         VBC_PW_LAYOUT_POINTER, 8, 8},
        {"kanzi::AbstractPropertyTypeDescriptor::PropertyStorage", "flags", VBC_PW_LAYOUT_U32, 4,
         16},
        {"kanzi::AbstractPropertyTypeDescriptor::PropertyStorage",
         "valueSourceEntries._M_impl._M_start", VBC_PW_LAYOUT_POINTER, 8, 24},
        {"kanzi::AbstractPropertyTypeDescriptor::PropertyStorage",
         "valueSourceEntries._M_impl._M_finish", VBC_PW_LAYOUT_POINTER, 8, 32},
        {"kanzi::AbstractPropertyTypeDescriptor::PropertyStorage",
         "valueSourceEntries._M_impl._M_end_of_storage", VBC_PW_LAYOUT_POINTER, 8, 40},
        {"kanzi::AbstractPropertyTypeDescriptor::ValueSourceEntry", "$size", VBC_PW_LAYOUT_SIZE, 24,
         0},
        {"kanzi::AbstractPropertyTypeDescriptor::ValueSourceEntry", "valueSource",
         VBC_PW_LAYOUT_POINTER, 8, 0},
        {"kanzi::AbstractPropertyTypeDescriptor::ValueSourceEntry", "owner", VBC_PW_LAYOUT_POINTER,
         8, 8},
        {"kanzi::AbstractPropertyTypeDescriptor::ValueSourceEntry", "precedence", VBC_PW_LAYOUT_U32,
         4, 16},
        {"kanzi::AbstractPropertyTypeDescriptor::ValueSource", "$size", VBC_PW_LAYOUT_SIZE, 1, 0},
        {"kanzi::PropertyTypeDescriptor<bool>::TypedValueSource", "$size", VBC_PW_LAYOUT_SIZE, 1,
         0},
        {"kanzi::PropertyTypeDescriptor<bool>::TypedValueSource", "value", VBC_PW_LAYOUT_BOOL, 1,
         0},
};
} // namespace
extern "C" int vbc_pw_layout_admit(VbcPwLayoutQuery query, void *user) {
    if (!query) {
        return -1;
    }
    for (const auto &r : requirements) {
        VbcPwLayoutField actual = {};
        if (query(user, r.type, r.path, &actual) != 0 || actual.kind != r.kind ||
            actual.bytes != r.bytes || actual.offset != r.offset) {
            return -1;
        }
    }
    return 0;
}
