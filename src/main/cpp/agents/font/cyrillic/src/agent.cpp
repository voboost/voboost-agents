#include "font.h"
#include "voboost_cluster_agent_v3.h"
#include "voboost_font_loader_v1.h"

namespace {
/* Faces borrow these buffers. Runtime and implant pin this ELF until process
 * exit, including after stop; callbacks never free or rewrite an admitted slot. */
static unsigned char semibold[1644272], regular[1712864];
static size_t        semibold_size, regular_size;
static unsigned      lock, enabled, transformed, installed, face_loaded, face_failed;
static uint64_t      prior_faces;
static const char   *loaded_reason;
static const VbcNativeAgentContextV3 *context;
static const VbcFontLoaderV1         *loader;
static void                           acquire() {
    while (__atomic_exchange_n(&lock, 1, __ATOMIC_ACQUIRE)) {}
}
static void release() {
    __atomic_store_n(&lock, 0, __ATOMIC_RELEASE);
}
static const unsigned char *transform(void *, const unsigned char *input, size_t size,
                                      size_t *output_size) {
    if (!output_size) {
        return input;
    }
    *output_size = size;
    if (!__atomic_load_n(&enabled, __ATOMIC_ACQUIRE) || !input ||
        (size != 1644272 && size != 1697868)) {
        return input;
    }
    acquire();
    /* Exact qualification on every call also excludes unrelated same-size fonts
     * when a previous valid input populated this process-lifetime cache. */
    char digest[65];
    vbc_font_sha256(input, size, digest);
    const char *expected =
            size == 1644272 ? "305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000"
                            : "b90b145194f1206b3d515e05d2bc2f27f2411aa0b6897f61755d7b812fe083c1";
    bool match = true;
    for (unsigned i = 0; i < 65; i++) {
        if (digest[i] != expected[i]) {
            match = false;
        }
    }
    const unsigned char *result = input;
    if (match && __atomic_load_n(&enabled, __ATOMIC_ACQUIRE)) {
        unsigned char *output   = size == 1644272 ? semibold : regular;
        size_t        *retained = size == 1644272 ? &semibold_size : &regular_size;
        if (!*retained) {
            *retained = vbc_font_exact(input, size, output,
                                       size == 1644272 ? sizeof(semibold) : sizeof(regular));
        }
        if (*retained) {
            result       = output;
            *output_size = *retained;
            __atomic_store_n(&transformed, 1, __ATOMIC_RELEASE);
        }
    }
    release();
    return result;
}
static void completed(void *, const unsigned char *input, size_t, const unsigned char *output,
                      size_t size, int result, uint32_t face_created) {
    if (input == output || !__atomic_load_n(&enabled, __ATOMIC_ACQUIRE)) {
        return;
    }
    acquire();
    if (result || !face_created) {
        face_failed = 1;
        face_loaded = 0;
        context->report(context->report_user, VBC_MODULE_FAILED,
                        "FreeType rejected corrected font face");
        release();
        return;
    }
    if (face_failed) {
        release();
        return;
    }
    loaded_reason =
            size == 1644272
                    ? "font-face-loaded "
                      "sha256=e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777 "
                      "bytes=1644272"
                    : "font-face-loaded "
                      "sha256=4f03e27101265730adf4634746350eb44aef725e8d8601a48a366a03cf8b6bd0 "
                      "bytes=1712864";
    face_loaded        = 1;
    const char *reason = loaded_reason;
    context->host->log(reason);
    context->report(
            context->report_user, prior_faces ? VBC_MODULE_RELOAD_REQUIRED : VBC_MODULE_APPLIED,
            prior_faces ? "corrected face loaded; existing faces require resource reload" : reason);
    release();
}
static int start(const VbcNativeAgentContextV3 *value) {
    if (!value || value->abi != VBC_AGENT_ABI_V3 || value->size < sizeof(*value) || !value->host ||
        !value->report || value->host->abi != VBC_HOST_ABI_V2 ||
        value->host->size < sizeof(*value->host) || !value->host->resolve || !value->host->log) {
        return -1;
    }
    context = value;
    auto entry = (VbcFontLoaderEntryV1)value->host->resolve(nullptr, "vbc_font_loader_v1");
    loader     = entry ? entry() : nullptr;
    if (!loader || loader->abi != 1 || loader->size < sizeof(*loader) ||
        !loader->install_observed || !loader->remove ||
        !value->host->resolve("/lib64/libkzcoreui.so", "FT_New_Memory_Face")) {
        value->report(value->report_user, VBC_MODULE_FAILED, "font loader capability unavailable");
        return -1;
    }
    acquire();
    face_loaded = 0;
    face_failed = 0;
    release();
    __atomic_store_n(&enabled, 1, __ATOMIC_RELEASE);
    if (loader->install_observed("font-cyrillic", transform, completed, nullptr, &prior_faces)) {
        __atomic_store_n(&enabled, 0, __ATOMIC_RELEASE);
        value->report(value->report_user, VBC_MODULE_FAILED,
                      "font loader callback installation failed");
        return -1;
    }
    __atomic_store_n(&installed, 1, __ATOMIC_RELEASE);
    value->report(value->report_user,
                  prior_faces ? VBC_MODULE_RELOAD_REQUIRED : VBC_MODULE_WAITING_UI,
                  prior_faces ? "font loader armed after face creation; resource reload required"
                              : "font loader armed before face creation; awaiting load result");
    return 0;
}
static void ready() {
    acquire();
    if (face_loaded && !face_failed && !prior_faces &&
        __atomic_load_n(&enabled, __ATOMIC_ACQUIRE)) {
        context->report(context->report_user, VBC_MODULE_APPLIED, loaded_reason);
    }
    release();
}
static void             frame() {}
static void             data(const void *, uint32_t) {}
static VbcStopOutcomeV2 stop() {
    __atomic_store_n(&enabled, 0, __ATOMIC_RELEASE);
    if (__atomic_load_n(&installed, __ATOMIC_ACQUIRE)) {
        if (!loader || loader->remove("font-cyrillic")) {
            return VBC_STOP_FAILED;
        }
        __atomic_store_n(&installed, 0, __ATOMIC_RELEASE);
    }
    return __atomic_load_n(&transformed, __ATOMIC_ACQUIRE) ? VBC_STOP_RELOAD_REQUIRED
                                                           : VBC_STOP_RESTORED;
}
static const VbcNativeAgentV3 agent = {VBC_AGENT_ABI_V3,
                                       sizeof(agent),
                                       "font-cyrillic",
                                       "cluster",
                                       start,
                                       ready,
                                       frame,
                                       data,
                                       stop};
} // namespace
extern "C" const VbcNativeAgentV3 *vbc_native_agent_v3() {
    return &agent;
}
