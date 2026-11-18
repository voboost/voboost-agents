package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

final class FontCyrillicTrueTypeAdvanceFixTest {
    private static final String DEFECTIVE = "font/cyrillic/semibold-defective.ttf";
    private static final String CORRECTED = "font/cyrillic/semibold-corrected.ttf";
    private static final String MALFORMED = "font/cyrillic/malformed-sfnt.bin";

    @Test
    void syntheticRegularFontProducesTheIndependentCorrectedFont() throws Exception {
        byte[] source = fixture("font/cyrillic/regular-defective.ttf");
        byte[] before = source.clone();
        FontCyrillicTrueTypeAdvanceFix.Result result = FontCyrillicTrueTypeAdvanceFix.patch(source);
        assertEquals(64, result.glyphsPatched);
        assertArrayEquals(fixture("font/cyrillic/regular-corrected.ttf"), result.bytes);
        assertFalse(FontCyrillicTrueTypeAdvanceFix.patch(result.bytes).changed());
        assertTrue(FontCyrillicRegularFix.patch(source) == null);
        assertArrayEquals(before, source);
    }

    @Test
    void exactAndHostileFixturesProveTheCompleteTransformationBoundary() throws Exception {
        exactDefectiveFixtureProducesTheCommittedCorrectedFont();
        exactOemPlansRejectSyntheticFontsWithoutMutation();
        correctedFixtureIsAnIdempotentNoOp();
        nullShortMalformedAndOversizedInputsFailClosedWithoutMutation();
        truncatedExactFontFailsClosedAtEveryStructuralBoundary();
        malformedTableDirectoryAndOverlapsNeverPartiallyPatch();
        deterministicHostileBitFlipsNeverMutateTheCandidate();
        exactPlanRejectsUnknownBytesWithoutPartialMutation();
    }

    @Test
    void exactDefectiveFixtureProducesTheCommittedCorrectedFont() throws Exception {
        byte[] source = fixture(DEFECTIVE);
        byte[] original = source.clone();
        byte[] expected = fixture(CORRECTED);

        FontCyrillicTrueTypeAdvanceFix.Result result = FontCyrillicTrueTypeAdvanceFix.patch(source);

        assertTrue(result.changed());
        assertEquals(63, result.glyphsPatched);
        assertEquals("patched", result.reason);
        assertArrayEquals(original, source, "the structural probe must not mutate its input");
        assertArrayEquals(expected, result.bytes);
        assertEquals(
                "4266f1e6b585645b484a467938ed88301d530be05862fb15b86dd607747d1632",
                sha256(result.bytes));
    }

