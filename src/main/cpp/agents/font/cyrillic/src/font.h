#ifndef VOBOOST_FONT_TRANSFORM_H
#define VOBOOST_FONT_TRANSFORM_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum {
    VBC_FONT_MAX_BYTES    = 16 * 1024 * 1024,
    VBC_FONT_OUTPUT_BYTES = 1712864
};
/* No allocation and no input mutation. Zero means unchanged/rejected. */
unsigned vbc_font_structural(const unsigned char *, size_t, unsigned char *, size_t);
size_t   vbc_font_exact(const unsigned char *, size_t, unsigned char *, size_t);
void     vbc_font_sha256(const unsigned char *, size_t, char output[65]);
#ifdef __cplusplus
}
#endif
#endif
