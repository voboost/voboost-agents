#include "exception_forward.h"
extern "C" {
__attribute__((visibility("hidden"))) void *VBC_I18N_MODULE_UNWIND_TARGET;
void _Unwind_Resume(void *) __attribute__((noreturn, visibility("hidden")));
}
int vbc_i18n_exception_prepare(VbcI18nResolve resolve) {
    if (!resolve) {
        return -1;
    }
    void *actual = resolve(VBC_GNU_EXCEPTION_HOST_PATH, VBC_GNU_EXCEPTION_HOST_SYMBOL);
    if (!actual || actual == (void *)&_Unwind_Resume) {
        return -1;
    }
    void *old = __atomic_load_n(&VBC_I18N_MODULE_UNWIND_TARGET, __ATOMIC_ACQUIRE);
    if (old) {
        return old == actual ? 0 : -1;
    }
    void *expected = nullptr;
    if (!__atomic_compare_exchange_n(&VBC_I18N_MODULE_UNWIND_TARGET, &expected, actual, false,
                                     __ATOMIC_RELEASE, __ATOMIC_ACQUIRE)) {
        return expected == actual ? 0 : -1;
    }
    return 0;
}
