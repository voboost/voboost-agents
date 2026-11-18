package ru.voboost.agents.keyboard.ru;

import java.util.HashMap;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

import ru.voboost.agents.*;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ArrayNode;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ObjectNode;

/**
 * Builds the QWERTY&rarr;JCUKEN character map from the keyboard template and
 * resolves a Russian glyph for a given keycode. Pure logic (no Android, no
 * reflection) — directly unit-testable on a plain JVM.
 *
 * <p>The template schema is {@code { keyboard: { attrs, rows[].keys[{code,label,...}]
 * } }}.
 */
final class KeyboardRuLayoutMapping {
    private KeyboardRuLayoutMapping() {}

    /** JSON keys of the template document. */
    private static final String KEY_KEYBOARD = "keyboard";

    private static final String KEY_ROWS = "rows";
    private static final String KEY_KEYS = "keys";
    private static final String KEY_CODE = "code";
    private static final String KEY_LABEL = "label";

    /**
     * Build a keycode&rarr;glyph map for the Russian (JCUKEN) keys declared in
     * the template. Only letter keys inside the English (29..54) or Russian
     * (10001..10007) bands are emitted, matching the synthesized layout's
     * exact input contract.
     *
     * @param template the parsed template document ({@code {keyboard:{rows:[]}}}).
     * @return a defensive, possibly-empty map of keycode to lowercase glyph.
     */
    static Map<Integer, String> createQwertyToJcuken(JSONObject template) {
        Map<Integer, String> charMap = new HashMap<>();
        if (template == null) return charMap;
        JSONObject keyboard = template.optJSONObject(KEY_KEYBOARD);
        if (keyboard == null) return charMap;
        JSONArray rows = keyboard.optJSONArray(KEY_ROWS);
        if (rows == null) return charMap;

        for (int r = 0; r < rows.length(); r++) {
            JSONObject row = rows.optJSONObject(r);
            if (row == null) continue;
            JSONArray keys = row.optJSONArray(KEY_KEYS);
            if (keys == null) continue;
            for (int k = 0; k < keys.length(); k++) {
                JSONObject key = keys.optJSONObject(k);
                if (key == null) continue;
                if (key.isNull(KEY_CODE) || key.isNull(KEY_LABEL)) continue;

                int keyCode = key.optInt(KEY_CODE, Integer.MIN_VALUE);
                if (keyCode == Integer.MIN_VALUE) continue;
                String keyLabel = key.optString(KEY_LABEL, "");
                if (keyLabel.isEmpty()) continue;

                if (!KeyboardConstants.isLetterKeyCode(keyCode)) continue;

                charMap.put(keyCode, keyLabel);
            }
        }
        return charMap;
    }

    static Map<Integer, String> createQwertyToJcuken(ObjectNode template) {
        Map<Integer, String> charMap = new HashMap<>();
        if (template == null) return charMap;
        ObjectNode keyboard = template.optJSONObject(KEY_KEYBOARD);
        if (keyboard == null) return charMap;
        ArrayNode rows = keyboard.optJSONArray(KEY_ROWS);
        if (rows == null) return charMap;
        for (int r = 0; r < rows.length(); r++) {
            ObjectNode row = rows.optJSONObject(r);
            if (row == null) continue;
            ArrayNode keys = row.optJSONArray(KEY_KEYS);
            if (keys == null) continue;
            for (int k = 0; k < keys.length(); k++) {
                ObjectNode key = keys.optJSONObject(k);
                if (key == null || key.isNull(KEY_CODE) || key.isNull(KEY_LABEL)) continue;
                int code = key.optInt(KEY_CODE, Integer.MIN_VALUE);
                String label = key.optString(KEY_LABEL, "");
                if (code != Integer.MIN_VALUE
                        && !label.isEmpty()
                        && KeyboardConstants.isLetterKeyCode(code)) charMap.put(code, label);
            }
        }
        return charMap;
    }

    /**
     * Resolve the Russian glyph for a keycode, or {@code null} if unmapped.
     *
     * @param keyCode the keycode to look up.
     * @param mapping the map produced by {@link #createQwertyToJcuken(JSONObject)}.
     * @return the glyph, or {@code null} if absent or the mapping is null.
     */
    static String resolveKeyChar(int keyCode, Map<Integer, String> mapping) {
        if (mapping == null) return null;
        return mapping.get(keyCode);
    }
}
