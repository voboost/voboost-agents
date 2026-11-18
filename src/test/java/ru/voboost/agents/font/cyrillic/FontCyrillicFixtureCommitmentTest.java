package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Independent SFNT oracle for original synthetic fixtures; no production patch computes expectations. */
final class FontCyrillicFixtureCommitmentTest {
    private static final long CHECKSUM_MAGIC = 0xb1b0afbaL;
    private static final String[] STYLES = {"regular", "semibold"};
    private static final String[][] HASHES = {
        {
            "d637ce5c4d8b962a638406ae9afe97ee7ed2459cacb9f05a4e244a13729f1e1d",
            "bca5d27072c2c2c343e608330943a34d9600ae9c15268a3aa8e6289e3ea98e33"
        },
        {
            "9ea49c394afc68a85aae51ccdf98f76b98a9064034354732339e88b86424bae9",
            "4266f1e6b585645b484a467938ed88301d530be05862fb15b86dd607747d1632"
        }
    };

    @Test
    void committedFixturesHaveOriginalSyntheticIdentityAndValidChecksums() throws Exception {
        for (int style = 0; style < STYLES.length; style++) {
            for (int corrected = 0; corrected < 2; corrected++) {
                byte[] font = fixture(STYLES[style], corrected != 0);
                assertEquals(style == 0 ? 3868 : 3736, font.length);
                assertEquals(HASHES[style][corrected], sha256(font));
                Map<String, int[]> tables = directory(font);
                assertEquals(10, tables.size());
                int[] name = tables.get("name");
                String strings = new String(font, name[0], name[1], StandardCharsets.UTF_16BE);
                assertTrue(strings.contains("Voboost Synthetic Metrics"));
                assertTrue(strings.contains("Original synthetic fixture, MIT license."));
                assertFalse(FontCyrillicPatchPlan.matchesInput(font));
                assertFalse(FontCyrillicRegularFix.matchesInput(font));
            }
        }
    }

    @Test
    void independentOracleChecksAllMetricsAndOnlyPermitsCohortAndChecksumChanges()
            throws Exception {
        for (int style = 0; style < STYLES.length; style++) {
            byte[] defective = fixture(STYLES[style], false);
            byte[] corrected = fixture(STYLES[style], true);
            Map<String, int[]> tables = directory(defective);
            directory(corrected);
            int head = tables.get("head")[0];
            int hmtx = tables.get("hmtx")[0];
            int glyf = tables.get("glyf")[0];
            int loca = tables.get("loca")[0];
            int format = u16(defective, head + 50);
            assertEquals(style == 0 ? 1 : 0, format);
            assertEquals(1000, u16(defective, head + 18));
            assertEquals(67, u16(defective, tables.get("maxp")[0] + 4));
            assertEquals(67, u16(defective, tables.get("hhea")[0] + 34));
            Set<Integer> glyphs = new HashSet<>();
            Set<Integer> allowed = new HashSet<>();
            int patched = 0;
            for (int cp = 0x0400; cp <= 0x0451; cp++) {
                if (cp != 0x0401 && cp != 0x0451 && (cp < 0x0410 || cp > 0x044f)) continue;
                int glyph = mappedGlyph(defective, tables.get("cmap")[0], cp);
                assertTrue(glyph > 0 && glyph < 67);
                assertTrue(glyphs.add(glyph), "distinct mapping for U+" + Integer.toHexString(cp));
                int start = location(defective, loca, format, glyph);
                int end = location(defective, loca, format, glyph + 1);
                assertEquals(34, end - start, "one original four-point rectangle");
                assertEquals(1, u16(defective, glyf + start));
                assertEquals(3, u16(defective, glyf + start + 10));
                int width = u16(defective, glyf + start + 6) - u16(defective, glyf + start + 2);
                boolean wide = cp == 0x0416 || cp == 0x0429 || (style == 1 && cp == 0x042b);
                assertEquals(wide ? 900 : 300 + (glyph % 7) * 40, width);
                int metric = hmtx + glyph * 4;
                assertEquals(1000, u16(defective, metric));
                assertEquals(120, u16(defective, metric + 2));
                assertEquals(wide ? 1000 : width + 100, u16(corrected, metric));
                assertEquals(wide ? 120 : 50, u16(corrected, metric + 2));
                if (!wide) {
                    patched++;
                    allowWord(allowed, metric);
                }
            }
            assertEquals(66, glyphs.size());
            assertEquals(style == 0 ? 64 : 63, patched);
            allowWord(allowed, tables.get("hmtx")[2] + 4);
            allowWord(allowed, head + 8);
            assertEquals(defective.length, corrected.length);
            for (int offset = 0; offset < defective.length; offset++) {
                if (defective[offset] != corrected[offset]) {
                    assertTrue(allowed.contains(offset), "unexpected changed byte: " + offset);
                }
            }
        }
    }

