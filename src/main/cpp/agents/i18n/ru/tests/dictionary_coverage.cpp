#include "i18n_dictionary_coverage.h"
#include <cassert>
#include <cstring>
static VbcDictionaryCoverage coverage;
static bool                  add(uintptr_t d, const char *key, const char *value) {
    return coverage.record(d, key, std::strlen(key), value, std::strlen(value));
}
int main() {
    VbcDictionaryCoverage::Receipt receipt;
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(1, "speed", "Speed %1$d"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "speed", u8"Скорость %1$d"));
    assert(coverage.complete(1, 2, &receipt));
    assert(receipt.english == 1 && receipt.matched == 1);
    assert(add(1, "name", "%1$s has %2$d"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "name", u8"%2$d у %1$s"));
    assert(coverage.complete(1, 2, &receipt));
    assert(add(2, "name", u8"%2$s у %1$s"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "name", u8"%2$d у %1$s"));
    assert(coverage.complete(1, 2, &receipt));
    assert(add(2, "speed", u8"速度 %1$d"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(
            2, "speed",
            "Speed %1$d")); // other actual Russian key still proves dictionary is not just English
    assert(coverage.complete(1, 2, &receipt));
    assert(add(2, "name", "%1$s has %2$d"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "name", u8"%2$d у %1$s"));
    assert(add(1, "value", "%.2f"));
    assert(add(2, "value", u8"Значение %.2d"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "value", u8"Значение %.2f"));
    assert(coverage.complete(1, 2, &receipt));
    assert(add(1, "size", "%zu"));
    assert(add(2, "size", u8"Размер %zd"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "size", u8"Размер %zu"));
    assert(coverage.complete(1, 2, &receipt));
    assert(!coverage.record(2, "value", 5, "\xc0\xaf", 2));
    assert(!coverage.complete(1, 2, &receipt));
    assert(add(2, "value", u8"Значение %.2f"));
    assert(coverage.complete(1, 2, &receipt));
    assert(add(1, "plain", "Hello"));
    assert(!add(2, "plain", u8"Привет %n"));
    assert(!coverage.complete(1, 2, &receipt));
    assert(!add(2, "plain", u8"Привет %1n"));
    assert(!coverage.complete(1, 2, &receipt));
    coverage.removed(2);
    assert(!coverage.complete(1, 2, &receipt));
    assert(!coverage.complete(1, 1, &receipt));
}
