#include "getter_forward.h"
#include <assert.h>
static uint64_t thread() {
    return 1;
}
int main() {
    assert(!vbc_pw_getter_entry());
    assert(vbc_pw_getter_configure(nullptr, thread) == -1);
    assert(vbc_pw_getter_configure((void *)0x1000, nullptr) == -1);
    assert(vbc_pw_getter_configure((void *)0x1000, thread) == 0);
    assert(vbc_pw_getter_configure((void *)0x1000, thread) == 0);
    assert(vbc_pw_getter_configure((void *)0x2000, thread) == -1);
    // A non-AArch64 host must never expose an executable fake forwarding ABI.
#if !defined(__aarch64__) || defined(__APPLE__)
    assert(!vbc_pw_getter_entry());
#endif
}
