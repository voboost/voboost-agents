package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.keyboard.KeyboardConstants;

/**
 * Unit tests for {@link KeyboardRuLayoutMapping} — the pure QWERTY&rarr;JCUKEN mapping
 * Pure layout mapping logic. No Android or reflection
 * dependency; the JSON template is built inline with the reference org.json
 * (which throws checked {@code JSONException}, hence the {@code throws
 * Exception} signatures).
 */
class LayoutMappingTest {

    /** Build a minimal {@code {keyboard:{rows:[{keys:[...]}]}}} template. */
    private static JSONObject template(JSONObject... rows) throws Exception {
        JSONObject kb = new JSONObject();
        org.json.JSONArray rowsArray = new org.json.JSONArray();
        for (JSONObject row : rows) {
            rowsArray.put(row);
        }
        kb.put("rows", rowsArray);
        JSONObject root = new JSONObject();
        root.put("keyboard", kb);
        return root;
    }

    private static JSONObject row(JSONObject... keys) throws Exception {
        org.json.JSONArray keysArray = new org.json.JSONArray();
        for (JSONObject key : keys) {
            keysArray.put(key);
        }
        return new JSONObject().put("keys", keysArray);
    }

    private static JSONObject key(int code, String label) throws Exception {
        return new JSONObject().put("code", code).put("label", label);
    }

    @Test
    void mapsEnglishBandLettersToTheirGlyphs() throws Exception {
        JSONObject tpl =
                template(
                        row(
                                key(29, "й"), // A position -> Й
                                key(30, "ц"), // B position -> Ц
                                key(54, "я") // Z position -> Я
                                ));
        Map<Integer, String> map = KeyboardRuLayoutMapping.createQwertyToJcuken(tpl);

        assertEquals("й", map.get(29));
        assertEquals("ц", map.get(30));
        assertEquals("я", map.get(54));
        assertEquals(3, map.size());
    }

    @Test
    void mapsRussianBandKeycodes() throws Exception {
        JSONObject tpl = template(row(key(10001, "ф"), key(10007, "э")));
        Map<Integer, String> map = KeyboardRuLayoutMapping.createQwertyToJcuken(tpl);

        assertEquals("ф", map.get(10001));
        assertEquals("э", map.get(10007));
    }

    @Test
    void skipsKeysOutsideLetterBands() throws Exception {
        // code 28 (below A), 55 (above Z, below Russian band), 10008 (above
        // Russian band), and code 0 / special keys must all be filtered out.
        JSONObject tpl =
                template(
                        row(
                                key(28, "x"),
                                key(29, "й"),
                                key(55, "y"),
                                key(10001, "ф"),
                                key(10008, "z")));
        Map<Integer, String> map = KeyboardRuLayoutMapping.createQwertyToJcuken(tpl);

        assertEquals("й", map.get(29));
        assertEquals("ф", map.get(10001));
        assertFalse(map.containsKey(28));
        assertFalse(map.containsKey(55));
        assertFalse(map.containsKey(10008));
        assertEquals(2, map.size());
    }

    @Test
    void skipsKeysWithMissingOrEmptyLabel() throws Exception {
        JSONObject row =
                new JSONObject()
                        .put(
                                "keys",
                                new org.json.JSONArray()
                                        .put(key(29, "й"))
                                        .put(new JSONObject().put("code", 30)) // no label
                                        .put(new JSONObject().put("label", "к")) // no code
                                        .put(key(31, ""))); // empty label
        JSONObject tpl = template(row);
        Map<Integer, String> map = KeyboardRuLayoutMapping.createQwertyToJcuken(tpl);

        assertEquals("й", map.get(29));
        assertEquals(1, map.size());
    }

    @Test
    void returnsDefensiveEmptyMapForNullTemplate() {
        Map<Integer, String> map =
                KeyboardRuLayoutMapping.createQwertyToJcuken(
                        (KeyboardRuLayoutDefinition.ObjectNode) null);
        assertNotNull(map);
        assertTrue(map.isEmpty());
    }

