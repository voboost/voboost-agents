#include "i18n_loaded_origin.h"
#include <cassert>
#include <cstring>
int main() {
    VbcLoadedOrigin o;
    assert(!o.complete(1, 2));
    const char *source = "/usr/share/theme/0/gauge_normal.kzb";
    assert(o.opened(1, 2, source, std::strlen(source)));
    const char *uris[] = {"kzb://gauge/Locales/english", "kzb://gauge/Locales/chinese",
                          "kzb://gauge/Locales/russian"};
    for (unsigned i = 0; i < 3; ++i)
        assert(o.bound(1, 2, 10 + i, uris[i], std::strlen(uris[i])));
    assert(o.complete(1, 2));
    assert(!o.complete(3, 2));
    auto first = o.epoch;
    o.removed(3, 2);
    assert(o.complete(1, 2));
    o.removed(1, 2);
    assert(!o.complete(1, 2));
    assert(o.epoch > first);
    assert(!o.bound(1, 2, 10, uris[0], std::strlen(uris[0])));
    assert(o.opened(1, 2, source, std::strlen(source)));
    assert(o.bound(1, 2, 10, uris[0], std::strlen(uris[0])));
    assert(!o.bound(1, 2, 10, uris[1], std::strlen(uris[1])));
    assert(!o.complete(1, 2));
    assert(o.opened(1, 2, source, std::strlen(source)));
    assert(o.bound(1, 2, 10, uris[0], std::strlen(uris[0])));
    assert(!o.bound(1, 2, 11, uris[0], std::strlen(uris[0])));
    assert(!o.directory);
    assert(!o.opened(1, 2, "relative", 8));
    assert(!o.directory);
    assert(o.opened(1, 2, source, std::strlen(source)));
    assert(!o.bound(1, 2, 10, "kzb://gauge/Locales/russianX", 26));
    char oversized[256];
    std::memset(oversized, 'x', sizeof oversized);
    oversized[0] = '/';
    assert(!o.opened(1, 2, oversized, sizeof oversized));
    assert(!o.directory);
}
