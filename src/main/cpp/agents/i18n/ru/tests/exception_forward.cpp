#include "exception_forward.h"
#include <cassert>
#include <cstdlib>
#include <cstring>
#include <thread>
extern "C" void                                                *VBC_I18N_MODULE_UNWIND_TARGET;
extern "C" __attribute__((noreturn, visibility("hidden"))) void _Unwind_Resume(void *) {
    std::abort();
}
static void  original_a() {}
static void  original_b() {}
static void *candidate;
static void *resolve(const char *path, const char *symbol) {
    assert(!std::strcmp(path, VBC_GNU_EXCEPTION_HOST_PATH) &&
           !std::strcmp(symbol, VBC_GNU_EXCEPTION_HOST_SYMBOL));
    return candidate;
}
int main() {
    assert(vbc_i18n_exception_prepare(nullptr) == -1);
    candidate = nullptr;
    assert(vbc_i18n_exception_prepare(resolve) == -1);
    candidate = (void *)&_Unwind_Resume;
    assert(vbc_i18n_exception_prepare(resolve) == -1);
    assert(__atomic_load_n(&VBC_I18N_MODULE_UNWIND_TARGET, __ATOMIC_ACQUIRE) == nullptr);
    candidate = (void *)original_a;
    std::thread workers[8];
    for (auto &worker : workers)
        worker = std::thread([] {
            for (unsigned i = 0; i < 10000; ++i)
                assert(vbc_i18n_exception_prepare(resolve) == 0);
        });
    for (auto &worker : workers)
        worker.join();
    assert(__atomic_load_n(&VBC_I18N_MODULE_UNWIND_TARGET, __ATOMIC_ACQUIRE) == (void *)original_a);
    candidate = (void *)original_b;
    assert(vbc_i18n_exception_prepare(resolve) == -1);
    candidate = nullptr;
    assert(vbc_i18n_exception_prepare(resolve) == -1);
    candidate = (void *)&_Unwind_Resume;
    assert(vbc_i18n_exception_prepare(resolve) == -1);
    assert(__atomic_load_n(&VBC_I18N_MODULE_UNWIND_TARGET, __ATOMIC_ACQUIRE) == (void *)original_a);
}
