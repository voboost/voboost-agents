package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class I18nRuComplementTest {
    private static JSONObject ledger(String profile) throws Exception {
        return new JSONObject(
                new String(
                        Files.readAllBytes(
                                Paths.get("src/i18n/ru/" + profile + "/completion-ledger.json")),
                        StandardCharsets.UTF_8));
    }

    /** Deterministic actual-resource API fixture built from retained OEM resource contracts. */
    private static final class Actual implements I18nRuResourceProbe.ResourceAccess {
        final Map<String, JSONObject> rows = new LinkedHashMap<String, JSONObject>();
        int calls;

        Actual(JSONObject ledger) throws Exception {
            JSONArray values = ledger.getJSONObject("compatibility").getJSONArray("resources");
            for (int i = 0; i < values.length(); i++)
                rows.put(values.getJSONObject(i).getString("resource"), values.getJSONObject(i));
            JSONArray preserved = ledger.optJSONArray("preservedResources");
            if (preserved != null)
                for (int i = 0; i < preserved.length(); i++) {
                    String name = preserved.getJSONObject(i).getString("resource");
                    if (!rows.containsKey(name))
                        rows.put(
                                name,
                                new JSONObject()
                                        .put("type", name.substring(0, name.indexOf("/")))
                                        .put("format", new JSONArray())
                                        .put("items", new JSONArray()));
                }
        }

        public int id(String name, String type, String owner) {
            calls++;
            if (!"com.qinggan.app.setting".equals(owner)) throw new AssertionError("wrong owner");
            int id = 1;
            for (String key : rows.keySet()) {
                if (key.equals(type + "/" + name)) return id;
                id++;
            }
            return 0;
        }

        private JSONObject row(int id) {
            return rows.values().toArray(new JSONObject[0])[id - 1];
        }

        public String type(int id) {
            try {
                return row(id).getString("type");
            } catch (Exception malformedFixture) {
                throw new AssertionError(malformedFixture);
            }
        }

        private String format(JSONObject item) {
            try {
                if (Boolean.FALSE.equals(item.opt("formatted"))) return "literal %";
                StringBuilder text = new StringBuilder();
                JSONArray values = item.getJSONArray("format");
                for (int i = 0; i < values.length(); i++) {
                    String value = values.getString(i);
                    int colon = value.indexOf(':');
                    text.append('%')
                            .append(value.substring(0, colon))
                            .append('$')
                            .append(value.substring(colon + 1))
                            .append(' ');
                }
                return text.toString();
            } catch (Exception malformedFixture) {
                throw new AssertionError(malformedFixture);
            }
        }

        public String string(int id) {
            return format(row(id));
        }

        public String[] array(int id) {
            try {
                JSONArray items = row(id).getJSONArray("items");
                String[] values = new String[items.length()];
                for (int i = 0; i < values.length; i++) values[i] = format(items.getJSONObject(i));
                return values;
            } catch (Exception malformedFixture) {
                throw new AssertionError(malformedFixture);
            }
        }

        public String plural(int id, int count) {
            try {
                JSONArray items = row(id).getJSONArray("items");
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    String q = item.getString("quantity");
                    if ((count == 0 && q.equals("zero"))
                            || (count == 1 && q.equals("one"))
                            || (count == 2 && (q.equals("two") || q.equals("other")))
                            || (count == 3 && q.equals("few"))
                            || (count == 5 && q.equals("many"))) return format(item);
                }
                return "";
            } catch (Exception malformedFixture) {
                throw new AssertionError(malformedFixture);
            }
        }
    }

    private static int matches(Actual actual, JSONObject[] candidates) throws Exception {
        int matches = 0;
        for (JSONObject candidate : candidates)
            try {
                I18nRuResourceProbe.verifyComplement(
                        actual, "com.qinggan.app.setting", candidate, candidates);
                I18nRuResourceProbe.verifyCapabilities(
                        actual, "com.qinggan.app.setting", candidate);
                matches++;
            } catch (I18nRuResourceProbe.Incompatible unsupported) {
            }
        return matches;
    }

    @Test
    void actualRetainedA9AndA11ContractsEachHaveOneWinner() throws Exception {
        JSONObject a9 = ledger("setting-a9"), a11 = ledger("setting-a11");
        JSONObject[] both = {a9, a11};
        assertEquals(1670, a9.getJSONObject("compatibility").getJSONArray("resources").length());
        assertTrue(a11.getJSONObject("compatibility").getJSONArray("resources").length() > 1670);
        assertEquals(1, matches(new Actual(a9), both));
        assertEquals(1, matches(new Actual(a11), both));
        assertThrows(
                I18nRuResourceProbe.Incompatible.class,
                new Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyComplement(
                                new Actual(a11), "com.qinggan.app.setting", a9, both);
                    }
                });
    }

    @Test
    void missingRequiredRejectsAndUnrelatedUnknownKeysDoNotInventIdentity() throws Exception {
        JSONObject a9 = ledger("setting-a9"), a11 = ledger("setting-a11");
        JSONObject[] both = {a9, a11};
        Actual missing = new Actual(a9);
        missing.rows.remove(missing.rows.keySet().iterator().next());
        assertEquals(0, matches(missing, both));
        Actual unknown = new Actual(a11);
        unknown.rows.put(
                "string/unrelated_unknown_key",
                new JSONObject().put("type", "string").put("format", new JSONArray()));
        assertEquals(1, matches(unknown, both));
        assertEquals(
                2,
                matches(
                        new Actual(a9),
                        new JSONObject[] {
                            a9, new JSONObject(a9.toString())
                        })); // coordinator must reject ambiguity
    }

    @Test
    void malformedOtherContractIsFatalBeforeAnyActualLookup() throws Exception {
        JSONObject a9 = ledger("setting-a9"), bad = ledger("setting-a11");
        bad.getJSONObject("compatibility")
                .getJSONArray("resources")
                .put(bad.getJSONObject("compatibility").getJSONArray("resources").getJSONObject(0));
        final Actual actual = new Actual(a9);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    public void execute() throws Exception {
                        I18nRuResourceProbe.verifyComplement(
                                actual, "com.qinggan.app.setting", a9, new JSONObject[] {a9, bad});
                    }
                });
        assertEquals(0, actual.calls);
    }
}
