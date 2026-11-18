#include "font.h"

typedef struct {
    size_t   record, offset, length;
    uint32_t tag;
} Table;
typedef struct {
    Table                tables[128];
    unsigned             count;
    size_t               length;
    const unsigned char *bytes;
} Font;
static uint16_t u16(const unsigned char *p) {
    return (uint16_t)((unsigned)p[0] << 8 | p[1]);
}
static uint32_t u32(const unsigned char *p) {
    return (uint32_t)u16(p) << 16 | u16(p + 2);
}
static void p16(unsigned char *p, unsigned v) {
    p[0] = (unsigned char)(v >> 8);
    p[1] = (unsigned char)v;
}
static void p32(unsigned char *p, uint32_t v) {
    p16(p, v >> 16);
    p16(p + 2, v);
}
static int same(const char *a, const char *b) {
    for (unsigned i = 0; i < 65; i++) {
        if (a[i] != b[i]) {
            return 0;
        }
    }
    return 1;
}
static int range(size_t offset, size_t length, size_t end) {
    return offset <= end && length <= end - offset;
}
static Table *table(Font *font, uint32_t tag, size_t minimum) {
    for (unsigned i = 0; i < font->count; i++) {
        if (font->tables[i].tag == tag && font->tables[i].length >= minimum) {
            return &font->tables[i];
        }
    }
    return 0;
}
static int parse(Font *f, const unsigned char *p, size_t length) {
    if (!p || length < 12 || length > VBC_FONT_MAX_BYTES || u32(p) != 0x10000) {
        return 0;
    }
    size_t count = u16(p + 4);
    if (!count || count > 128 || !range(12, count * 16, length)) {
        return 0;
    }
    f->count  = count;
    f->length = length;
    f->bytes  = p;
    for (size_t i = 0; i < count; i++) {
        size_t r = 12 + i * 16;
        Table  t = {r, u32(p + r + 8), u32(p + r + 12), u32(p + r)};
        if ((t.offset & 3) || !range(t.offset, t.length, length)) {
            return 0;
        }
        for (unsigned j = 0; j < i; j++) {
            Table *v = &f->tables[j];
            if (v->tag == t.tag || (v->length && t.length && v->offset < t.offset + t.length &&
                                    t.offset < v->offset + v->length)) {
                return 0;
            }
        }
        f->tables[i] = t;
    }
    return 1;
}
static uint32_t sum(const unsigned char *p, size_t length) {
    uint32_t value = 0;
    for (size_t i = 0; i < length; i += 4) {
        uint32_t word = 0;
        for (unsigned j = 0; j < 4; j++) {
            word = word << 8 | (i + j < length ? p[i + j] : 0);
        }
        value += word;
    }
    return value;
}
static unsigned mapped(const Font *f, const Table *cmap, unsigned cp) {
    const unsigned char *p    = f->bytes;
    size_t               base = cmap->offset, end = base + cmap->length;
    size_t               count = u16(p + base + 2);
    if (!range(base + 4, count * 8, end)) {
        return 0;
    }
    for (size_t i = 0; i < count; i++) {
        uint32_t relative = u32(p + base + 4 + i * 8 + 4);
        if (!range(relative, 2, cmap->length)) {
            continue;
        }
        size_t   sub    = base + relative;
        unsigned format = u16(p + sub), glyph = 0;
        if (format == 4) {
            if (!range(sub, 8, end)) {
                continue;
            }
            size_t length   = u16(p + sub + 2);
            size_t segments = u16(p + sub + 6) / 2;
            if (length < 16 || !range(sub, length, end) || !segments) {
                continue;
            }
            size_t ends = sub + 14, starts = ends + segments * 2 + 2,
                   deltas = starts + segments * 2, ranges = deltas + segments * 2,
                   finish = sub + length;
            if (!range(ranges, segments * 2, finish)) {
                continue;
            }
            for (size_t j = 0; j < segments; j++) {
                unsigned start = u16(p + starts + j * 2), last = u16(p + ends + j * 2);
                if (cp < start || cp > last) {
                    continue;
                }
                unsigned r     = u16(p + ranges + j * 2);
                int      delta = (int16_t)u16(p + deltas + j * 2);
                if (!r) {
                    glyph = (cp + delta) & 65535;
                } else {
                    size_t address = ranges + j * 2 + r + (size_t)(cp - start) * 2;
                    if (range(address, 2, finish)) {
                        glyph = u16(p + address);
                        if (glyph) {
                            glyph = (glyph + delta) & 65535;
                        }
                    }
                }
                break;
            }
        } else if (format == 12) {
            if (!range(sub, 16, end)) {
                continue;
            }
            uint32_t length = u32(p + sub + 4), groups = u32(p + sub + 12);
            if (length < 16 || !range(sub, length, end) || groups > (length - 16) / 12) {
                continue;
            }
            for (size_t j = 0; j < groups; j++) {
                size_t   g     = sub + 16 + j * 12;
                uint32_t start = u32(p + g), last = u32(p + g + 4);
                if (cp >= start && cp <= last) {
                    uint64_t n = (uint64_t)u32(p + g + 8) + cp - start;
                    glyph      = n <= 65535 ? (unsigned)n : 0;
                    break;
                }
            }
        }
        if (glyph) {
            return glyph;
        }
    }
    return 0;
}
unsigned vbc_font_structural(const unsigned char *source, size_t length, unsigned char *output,
                             size_t capacity) {
    Font f;
    if (!output || capacity < length || !parse(&f, source, length)) {
        return 0;
    }
    Table *head = table(&f, 0x68656164, 54), *hhea = table(&f, 0x68686561, 36),
          *maxp = table(&f, 0x6d617870, 6), *hmtx = table(&f, 0x686d7478, 4),
          *cmap = table(&f, 0x636d6170, 4), *loca = table(&f, 0x6c6f6361, 4),
          *glyf = table(&f, 0x676c7966, 1);
    if (!head || !hhea || !maxp || !hmtx || !cmap || !loca || !glyf) {
        return 0;
    }
    unsigned em = u16(source + head->offset + 18), count = u16(source + maxp->offset + 4),
             metrics = u16(source + hhea->offset + 34), format = u16(source + head->offset + 50);
    if (em < 16 || em > 16384 || !count || !metrics || metrics > count ||
        hmtx->length < metrics * 4 + (count - metrics) * 2 || format > 1 ||
        loca->length < ((size_t)count + 1) * (format ? 4u : 2u)) {
        return 0;
    }
    size_t   glyphs[66];
    unsigned widths[66], advances[66], defective = 0;
    for (unsigned i = 0; i < 66; i++) {
        unsigned cp = i < 64 ? 0x410 + i : i == 64 ? 0x401 : 0x451;
        size_t   g  = mapped(&f, cmap, cp);
        if (!g || g >= metrics) {
            return 0;
        }
        for (unsigned j = 0; j < i; j++) {
            if (glyphs[j] == g) {
                return 0;
            }
        }
        glyphs[i]    = g;
        size_t start = format ? u32(source + loca->offset + g * 4)
                              : u16(source + loca->offset + g * 2) * 2;
        size_t end   = format ? u32(source + loca->offset + (g + 1) * 4)
                              : u16(source + loca->offset + (g + 1) * 2) * 2;
        if (end < start || end > glyf->length || end - start < 10) {
            return 0;
        }
        const unsigned char *box   = source + glyf->offset + start;
        int                  width = (int16_t)u16(box + 6) - (int16_t)u16(box + 2);
        widths[i]                  = width > 0 ? (unsigned)width : 0;
        advances[i]                = u16(source + hmtx->offset + g * 4);
        if (advances[i] >= (em * 90 + 50) / 100 && width > 0 &&
            (unsigned)width <= (em * 85 + 50) / 100) {
            defective++;
        }
    }
    if (defective * 10 < 66 * 9) {
        return 0;
    }
    for (size_t i = 0; i < length; i++) {
        output[i] = source[i];
    }
    unsigned bearing = (em * 5 + 50) / 100;
    if (!bearing) {
        bearing = 1;
    }
    unsigned patched = 0;
    for (unsigned i = 0; i < 66; i++) {
        if (advances[i] >= (em * 90 + 50) / 100 && widths[i] && widths[i] <= (em * 85 + 50) / 100) {
            unsigned corrected = widths[i] + bearing * 2;
            if (corrected > 65535) {
                corrected = 65535;
            }
            if (corrected < advances[i]) {
                p16(output + hmtx->offset + glyphs[i] * 4, corrected);
                p16(output + hmtx->offset + glyphs[i] * 4 + 2, bearing);
                patched++;
            }
        }
    }
    if (!patched) {
        return 0;
    }
    p32(output + head->offset + 8, 0);
    p32(output + hmtx->record + 4, sum(output + hmtx->offset, hmtx->length));
    p32(output + head->record + 4, sum(output + head->offset, head->length));
    p32(output + head->offset + 8, 0xb1b0afba - sum(output, length));
    return sum(output, length) == 0xb1b0afba ? patched : 0;
}