    @Test
    void immutableRuntimeProjectionSkipsMalformedNodesAndKeepsOnlyLetterGlyphs() {
        KeyboardRuLayoutDefinition.ObjectNode valid =
                new KeyboardRuLayoutDefinition.ObjectNode("code", 29, "label", "й");
        KeyboardRuLayoutDefinition.ObjectNode russian =
                new KeyboardRuLayoutDefinition.ObjectNode("code", 10001, "label", "ф");
        KeyboardRuLayoutDefinition.ObjectNode missingCode =
                new KeyboardRuLayoutDefinition.ObjectNode("label", "x");
        KeyboardRuLayoutDefinition.ObjectNode missingLabel =
                new KeyboardRuLayoutDefinition.ObjectNode("code", 30);
        KeyboardRuLayoutDefinition.ObjectNode wrongTypes =
                new KeyboardRuLayoutDefinition.ObjectNode("code", "29", "label", 7);
        KeyboardRuLayoutDefinition.ObjectNode outside =
                new KeyboardRuLayoutDefinition.ObjectNode("code", 99, "label", "x");
        KeyboardRuLayoutDefinition.ObjectNode emptyLabel =
                new KeyboardRuLayoutDefinition.ObjectNode("code", 31, "label", "");
        KeyboardRuLayoutDefinition.ObjectNode row =
                new KeyboardRuLayoutDefinition.ObjectNode(
                        "keys",
                        new KeyboardRuLayoutDefinition.ArrayNode(
                                null,
                                missingCode,
                                missingLabel,
                                wrongTypes,
                                outside,
                                emptyLabel,
                                valid,
                                russian));
        KeyboardRuLayoutDefinition.ObjectNode keyboard =
                new KeyboardRuLayoutDefinition.ObjectNode(
                        "rows",
                        new KeyboardRuLayoutDefinition.ArrayNode(
                                null, new KeyboardRuLayoutDefinition.ObjectNode(), row));
        KeyboardRuLayoutDefinition.ObjectNode root =
                new KeyboardRuLayoutDefinition.ObjectNode("keyboard", keyboard);

        Map<Integer, String> result = KeyboardRuLayoutMapping.createQwertyToJcuken(root);

        assertEquals(2, result.size());
        assertEquals("й", result.get(29));
        assertEquals("ф", result.get(10001));
        assertTrue(
                KeyboardRuLayoutMapping.createQwertyToJcuken(
                                new KeyboardRuLayoutDefinition.ObjectNode())
                        .isEmpty());
        assertTrue(
                KeyboardRuLayoutMapping.createQwertyToJcuken(
                                new KeyboardRuLayoutDefinition.ObjectNode(
                                        "keyboard", new KeyboardRuLayoutDefinition.ObjectNode()))
                        .isEmpty());
    }

    @Test
    void toleratesTemplateWithoutRows() throws Exception {
        JSONObject tpl = new JSONObject().put("keyboard", new JSONObject());
        assertTrue(KeyboardRuLayoutMapping.createQwertyToJcuken(tpl).isEmpty());
        assertTrue(KeyboardRuLayoutMapping.createQwertyToJcuken(new JSONObject()).isEmpty());
    }

    @Test
    void resolveKeyCharReturnsGlyphOrNull() throws Exception {
        Map<Integer, String> map =
                KeyboardRuLayoutMapping.createQwertyToJcuken(template(row(key(29, "й"))));
        assertEquals("й", KeyboardRuLayoutMapping.resolveKeyChar(29, map));
        assertNull(KeyboardRuLayoutMapping.resolveKeyChar(999, map));
    }

    @Test
    void resolveKeyCharToleratesNullMapping() {
        assertNull(KeyboardRuLayoutMapping.resolveKeyChar(29, null));
    }

    @Test
    void isRussianKeyCodeRespectsThePrivateUseBand() {
        assertTrue(KeyboardConstants.isRussianKeyCode(10001));
        assertTrue(KeyboardConstants.isRussianKeyCode(10004));
        assertTrue(KeyboardConstants.isRussianKeyCode(10007));
        assertFalse(KeyboardConstants.isRussianKeyCode(10000));
        assertFalse(KeyboardConstants.isRussianKeyCode(10008));
        assertFalse(KeyboardConstants.isRussianKeyCode(29));
    }

    @Test
    void isLetterKeyCodeCoversEnglishAndRussianBands() {
        // Lower edge of English band is inclusive.
        assertTrue(KeyboardConstants.isLetterKeyCode(29));
        assertTrue(KeyboardConstants.isLetterKeyCode(54));
        // Gap between English and Russian bands is excluded.
        assertFalse(KeyboardConstants.isLetterKeyCode(28));
        assertFalse(KeyboardConstants.isLetterKeyCode(55));
        assertFalse(KeyboardConstants.isLetterKeyCode(10000));
        // Russian band.
        assertTrue(KeyboardConstants.isLetterKeyCode(10001));
        assertTrue(KeyboardConstants.isLetterKeyCode(10007));
        assertFalse(KeyboardConstants.isLetterKeyCode(10008));
    }
}