    @Test
    void checksumValidSyntheticDriftStaysOutsideTheExactOemAllowlist() throws Exception {
        byte[] drift = fixture("semibold", false);
        Map<String, int[]> tables = directory(drift);
        int[] hmtx = tables.get("hmtx");
        int[] head = tables.get("head");
        drift[hmtx[0] + 4] ^= 1;
        put32(drift, hmtx[2] + 4, checksum(drift, hmtx[0], hmtx[1]));
        put32(drift, head[0] + 8, 0);
        put32(drift, head[0] + 8, CHECKSUM_MAGIC - checksum(drift, 0, drift.length));
        directory(drift);
        assertFalse(FontCyrillicPatchPlan.matchesInput(drift));
        assertFalse(FontCyrillicRegularFix.matchesInput(drift));
        byte[] before = drift.clone();
        FontCyrillicTrueTypeAdvanceFix.patch(drift);
        assertArrayEquals(before, drift);
    }

    private static Map<String, int[]> directory(byte[] font) {
        assertEquals(0x10000L, u32(font, 0));
        assertEquals(CHECKSUM_MAGIC, checksum(font, 0, font.length));
        Map<String, int[]> tables = new HashMap<>();
        int count = u16(font, 4);
        for (int index = 0; index < count; index++) {
            int record = 12 + index * 16;
            String tag = new String(font, record, 4, StandardCharsets.US_ASCII);
            int start = (int) u32(font, record + 8);
            int length = (int) u32(font, record + 12);
            assertTrue(start >= 12 + count * 16 && start % 4 == 0);
            assertTrue(length > 0 && start + length <= font.length);
            byte[] table = java.util.Arrays.copyOfRange(font, start, start + length);
            if (tag.equals("head")) put32(table, 8, 0);
            assertEquals(
                    u32(font, record + 4), checksum(table, 0, table.length), tag + " checksum");
            assertTrue(tables.put(tag, new int[] {start, length, record}) == null);
        }
        for (String required :
                new String[] {"head", "hhea", "maxp", "hmtx", "cmap", "loca", "glyf", "name"}) {
            assertNotNull(tables.get(required), required);
        }
        return tables;
    }

    private static int mappedGlyph(byte[] font, int cmap, int cp) {
        assertEquals(1, u16(font, cmap + 2));
        int subtable = cmap + (int) u32(font, cmap + 8);
        if (u16(font, subtable) == 12) {
            for (int i = 0; i < u32(font, subtable + 12); i++) {
                int group = subtable + 16 + i * 12;
                if (cp >= u32(font, group) && cp <= u32(font, group + 4)) {
                    return (int) (u32(font, group + 8) + cp - u32(font, group));
                }
            }
        } else {
            assertEquals(4, u16(font, subtable));
            int count = u16(font, subtable + 6) / 2;
            for (int i = 0; i < count; i++) {
                int end = u16(font, subtable + 14 + i * 2);
                int start = u16(font, subtable + 16 + count * 2 + i * 2);
                if (cp >= start && cp <= end) {
                    assertEquals(0, u16(font, subtable + 16 + count * 6 + i * 2));
                    return (cp + u16(font, subtable + 16 + count * 4 + i * 2)) & 0xffff;
                }
            }
        }
        throw new AssertionError("missing code point: " + cp);
    }

    private static int location(byte[] font, int loca, int format, int glyph) {
        return format == 0 ? u16(font, loca + glyph * 2) * 2 : (int) u32(font, loca + glyph * 4);
    }

    private static void allowWord(Set<Integer> allowed, int offset) {
        for (int i = 0; i < 4; i++) allowed.add(offset + i);
    }

    private static int u16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xff) << 8) | (bytes[offset + 1] & 0xff);
    }

    private static long u32(byte[] bytes, int offset) {
        return ((long) u16(bytes, offset) << 16) | u16(bytes, offset + 2);
    }

    private static long checksum(byte[] bytes, int start, int length) {
        long sum = 0;
        for (int index = 0; index < length; index += 4) {
            long word = 0;
            for (int i = 0; i < 4; i++) {
                word = (word << 8) | (index + i < length ? bytes[start + index + i] & 0xff : 0);
            }
            sum = (sum + word) & 0xffffffffL;
        }
        return sum;
    }

    private static void put32(byte[] bytes, int offset, long value) {
        for (int i = 0; i < 4; i++) bytes[offset + i] = (byte) (value >>> (24 - i * 8));
    }

    private static byte[] fixture(String style, boolean corrected) throws Exception {
        String name = "font/cyrillic/" + style + (corrected ? "-corrected.ttf" : "-defective.ttf");
        try (InputStream input =
                        FontCyrillicFixtureCommitmentTest.class
                                .getClassLoader()
                                .getResourceAsStream(name);
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            assertNotNull(input, name);
            byte[] buffer = new byte[4096];
            int length;
            while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
            return output.toByteArray();
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        StringBuilder value = new StringBuilder();
        for (byte item : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            value.append(String.format("%02x", item & 0xff));
        }
        return value.toString();
    }
}