size_t vbc_font_exact(const unsigned char *source, size_t length, unsigned char *output,
                      size_t capacity) {
    if (!source || !output || (length != 1644272 && length != 1697868)) {
        return 0;
    }
    char hash[65];
    vbc_font_sha256(source, length, hash);
    int regular = length == 1697868;
    if (!same(hash, regular ? "b90b145194f1206b3d515e05d2bc2f27f2411aa0b6897f61755d7b812fe083c1"
                            : "305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000")) {
        return 0;
    }
    size_t result = length;
    if (regular) {
        Font f;
        if (!parse(&f, source, length)) {
            return 0;
        }
        Table *hmtx = table(&f, 0x686d7478, 4), *hhea = table(&f, 0x68686561, 36),
              *maxp = table(&f, 0x6d617870, 6);
        if (!hmtx || !hhea || !maxp) {
            return 0;
        }
        size_t count = u16(source + maxp->offset + 4), metrics = u16(source + hhea->offset + 34);
        size_t old = (hmtx->length + 3) & ~(size_t)3, expanded = count * 4;
        if (!metrics || metrics > count || hmtx->length < metrics * 4 + (count - metrics) * 2 ||
            expanded < old || !range(hmtx->offset, old, length)) {
            return 0;
        }
        size_t delta = expanded - old;
        result       = length + delta;
        if (result != 1712864 || capacity < result) {
            return 0;
        }
        for (size_t i = 0; i < hmtx->offset; i++) {
            output[i] = source[i];
        }
        for (size_t i = hmtx->offset + old; i < length; i++) {
            output[i + delta] = source[i];
        }
        unsigned advance = u16(source + hmtx->offset + (metrics - 1) * 4);
        for (size_t g = 0; g < count; g++) {
            unsigned a = g < metrics ? u16(source + hmtx->offset + g * 4) : advance;
            unsigned b = u16(source + hmtx->offset +
                             (g < metrics ? g * 4 + 2 : metrics * 4 + (g - metrics) * 2));
            p16(output + hmtx->offset + g * 4, a);
            p16(output + hmtx->offset + g * 4 + 2, b);
        }
        for (unsigned i = 0; i < f.count; i++) {
            if (f.tables[i].offset >= hmtx->offset + old) {
                p32(output + f.tables[i].record + 8, (uint32_t)(f.tables[i].offset + delta));
            }
        }
        p32(output + hmtx->record + 12, (uint32_t)expanded);
        size_t hheaOffset = u32(output + hhea->record + 8);
        p16(output + hheaOffset + 34, count);
        p32(output + hhea->record + 4, sum(output + hheaOffset, hhea->length));
        if (vbc_font_structural(output, result, output, capacity) != 64) {
            return 0;
        }
    } else if (vbc_font_structural(source, length, output, capacity) != 63) {
        return 0;
    }
    vbc_font_sha256(output, result, hash);
    if (!same(hash, regular ? "4f03e27101265730adf4634746350eb44aef725e8d8601a48a366a03cf8b6bd0"
                            : "e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777")) {
        return 0;
    }
    return result;
}