    @Test
    void exactOemPlansRejectSyntheticFontsWithoutMutation() throws Exception {
        byte[] source = fixture(DEFECTIVE);
        byte[] planned = source.clone();

        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        FontCyrillicPatchPlan.apply(planned);
                    }
                });
        assertArrayEquals(source, planned);
        assertFalse(FontCyrillicPatchPlan.generated().matchesInput(source));
        assertFalse(FontCyrillicPatchPlan.generated().matchesOutput(fixture(CORRECTED)));
        assertTrue(FontCyrillicRegularFix.patch(source) == null);
    }

    @Test
    void correctedFixtureIsAnIdempotentNoOp() throws Exception {
        byte[] corrected = fixture(CORRECTED);

        FontCyrillicTrueTypeAdvanceFix.Result result =
                FontCyrillicTrueTypeAdvanceFix.patch(corrected);

        assertFalse(result.changed());
        assertTrue(
                "already-correct".equals(result.reason) || "unknown-metrics".equals(result.reason));
        assertSame(corrected, result.bytes);
        assertArrayEquals(fixture(CORRECTED), corrected);
    }

    @Test
    void nullShortMalformedAndOversizedInputsFailClosedWithoutMutation() throws Exception {
        FontCyrillicTrueTypeAdvanceFix.Result missing = FontCyrillicTrueTypeAdvanceFix.patch(null);
        assertFalse(missing.changed());
        assertEquals("font-size", missing.reason);

        assertUnchanged(new byte[0], "font-size");
        assertUnchanged(new byte[11], "font-size");
        assertUnchanged(fixture(MALFORMED), "sfnt-version");
        assertUnchanged(new byte[FontCyrillicTrueTypeAdvanceFix.MAX_FONT_BYTES + 1], "font-size");
    }

    @Test
    void truncatedExactFontFailsClosedAtEveryStructuralBoundary() throws Exception {
        byte[] source = fixture(DEFECTIVE);
        int[] lengths = {12, 27, 63, 171, 255, 1023, source.length / 2, source.length - 1};
        for (int length : lengths) {
            byte[] truncated = Arrays.copyOf(source, length);
            FontCyrillicTrueTypeAdvanceFix.Result result =
                    FontCyrillicTrueTypeAdvanceFix.patch(truncated);
            assertFalse(result.changed(), "length=" + length + " reason=" + result.reason);
            assertSame(truncated, result.bytes);
        }
    }

    @Test
    void malformedTableDirectoryAndOverlapsNeverPartiallyPatch() throws Exception {
        byte[] source = fixture(DEFECTIVE);

        byte[] noTables = source.clone();
        noTables[4] = 0;
        noTables[5] = 0;
        assertUnchanged(noTables, "malformed-sfnt");

        byte[] duplicateTag = source.clone();
        System.arraycopy(duplicateTag, 12, duplicateTag, 28, 4);
        assertUnchanged(duplicateTag, "malformed-sfnt");

        byte[] overlapping = source.clone();
        System.arraycopy(overlapping, 20, overlapping, 36, 4);
        assertUnchanged(overlapping, "malformed-sfnt");

        byte[] unaligned = source.clone();
        unaligned[23] = (byte) (unaligned[23] | 1);
        assertUnchanged(unaligned, "malformed-sfnt");
    }

    @Test
    void deterministicHostileBitFlipsNeverMutateTheCandidate() throws Exception {
        byte[] exact = fixture(DEFECTIVE);
        int[] offsets = {
            0,
            4,
            11,
            12,
            20,
            24,
            144,
            tableOffset(exact, "head") + 18,
            tableOffset(exact, "hmtx") + 4,
            exact.length - 1
        };
        for (int offset : offsets) {
            byte[] candidate = exact.clone();
            candidate[offset] ^= 0x01;
            byte[] before = candidate.clone();
            FontCyrillicTrueTypeAdvanceFix.Result result =
                    FontCyrillicTrueTypeAdvanceFix.patch(candidate);
            assertArrayEquals(before, candidate, "offset=" + offset);
            assertFalse(FontCyrillicPatchPlan.generated().matchesInput(candidate));
            if (!result.changed()) assertSame(candidate, result.bytes, "offset=" + offset);
        }
    }

    @Test
    void exactPlanRejectsUnknownBytesWithoutPartialMutation() throws Exception {
        byte[] candidate = fixture(DEFECTIVE);
        candidate[tableOffset(candidate, "hmtx") + 4] ^= 0x01;
        byte[] before = candidate.clone();

        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        FontCyrillicPatchPlan.apply(candidate);
                    }
                });

        assertArrayEquals(before, candidate);
        assertFalse(FontCyrillicPatchPlan.generated().matchesInput(candidate));
    }

    @Test
    void syntheticFormat12CmapMapsBoundariesAndRejectsHostileLengthsAndGlyphOverflow()
            throws Exception {
        byte[] cmap = format12Cmap(0x0410, 0x044f, 100);
        Object table = table(0, cmap.length);
        Method mapped =
                FontCyrillicTrueTypeAdvanceFix.class.getDeclaredMethod(
                        "mappedGlyph", byte[].class, table.getClass(), int.class);
        mapped.setAccessible(true);

        assertEquals(Integer.valueOf(100), mapped.invoke(null, cmap, table, 0x0410));
        assertEquals(Integer.valueOf(163), mapped.invoke(null, cmap, table, 0x044f));
        assertEquals(null, mapped.invoke(null, cmap, table, 0x040f));
        assertEquals(null, mapped.invoke(null, cmap, table, 0x0450));

        byte[] shortLength = cmap.clone();
        putU32(shortLength, 16, 15);
        assertEquals(null, mapped.invoke(null, shortLength, table, 0x0410));
        byte[] tooManyGroups = cmap.clone();
        putU32(tooManyGroups, 24, 2);
        assertEquals(null, mapped.invoke(null, tooManyGroups, table, 0x0410));
        byte[] overflowingGlyph = cmap.clone();
        putU32(overflowingGlyph, 36, 0x10000);
        assertEquals(null, mapped.invoke(null, overflowingGlyph, table, 0x0410));
        byte[] outOfBounds = cmap.clone();
        putU32(outOfBounds, 16, cmap.length + 4L);
        assertEquals(null, mapped.invoke(null, outOfBounds, table, 0x0410));
    }

    @Test
    void syntheticFormat4CmapCoversDeltaRangeGlyphAndMalformedBoundaries() throws Exception {
        byte[] delta = format4Cmap(false);
        Object deltaTable = table(0, delta.length);
        Method mapped =
                FontCyrillicTrueTypeAdvanceFix.class.getDeclaredMethod(
                        "mappedGlyph", byte[].class, deltaTable.getClass(), int.class);
        mapped.setAccessible(true);
        assertEquals(Integer.valueOf(100), mapped.invoke(null, delta, deltaTable, 0x0410));
        assertEquals(Integer.valueOf(163), mapped.invoke(null, delta, deltaTable, 0x044f));
        assertEquals(null, mapped.invoke(null, delta, deltaTable, 0x040f));

        byte[] range = format4Cmap(true);
        Object rangeTable = table(0, range.length);
        assertEquals(Integer.valueOf(123), mapped.invoke(null, range, rangeTable, 0x0410));
        putU16(range, 36, 0);
        assertEquals(null, mapped.invoke(null, range, rangeTable, 0x0410));

        byte[] shortLength = delta.clone();
        putU16(shortLength, 14, 15);
        assertEquals(null, mapped.invoke(null, shortLength, deltaTable, 0x0410));
        byte[] noSegments = delta.clone();
        putU16(noSegments, 18, 0);
        assertEquals(null, mapped.invoke(null, noSegments, deltaTable, 0x0410));
        byte[] outside = delta.clone();
        putU16(outside, 14, delta.length + 4);
        assertEquals(null, mapped.invoke(null, outside, deltaTable, 0x0410));
        byte[] badRange = format4Cmap(true);
        putU16(badRange, 34, 0x7fff);
        assertEquals(null, mapped.invoke(null, badRange, table(0, badRange.length), 0x0410));
    }

    private static byte[] format12Cmap(int start, int end, int glyph) {
        byte[] cmap = new byte[40];
        putU16(cmap, 0, 0);
        putU16(cmap, 2, 1);
        putU16(cmap, 4, 3);
        putU16(cmap, 6, 10);
        putU32(cmap, 8, 12);
        putU16(cmap, 12, 12);
        putU16(cmap, 14, 0);
        putU32(cmap, 16, 28);
        putU32(cmap, 20, 0);
        putU32(cmap, 24, 1);
        putU32(cmap, 28, start);
        putU32(cmap, 32, end);
        putU32(cmap, 36, glyph);
        return cmap;
    }

    private static byte[] format4Cmap(boolean explicitRange) {
        byte[] cmap = new byte[explicitRange ? 50 : 48];
        putU16(cmap, 0, 0);
        putU16(cmap, 2, 1);
        putU16(cmap, 4, 3);
        putU16(cmap, 6, 1);
        putU32(cmap, 8, 12);
        putU16(cmap, 12, 4);
        putU16(cmap, 14, explicitRange ? 38 : 36);
        putU16(cmap, 16, 0);
        putU16(cmap, 18, 2);
        putU16(cmap, 20, 2);
        putU16(cmap, 22, 0);
        putU16(cmap, 24, 0);
        putU16(cmap, 26, explicitRange ? 0x0410 : 0x044f);
        putU16(cmap, 28, 0);
        putU16(cmap, 30, 0x0410);
        putU16(cmap, 32, explicitRange ? 0 : (100 - 0x0410) & 0xffff);
        putU16(cmap, 34, explicitRange ? 2 : 0);
        if (explicitRange) putU16(cmap, 36, 123);
        return cmap;
    }

    private static Object table(int offset, int length) throws Exception {
        Class<?> type =
                Class.forName(
                        "ru.voboost.agents.font.cyrillic.FontCyrillicTrueTypeAdvanceFix$Table");
        Constructor<?> constructor = type.getDeclaredConstructor(int.class, int.class, int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(0, offset, length);
    }

    private static int tableOffset(byte[] font, String tag) {
        int count = ((font[4] & 0xff) << 8) | (font[5] & 0xff);
        for (int i = 0; i < count; i++) {
            int record = 12 + i * 16;
            if (tag.equals(
                    new String(font, record, 4, java.nio.charset.StandardCharsets.US_ASCII))) {
                return java.nio.ByteBuffer.wrap(font).getInt(record + 8);
            }
        }
        throw new AssertionError("missing table: " + tag);
    }

    private static void putU16(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value >>> 8);
        bytes[offset + 1] = (byte) value;
    }

    private static void putU32(byte[] bytes, int offset, long value) {
        putU16(bytes, offset, (int) (value >>> 16));
        putU16(bytes, offset + 2, (int) value);
    }

    private static void assertUnchanged(byte[] value, String reason) {
        byte[] before = value.clone();
        FontCyrillicTrueTypeAdvanceFix.Result result = FontCyrillicTrueTypeAdvanceFix.patch(value);
        assertFalse(result.changed());
        assertEquals(reason, result.reason);
        assertSame(value, result.bytes);
        assertArrayEquals(before, value);
    }

    private static byte[] fixture(String name) throws IOException {
        InputStream stream =
                FontCyrillicTrueTypeAdvanceFixTest.class.getClassLoader().getResourceAsStream(name);
        if (stream == null) throw new IOException("missing test fixture: " + name);
        try (InputStream input = stream;
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (count > 0) output.write(buffer, 0, count);
            }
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
