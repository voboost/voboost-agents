package ru.voboost.agents.font.cyrillic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;

/** Exact regular asset repair, including its compressed horizontal metrics table. */
final class FontCyrillicRegularFix {
    static final int INPUT_BYTES = 1_697_868;
    static final String INPUT_SHA256 =
            "b90b145194f1206b3d515e05d2bc2f27f2411aa0b6897f61755d7b812fe083c1";
    static final int OUTPUT_BYTES = 1_712_864;
    static final String OUTPUT_SHA256 =
            "4f03e27101265730adf4634746350eb44aef725e8d8601a48a366a03cf8b6bd0";

    private FontCyrillicRegularFix() {}

    static boolean matchesInput(byte[] source) {
        return matches(source, INPUT_BYTES, INPUT_SHA256);
    }

    static byte[] patch(byte[] source) {
        if (!matchesInput(source)) return null;
        ByteBuffer input = ByteBuffer.wrap(source).order(ByteOrder.BIG_ENDIAN);
        int hmtx = record(input, "hmtx");
        int hhea = record(input, "hhea");
        int maxp = record(input, "maxp");
        int count = input.getShort(input.getInt(maxp + 8) + 4) & 0xffff;
        int metrics = input.getShort(input.getInt(hhea + 8) + 34) & 0xffff;
        int offset = input.getInt(hmtx + 8);
        int oldLength = (input.getInt(hmtx + 12) + 3) & ~3;
        int length = count * 4;
        int delta = length - oldLength;
        byte[] expanded = new byte[source.length + delta];
        System.arraycopy(source, 0, expanded, 0, offset);
        System.arraycopy(
                source,
                offset + oldLength,
                expanded,
                offset + length,
                source.length - offset - oldLength);
        ByteBuffer output = ByteBuffer.wrap(expanded).order(ByteOrder.BIG_ENDIAN);
        int advance = input.getShort(offset + (metrics - 1) * 4) & 0xffff;
        for (int glyph = 0; glyph < count; glyph++) {
            if (glyph < metrics)
                output.putInt(offset + glyph * 4, input.getInt(offset + glyph * 4));
            else {
                output.putShort(offset + glyph * 4, (short) advance);
                output.putShort(
                        offset + glyph * 4 + 2,
                        input.getShort(offset + metrics * 4 + (glyph - metrics) * 2));
            }
        }
        int tables = input.getShort(4) & 0xffff;
        for (int i = 0; i < tables; i++) {
            int entry = 12 + i * 16;
            int tableOffset = input.getInt(entry + 8);
            if (tableOffset >= offset + oldLength) output.putInt(entry + 8, tableOffset + delta);
        }
        output.putInt(hmtx + 12, length);
        output.putShort(output.getInt(hhea + 8) + 34, (short) count);
        output.putInt(
                hhea + 4, checksum(expanded, output.getInt(hhea + 8), output.getInt(hhea + 12)));
        FontCyrillicTrueTypeAdvanceFix.Result result =
                FontCyrillicTrueTypeAdvanceFix.patch(expanded);
        if (!result.changed()
                || result.glyphsPatched != 64
                || !matches(result.bytes, OUTPUT_BYTES, OUTPUT_SHA256)
                || FontCyrillicTrueTypeAdvanceFix.patch(result.bytes).changed()) {
            throw new IllegalStateException(
                    "regular-font-structural-postcheck-failed:" + result.reason);
        }
        return result.bytes;
    }

    private static int record(ByteBuffer font, String tag) {
        int tables = font.getShort(4) & 0xffff;
        int expected =
                (tag.charAt(0) << 24)
                        | (tag.charAt(1) << 16)
                        | (tag.charAt(2) << 8)
                        | tag.charAt(3);
        for (int i = 0; i < tables; i++) {
            int offset = 12 + i * 16;
            if (font.getInt(offset) == expected) return offset;
        }
        throw new IllegalStateException("regular-font-table-missing:" + tag);
    }

    private static int checksum(byte[] bytes, int offset, int length) {
        long sum = 0;
        for (int i = 0; i < length; i += 4) {
            long word = 0;
            for (int j = 0; j < 4; j++)
                word = (word << 8) | (i + j < length ? bytes[offset + i + j] & 255 : 0);
            sum += word;
        }
        return (int) sum;
    }

    private static boolean matches(byte[] bytes, int length, String sha256) {
        if (bytes == null || bytes.length != length) return false;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) hex.append(String.format("%02x", value & 255));
            return sha256.equals(hex.toString());
        } catch (Exception failure) {
            throw new IllegalStateException("regular-font-identity-unavailable", failure);
        }
    }
}
