package ru.voboost.agents.i18n.ru;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.LocaleList;

import org.json.JSONArray;
import org.json.JSONObject;

import ru.voboost.agents.AgentArtifacts;

/** Reads registered coverage and target Resources; it never installs or enables an overlay. */
public final class I18nRuResourceProbe {
    private I18nRuResourceProbe() {}

    /** Must run on the agent worker, not on the Settings UI thread. */
    public static void verify(Context target, I18nRuAdmission admission) throws Exception {
        preflight(target, admission);
        readback(target, admission);
    }

    public static final class Incompatible extends Exception {
        public final int checked;

        public Incompatible(int checked, Throwable cause) {
            super("i18n-resource-incompatible", cause);
            this.checked = checked;
        }
    }

    public interface BatchAccess {
        void validate(I18nRuAdmission request) throws Exception;

        int probe(I18nRuAdmission request) throws Exception;
    }

    public static final class Result {
        public final I18nRuAdmission request;
        public final int checked;
        public final boolean compatible;

        public Result(I18nRuAdmission request, int checked, boolean compatible) {
            this.request = request;
            this.checked = checked;
            this.compatible = compatible;
        }
    }

    /** Complete integrity/contract validation before ANY result can be emitted. */
    public static Result[] batch(I18nRuAdmission[] requests, BatchAccess access) throws Exception {
        if (requests == null || requests.length < 1 || requests.length > 2)
            throw new IllegalArgumentException("i18n-batch-size");
        for (I18nRuAdmission request : requests) {
            if (request == null || !requests[0].targetPackage.equals(request.targetPackage))
                throw new IllegalArgumentException("i18n-batch-owner");
        }
        for (I18nRuAdmission request : requests) access.validate(request);
        Result[] results = new Result[requests.length];
        for (int i = 0; i < requests.length; i++) {
            try {
                results[i] = new Result(requests[i], access.probe(requests[i]), true);
            } catch (Incompatible mismatch) {
                results[i] = new Result(requests[i], mismatch.checked, false);
            }
        }
        return results;
    }

    public static void validatePreflight(Context target, I18nRuAdmission request) throws Exception {
        validateContract(registeredLedger(target, request));
    }

    public static int preflight(Context target, I18nRuAdmission admission) throws Exception {
        JSONObject ledger = registeredLedger(target, admission);
        int checked = verifyCapabilities(target, ledger);
        if ("com.qinggan.app.vehiclesetting".equals(target.getPackageName())) {
            try {
                verifyVehicleSettingEnglishFallback(target);
            } catch (IllegalStateException mismatch) {
                throw new Incompatible(checked, mismatch);
            }
        }
        return checked;
    }

    /** Bounded observed fallback samples are not a full resource admission or availability signal. */
    static void verifyEnglishSamples(ResourceAccess english, ResourceAccess unknown)
            throws Exception {
        String owner = "com.qinggan.app.vehiclesetting";
        String[][] samples = {
            {"main_menu_item_quick_setting", "Quick app"},
            {"power_hold_cancel", "Cancel"},
            {"main_menu_item_drive_preference", "Drv pref", "Drv Pref"}
        };
        for (String[] sample : samples) {
            int en = english.id(sample[0], "string", owner),
                    other = unknown.id(sample[0], "string", owner);
            if (en == 0
                    || other == 0
                    || !"string".equals(english.type(en))
                    || !"string".equals(unknown.type(other)))
                throw new IllegalStateException("i18n-vehicle-english-sample-type");
            String value = english.string(en);
            boolean supported = false;
            for (int i = 1; i < sample.length; i++) if (sample[i].equals(value)) supported = true;
            if (!supported || !value.equals(unknown.string(other)))
                throw new IllegalStateException("i18n-vehicle-english-fallback-unverified");
        }
    }

    private static void verifyVehicleSettingEnglishFallback(Context target) throws Exception {
        Configuration english = new Configuration(target.getResources().getConfiguration());
        english.setLocales(new LocaleList(Locale.ENGLISH));
        Configuration unknown = new Configuration(target.getResources().getConfiguration());
        unknown.setLocales(new LocaleList(new Locale("zz", "ZZ")));
        verifyEnglishSamples(
                resourceAccess(target.createConfigurationContext(english).getResources()),
                resourceAccess(target.createConfigurationContext(unknown).getResources()));
    }

    /** Bounded actual-owner observation; caller still needs the system-entry/Binder EN witness. */
    public static JSONObject verifyActualEnglish(Context target, I18nRuAdmission admission)
            throws Exception {
        JSONObject ledger = registeredLedger(target, admission);
        JSONObject expected = ledger.optJSONObject("expectedEnglishReadback");
        Resources actual = target.getResources();
        Locale locale = actual.getConfiguration().getLocales().get(0);
        JSONObject observed =
                "en".equals(admission.language)
                        ? deltaReadback(resourceAccess(actual), admission.targetPackage, expected)
                        : englishWitness(
                                admission.targetPackage,
                                locale == null ? null : locale.getLanguage(),
                                resourceAccess(actual),
                                expected);
        if (locale == null || !"en".equals(locale.getLanguage()))
            throw new IllegalStateException("i18n-english-owner-not-english");
        Locale after = target.getResources().getConfiguration().getLocales().get(0);
        if (after == null || !"en".equals(after.getLanguage()))
            throw new IllegalStateException("i18n-english-owner-configuration-changed");
        return observed;
    }

    static JSONObject englishWitness(
            String owner, String actualLanguage, ResourceAccess actual, JSONObject expected)
            throws Exception {
        if (!"en".equals(actualLanguage))
            throw new IllegalStateException("i18n-english-owner-not-english");
        if (expected == null || expected.length() < 1 || expected.length() > 64)
            throw new IllegalStateException("i18n-english-readback-map-required");
        // Validate the complete signed map before any resource lookup.
        for (java.util.Iterator<String> keys = expected.keys(); keys.hasNext(); ) {
            String key = keys.next();
            Object value = expected.opt(key);
            if (!key.matches("[A-Za-z_][A-Za-z0-9_]{0,127}")
                    || !(value instanceof String)
                    || ((String) value).length() < 1
                    || ((String) value).length() > 16384)
                throw new IllegalStateException("i18n-english-readback-map-invalid");
        }
        JSONObject observed = new JSONObject();
        for (java.util.Iterator<String> keys = expected.keys(); keys.hasNext(); ) {
            String key = keys.next();
            int id = actual.id(key, "string", owner);
            if (id == 0 || !"string".equals(actual.type(id)))
                throw new IllegalStateException("i18n-english-readback-type");
            String value = actual.string(id);
            if (!expected.getString(key).equals(value))
                throw new IllegalStateException("i18n-english-readback-mismatch");
            observed.put(key, value);
        }
        return observed;
    }

    /** Read the actual owner Resources without manufacturing a locale configuration. */
    public static JSONObject currentReadback(Context target, I18nRuAdmission admission)
            throws Exception {
        if ("en".equals(admission.language)) return verifyActualEnglish(target, admission);
        registeredLedger(target, admission);
        Resources actual = target.getResources();
        String before = actual.getConfiguration().getLocales().toLanguageTags();
        JSONObject result =
                currentReadback(
                        resourceAccess(actual),
                        admission.targetPackage,
                        new JSONObject(admission.expectedReadback));
        if (!before.equals(target.getResources().getConfiguration().getLocales().toLanguageTags()))
            throw new IllegalStateException("i18n-owner-configuration-changed");
        return result;
    }

    static JSONObject currentReadback(ResourceAccess actual, String owner, JSONObject expected)
            throws Exception {
        if (actual == null
                || owner == null
                || expected == null
                || expected.length() < 1
                || expected.length() > 64)
            throw new IllegalArgumentException("i18n-current-readback-invalid");
        JSONObject observed = new JSONObject();
        for (java.util.Iterator<String> names = expected.keys(); names.hasNext(); ) {
            String name = names.next();
            Object value = expected.opt(name);
            if (!name.matches("[A-Za-z_][A-Za-z0-9_.]*") || !(value instanceof String))
                throw new IllegalArgumentException("i18n-current-readback-invalid");
            int id = actual.id(name, "string", owner);
            if (id == 0 || !"string".equals(actual.type(id)) || !value.equals(actual.string(id)))
                throw new IllegalStateException("i18n-current-readback-mismatch");
            observed.put(name, value);
        }
        return observed;
    }

    /** Compare current OEM Resources with an independently configured Chinese reference of the same owner. */
    public static JSONObject currentChinese(Context target, I18nRuAdmission admission)
            throws Exception {
        JSONObject ledger = registeredLedger(target, admission);
        Resources actual = target.getResources();
        String before = actual.getConfiguration().getLocales().toLanguageTags();
        Locale primary = actual.getConfiguration().getLocales().get(0);
        Configuration chinese = new Configuration(actual.getConfiguration());
        if (primary == null || !"zh".equals(primary.getLanguage()))
            throw new IllegalStateException("i18n-current-chinese-locale-mismatch");
        chinese.setLocales(new LocaleList(primary));
        Resources reference = target.createConfigurationContext(chinese).getResources();
        Locale referenceLocale = reference.getConfiguration().getLocales().get(0);
        if (referenceLocale == null || !primary.equals(referenceLocale))
            throw new IllegalStateException("i18n-current-chinese-reference-locale-mismatch");
        JSONObject result =
                chineseWitness(
                        admission.targetPackage,
                        primary == null ? "" : primary.getLanguage(),
                        resourceAccess(actual),
                        resourceAccess(reference),
                        ledger.getJSONObject("expectedReadback"),
                        ledger.getJSONObject("expectedEnglishReadback"));
        if (!before.equals(target.getResources().getConfiguration().getLocales().toLanguageTags()))
            throw new IllegalStateException("i18n-owner-configuration-changed");
        return result;
    }

    static JSONObject chineseWitness(
            String owner,
            String actualLanguage,
            ResourceAccess actual,
            ResourceAccess reference,
            JSONObject russian,
            JSONObject english)
            throws Exception {
        if (!"zh".equals(actualLanguage)
                || russian == null
                || english == null
                || russian.length() < 1
                || russian.length() > 64
                || english.length() < 1
                || english.length() > 64)
            throw new IllegalStateException("i18n-current-chinese-unavailable");
        JSONObject values = new JSONObject();
        JSONObject expected = new JSONObject();
        boolean han = false, differsEnglish = false, differsRussian = false;
        for (java.util.Iterator<String> keys = russian.keys(); keys.hasNext(); ) {
            String name = keys.next();
            Object ru = russian.opt(name), en = english.opt(name);
            if (!name.matches("[A-Za-z_][A-Za-z0-9_.]*")
                    || !(ru instanceof String)
                    || en != null && !(en instanceof String))
                throw new IllegalStateException("i18n-current-chinese-invalid-keys");
            int id = actual.id(name, "string", owner), refId = reference.id(name, "string", owner);
            if (id == 0
                    || refId == 0
                    || !"string".equals(actual.type(id))
                    || !"string".equals(reference.type(refId)))
                throw new IllegalStateException("i18n-current-chinese-resource-unavailable");
            String value = actual.string(id), stock = reference.string(refId);
            if (value == null || value.isEmpty() || value.length() > 4096 || !value.equals(stock))
                throw new IllegalStateException("i18n-current-chinese-mismatch");
            for (int offset = 0; offset < value.length(); ) {
                int code = value.codePointAt(offset);
                if (Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN) han = true;
                offset += Character.charCount(code);
            }
            differsEnglish |= en instanceof String && !value.equals(en);
            differsRussian |= !value.equals(ru);
            values.put(name, value);
            expected.put(name, stock);
        }
        if (!han || !differsEnglish || !differsRussian)
            throw new IllegalStateException("i18n-current-chinese-not-distinct");
        return new JSONObject().put("values", values).put("reference", expected);
    }

    public static JSONObject readback(Context target, I18nRuAdmission admission) throws Exception {
        JSONObject ledger = registeredLedger(target, admission);
        Configuration configuration = new Configuration(target.getResources().getConfiguration());
        configuration.setLocales(
                "ru".equals(admission.language)
                        ? new LocaleList(new Locale("ru", "RU"), Locale.ENGLISH)
                        : new LocaleList(Locale.ENGLISH));
        Resources resources = target.createConfigurationContext(configuration).getResources();
        if ("en".equals(admission.language)) {
            requireEnglishConfiguration(resources);
            JSONObject observed =
                    appliedEnglishReadback(
                            resourceAccess(resources), admission.targetPackage, ledger);
            requireEnglishConfiguration(resources);
            return observed;
        }
        if ("com.qinggan.app.vehiclesetting".equals(target.getPackageName()))
            verifyVehicleSettingEnglishFallback(target);
        return russianReadback(
                resourceAccess(target), resourceAccess(resources), admission.targetPackage, ledger);
    }

    /** Rebind an enabled values-ru overlay only after probing the native English contract. */
    static JSONObject russianReadback(
            ResourceAccess nativeEnglish, ResourceAccess russian, String owner, JSONObject ledger)
            throws Exception {
        verifyCapabilities(nativeEnglish, owner, ledger);
        return currentReadback(russian, owner, ledger.getJSONObject("expectedReadback"));
    }

    static JSONObject registeredLedger(Context target, I18nRuAdmission admission) throws Exception {
        if (target == null
                || admission == null
                || !admission.targetPackage.equals(target.getPackageName()))
            throw new IllegalArgumentException("i18n-resource-probe-owner-mismatch");
        JSONObject ledger =
                readLedger(
                        AgentArtifacts.requireContent(
                                admission.agentId + ":" + admission.profile + "-ledger"));
        verifyLedger(admission, ledger);
        return ledger;
    }

    static void verifyLedger(I18nRuAdmission admission, JSONObject ledger) throws Exception {
        if (ledger.optInt("schema", -1) != 1
                || !("en".equals(admission.language) ? "english-delta" : "complete-ui-owner")
                        .equals(ledger.optString("scope"))
                || !admission.targetPackage.equals(ledger.optString("targetPackage"))
                || !admission.overlayPackage.equals(ledger.optString("overlayPackage")))
            throw new IllegalStateException("i18n-resource-ledger-identity-mismatch");
        JSONArray rows = ledger.getJSONArray("resources");
        if (rows.length() == 0 || rows.length() > 10000)
            throw new IllegalStateException("i18n-resource-ledger-size");
        Set<String> names = new HashSet<String>();
        int russian = 0;
        int english = 0;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String name = row.getString("resource");
            if (!name.matches("(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*")
                    || !names.add(name))
                throw new IllegalStateException("i18n-resource-ledger-name-invalid");
            String language = row.getString("source");
            if ("ru".equals(language)) russian++;
            else if ("en".equals(language)) english++;
            else throw new IllegalStateException("i18n-resource-ledger-language-invalid");
        }
        if (russian != ledger.getInt("russianResources")
                || english != ledger.getInt("englishFallbackResources"))
            throw new IllegalStateException("i18n-resource-ledger-count-mismatch");
        if ("en".equals(admission.language)) {
            JSONObject expected = ledger.getJSONObject("expectedReadback");
            if (russian != 0
                    || !names.equals(admission.expectedReadback.keySet())
                    || !jsonValues(expected).equals(admission.expectedReadback)
                    || !jsonValues(ledger.getJSONObject("expectedEnglishReadback"))
                            .equals(admission.expectedReadback))
                throw new IllegalStateException("i18n-English-delta-inventory");
            validateDelta(ledger.getJSONObject("nativeReadback"), expected);
            return;
        }
        if (ledger.has("expectedEnglishReadback")) {
            JSONObject englishReadback = ledger.optJSONObject("expectedEnglishReadback");
            if (englishReadback == null
                    || englishReadback.length() < 1
                    || englishReadback.length() > 64)
                throw new IllegalStateException("i18n-english-readback-map-required");
            for (java.util.Iterator<String> keys = englishReadback.keys(); keys.hasNext(); ) {
                String key = keys.next();
                Object value = englishReadback.opt(key);
                if (!names.contains("string/" + key)
                        || !(value instanceof String)
                        || ((String) value).length() < 1
                        || ((String) value).length() > 16384)
                    throw new IllegalStateException("i18n-english-readback-map-undeclared");
            }
        }
        JSONObject expected = ledger.getJSONObject("expectedReadback");
        if (expected.length() != admission.expectedReadback.size())
            throw new IllegalStateException("i18n-resource-ledger-readback-size");
        for (Map.Entry<String, String> value : admission.expectedReadback.entrySet())
            if (!value.getValue().equals(expected.opt(value.getKey())))
                throw new IllegalStateException("i18n-resource-ledger-readback-value");
        for (String name : admission.expectedReadback.keySet())
            if (!names.contains("string/" + name))
                throw new IllegalStateException("i18n-resource-ledger-readback-undeclared");
    }

    /** OMS has disabled our overlay, but an owner Resources cache still contains its correction. */
    public static final class PendingNativeBaseline extends Exception {
        PendingNativeBaseline() {
            super("i18n-English-native-cache-pending");
        }
    }

    /** OMS is enabled, but the owner's Resources have not delivered the whole EN delta yet. */
    public static final class PendingDeltaReadback extends Exception {
        PendingDeltaReadback() {
            super("i18n-English-delta-cache-pending");
        }
    }

    static JSONObject appliedEnglishReadback(ResourceAccess actual, String owner, JSONObject ledger)
            throws Exception {
        JSONObject corrected = ledger.getJSONObject("expectedReadback");
        try {
            return deltaReadback(actual, owner, corrected);
        } catch (IllegalStateException mismatch) {
            if (deltaConverging(actual, owner, ledger.getJSONObject("nativeReadback"), corrected))
                throw new PendingDeltaReadback();
            throw mismatch;
        }
    }

    public static JSONObject nativeEnglishReadback(Context target, I18nRuAdmission request)
            throws Exception {
        JSONObject ledger = registeredLedger(target, request);
        Resources resources = englishResources(target);
        requireEnglishConfiguration(resources);
        JSONObject observed =
                nativeEnglishReadback(resourceAccess(resources), request.targetPackage, ledger);
        requireEnglishConfiguration(resources);
        return observed;
    }

    static JSONObject nativeEnglishReadback(ResourceAccess actual, String owner, JSONObject ledger)
            throws Exception {
        JSONObject nativeValues = ledger.getJSONObject("nativeReadback"),
                corrected = ledger.getJSONObject("expectedReadback");
        validateDelta(nativeValues, corrected);
        try {
            return deltaReadback(actual, owner, nativeValues);
        } catch (IllegalStateException mismatch) {
            // Accepting our own post-overlay text would falsify native admission on restart.
            if (deltaConverging(actual, owner, nativeValues, corrected))
                throw new PendingNativeBaseline();
            throw new Incompatible(0, mismatch);
        } catch (Resources.NotFoundException missing) {
            throw new Incompatible(0, missing);
        }
    }

    private static boolean deltaConverging(
            ResourceAccess actual, String owner, JSONObject before, JSONObject after)
            throws Exception {
        for (java.util.Iterator<String> keys = before.keys(); keys.hasNext(); ) {
            String key = keys.next();
            String[] old = deltaLeaves(key, before.getString(key)),
                    next = deltaLeaves(key, after.getString(key));
            String[] values;
            try {
                values = deltaActual(actual, owner, key);
            } catch (IllegalStateException missing) {
                return false;
            } catch (Resources.NotFoundException missing) {
                return false;
            }
            if (values.length != old.length) return false;
            for (int i = 0; i < old.length; i++)
                if (!values[i].equals(old[i]) && !values[i].equals(next[i])) return false;
        }
        return true;
    }

    static void validateDelta(JSONObject before, JSONObject after) throws Exception {
        Map<String, String> nativeValues = jsonValues(before), corrected = jsonValues(after);
        if (nativeValues.isEmpty()
                || nativeValues.size() > 64
                || !nativeValues.keySet().equals(corrected.keySet()))
            throw new IllegalStateException("i18n-English-delta-inventory");
        for (String key : nativeValues.keySet()) {
            String[] old = deltaLeaves(key, nativeValues.get(key)),
                    next = deltaLeaves(key, corrected.get(key));
            if (old.length != next.length)
                throw new IllegalStateException("i18n-English-delta-size");
            boolean changed = false;
            for (int i = 0; i < old.length; i++) {
                if (hasHan(old[i])) {
                    if (hasHan(next[i]))
                        throw new IllegalStateException("i18n-English-delta-still-Chinese");
                    changed = true;
                } else if (!old[i].equals(next[i]))
                    throw new IllegalStateException("i18n-English-delta-native-English-changed");
            }
            if (!changed) throw new IllegalStateException("i18n-English-delta-not-Chinese");
        }
    }

    private static boolean hasHan(String value) {
        for (int offset = 0; offset < value.length(); ) {
            int code = value.codePointAt(offset);
            if (Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN) return true;
            offset += Character.charCount(code);
        }
        return false;
    }

    private static Map<String, String> jsonValues(JSONObject values) throws Exception {
        Map<String, String> result = new java.util.LinkedHashMap<String, String>();
        for (java.util.Iterator<String> keys = values.keys(); keys.hasNext(); ) {
            String key = keys.next();
            Object value = values.opt(key);
            if (!(value instanceof String)
                    || ((String) value).isEmpty()
                    || ((String) value).length() > 16384)
                throw new IllegalStateException("i18n-English-delta-value");
            result.put(key, (String) value);
        }
        return result;
    }

    static JSONObject deltaReadback(ResourceAccess actual, String owner, JSONObject expected)
            throws Exception {
        Map<String, String> values = jsonValues(expected);
        if (values.isEmpty() || values.size() > 64)
            throw new IllegalStateException("i18n-English-delta-inventory");
        // Validate all encodings before touching the owner resources.
        for (String key : values.keySet()) deltaLeaves(key, values.get(key));
        JSONObject observed = new JSONObject();
        for (String key : values.keySet()) {
            String[] wanted = deltaLeaves(key, values.get(key)),
                    read = deltaActual(actual, owner, key);
            if (!java.util.Arrays.equals(wanted, read))
                throw new IllegalStateException("i18n-English-delta-readback-mismatch");
            // The exact signed encoding represents these independently compared actual leaves.
            observed.put(key, values.get(key));
        }
        return observed;
    }

    private static String[] deltaActual(ResourceAccess actual, String owner, String key) {
        int slash = key.indexOf('/');
        String type = key.substring(0, slash);
        int id = actual.id(key.substring(slash + 1), type, owner);
        if (id == 0 || !type.equals(actual.type(id)))
            throw new IllegalStateException("i18n-English-delta-resource-type");
        if ("string".equals(type)) return new String[] {actual.string(id)};
        if ("array".equals(type)) return actual.array(id);
        return new String[] {actual.plural(id, 1), actual.plural(id, 2)};
    }

    private static String[] deltaLeaves(String key, String value) throws Exception {
        if (!key.matches("(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*"))
            throw new IllegalStateException("i18n-English-delta-key");
        if (key.startsWith("string/")) return new String[] {value};
        if (key.startsWith("array/")) {
            JSONArray items = new JSONArray(value);
            String[] result = new String[items.length()];
            for (int i = 0; i < result.length; i++) {
                Object item = items.get(i);
                if (!(item instanceof String))
                    throw new IllegalStateException("i18n-English-delta-array");
                result[i] = (String) item;
            }
            return result;
        }
        JSONObject forms = new JSONObject(value);
        if (forms.length() != 2
                || !(forms.opt("one") instanceof String)
                || !(forms.opt("other") instanceof String))
            throw new IllegalStateException("i18n-English-delta-plural");
        return new String[] {forms.getString("one"), forms.getString("other")};
    }

    interface ResourceAccess {
        int id(String name, String type, String owner);

        String type(int id);

        String string(int id);

        String[] array(int id);

        String plural(int id, int count);
    }

    /** Probe actual resource APIs, not firmware identity. Runs before any RU publication. */
    static int verifyCapabilities(Context target, JSONObject ledger) throws Exception {
        return verifyCapabilities(resourceAccess(target), target.getPackageName(), ledger);
    }

    private static ResourceAccess resourceAccess(Context target) {
        return resourceAccess(englishResources(target));
    }

    private static Resources englishResources(Context target) {
        Configuration english = new Configuration(target.getResources().getConfiguration());
        english.setLocales(new LocaleList(Locale.ENGLISH));
        return target.createConfigurationContext(english).getResources();
    }

    private static void requireEnglishConfiguration(Resources resources) {
        Locale primary = resources.getConfiguration().getLocales().get(0);
        if (primary == null || !"en".equals(primary.getLanguage()))
            throw new IllegalStateException("i18n-English-resource-configuration-required");
    }

    static ResourceAccess resourceAccess(final Resources resources) {
        return new ResourceAccess() {
            @Override
            public int id(String name, String type, String owner) {
                return resources.getIdentifier(name, type, owner);
            }

            @Override
            public String type(int id) {
                return resources.getResourceTypeName(id);
            }

            @Override
            public String string(int id) {
                return resources.getString(id);
            }

            @Override
            public String[] array(int id) {
                return resources.getStringArray(id);
            }

            @Override
            public String plural(int id, int count) {
                return resources.getQuantityString(id, count);
            }
        };
    }

    public static void verifyComplement(
            Context target, I18nRuAdmission candidate, I18nRuAdmission[] requests)
            throws Exception {
        JSONObject[] ledgers = new JSONObject[requests.length];
        JSONObject own = null;
        for (int i = 0; i < requests.length; i++) {
            ledgers[i] = registeredLedger(target, requests[i]);
            validateContract(ledgers[i]);
            if (requests[i] == candidate) own = ledgers[i];
        }
        if (own == null) throw new IllegalArgumentException("i18n-complement-candidate");
        verifyComplement(resourceAccess(target), target.getPackageName(), own, ledgers);
    }

    /** Only signed known differences are discriminators; unrelated unknown resources are not enumerated. */
    static void verifyComplement(
            ResourceAccess actual, String owner, JSONObject candidate, JSONObject[] ledgers)
            throws Exception {
        if (ledgers == null || ledgers.length < 1 || ledgers.length > 2)
            throw new IllegalArgumentException("i18n-complement-size");
        validateContract(candidate);
        Set<String> own = contractNames(candidate), union = new HashSet<String>();
        for (JSONObject ledger : ledgers) {
            validateContract(ledger);
            if (!owner.equals(ledger.getJSONObject("compatibility").getString("targetPackage")))
                throw new IllegalStateException("i18n-complement-owner");
            union.addAll(contractNames(ledger));
        }
        if (!owner.equals(candidate.getJSONObject("compatibility").getString("targetPackage")))
            throw new IllegalStateException("i18n-complement-owner");
        union.removeAll(own);
        for (String key : union) {
            int slash = key.indexOf("/");
            if (actual.id(key.substring(slash + 1), key.substring(0, slash), owner) != 0)
                throw new Incompatible(
                        0, new IllegalStateException("i18n-resource-complement-present"));
        }
    }

    private static Set<String> contractNames(JSONObject ledger) throws Exception {
        Set<String> names = new HashSet<String>();
        JSONArray rows = ledger.getJSONObject("compatibility").getJSONArray("resources");
        for (int i = 0; i < rows.length(); i++)
            names.add(rows.getJSONObject(i).getString("resource"));
        return names;
    }

    static void validateContract(JSONObject ledger) throws Exception {
        JSONObject contract = ledger.getJSONObject("compatibility");
        if (contract.getInt("schemaVersion") != 1
                || !ledger.getString("targetPackage").equals(contract.getString("targetPackage")))
            throw new IllegalStateException("i18n-resource-contract-owner");
        JSONArray rows = contract.getJSONArray("resources");
        if (rows.length() == 0 || rows.length() > 10000)
            throw new IllegalStateException("i18n-resource-contract-size");
        Set<String> names = new HashSet<String>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String name = row.getString("resource"), type = row.getString("type");
            if (!name.matches("(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*")
                    || !name.startsWith(type + "/")
                    || !names.add(name))
                throw new IllegalStateException("i18n-resource-contract-name");
            if ("string".equals(type)) validateFormatContract(row);
            else {
                JSONArray items = row.getJSONArray("items");
                if ("plurals".equals(type) && (items.length() == 0 || items.length() > 6))
                    throw new IllegalStateException("i18n-resource-contract-plurals");
                Set<String> quantities = new HashSet<String>();
                for (int j = 0; j < items.length(); j++) {
                    JSONObject item = items.getJSONObject(j);
                    validateFormatContract(item);
                    if ("plurals".equals(type)) {
                        String q = item.getString("quantity");
                        if (!q.matches("zero|one|two|few|many|other") || !quantities.add(q))
                            throw new IllegalStateException("i18n-resource-contract-quantity");
                    }
                }
            }
        }
        Set<String> covered = new HashSet<String>();
        JSONArray declared = ledger.getJSONArray("resources");
        for (int i = 0; i < declared.length(); i++)
            covered.add(declared.getJSONObject(i).getString("resource"));
        if (!names.equals(covered))
            throw new IllegalStateException("i18n-resource-contract-coverage");
    }

    private static void validateFormatContract(JSONObject item) throws Exception {
        Object formatted = item.opt("formatted");
        if (formatted != null && !(formatted instanceof Boolean))
            throw new IllegalStateException("i18n-resource-contract-formatted");
        JSONArray format = item.getJSONArray("format");
        for (int i = 0; i < format.length(); i++)
            if (!format.getString(i).matches("[1-9][0-9]*:[tT]?[a-zA-Z]"))
                throw new IllegalStateException("i18n-resource-contract-format");
    }

    static int verifyCapabilities(ResourceAccess actual, String owner, JSONObject ledger)
            throws Exception {
        validateContract(ledger);
        JSONObject contract = ledger.getJSONObject("compatibility");
        if (contract.getInt("schemaVersion") != 1
                || !owner.equals(contract.getString("targetPackage")))
            throw new IllegalStateException("i18n-resource-capability-owner");
        JSONArray rows = contract.getJSONArray("resources");
        if (rows.length() == 0 || rows.length() > 10000)
            throw new IllegalStateException("i18n-resource-capability-size");
        Set<String> names = new HashSet<String>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String name = row.getString("resource");
            String type = row.getString("type");
            if (!name.matches("(?:string|array|plurals)/[A-Za-z_][A-Za-z0-9_.]*")
                    || !name.startsWith(type + "/")
                    || !names.add(name))
                throw new IllegalStateException("i18n-resource-capability-name");
            try {
                int id = actual.id(name.substring(name.indexOf('/') + 1), type, owner);
                if (id == 0 || !type.equals(actual.type(id)))
                    throw new IllegalStateException("i18n-resource-capability-type");
                if ("string".equals(type)) {
                    if (!Boolean.FALSE.equals(row.opt("formatted")))
                        verifyFormat(actual.string(id), row.getJSONArray("format"));
                } else if ("array".equals(type)) {
                    String[] values = actual.array(id);
                    JSONArray items = row.getJSONArray("items");
                    if (values.length != items.length())
                        throw new IllegalStateException("i18n-resource-capability-array-size");
                    for (int j = 0; j < values.length; j++) {
                        JSONObject item = items.getJSONObject(j);
                        if (!Boolean.FALSE.equals(item.opt("formatted")))
                            verifyFormat(values[j], item.getJSONArray("format"));
                    }
                } else {
                    JSONArray items = row.getJSONArray("items");
                    if (items.length() == 0 || items.length() > 6)
                        throw new IllegalStateException("i18n-resource-capability-plural-size");
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject item = items.getJSONObject(j);
                        String quantity = item.getString("quantity");
                        int count;
                        if ("one".equals(quantity)) count = 1;
                        else if ("other".equals(quantity)) count = 2;
                        else if ("zero".equals(quantity)) count = 0;
                        else if ("two".equals(quantity)) count = 2;
                        else if ("few".equals(quantity)) count = 3;
                        else if ("many".equals(quantity)) count = 5;
                        else throw new IllegalStateException("i18n-resource-capability-quantity");
                        if (!Boolean.FALSE.equals(item.opt("formatted")))
                            verifyFormat(actual.plural(id, count), item.getJSONArray("format"));
                    }
                }
            } catch (android.content.res.Resources.NotFoundException missing) {
                throw new Incompatible(i, missing);
            } catch (IllegalStateException mismatch) {
                String reason = mismatch.getMessage();
                if (reason != null
                        && (reason.equals("i18n-resource-capability-type")
                                || reason.equals("i18n-resource-capability-array-size")
                                || reason.startsWith("i18n-resource-format-")))
                    throw new Incompatible(i, mismatch);
                throw mismatch;
            }
        }
        JSONArray declared = ledger.getJSONArray("resources");
        Set<String> covered = new HashSet<String>();
        for (int i = 0; i < declared.length(); i++)
            covered.add(declared.getJSONObject(i).getString("resource"));
        if (!names.equals(covered))
            throw new IllegalStateException("i18n-resource-capability-coverage");
        return rows.length();
    }

    static void verifyFormat(String value, JSONArray expected) throws Exception {
        java.util.regex.Matcher matcher =
                java.util.regex.Pattern.compile(
                                "%(?:(\\d+)\\$)?([-#+ 0,(<]*)(?:\\d+)?(?:\\.\\d+)?([tT]?[a-zA-Z%])")
                        .matcher(value);
        java.util.ArrayList<String> actual = new java.util.ArrayList<String>();
        int sequential = 0;
        int previous = 0;
        while (matcher.find()) {
            String conversion = matcher.group(3);
            if ("%".equals(conversion) || "n".equals(conversion)) continue;
            int position;
            if (matcher.group(2).contains("<")) {
                if (previous == 0) throw new IllegalStateException("i18n-resource-format-relative");
                position = previous;
            } else if (matcher.group(1) != null) position = Integer.parseInt(matcher.group(1));
            else position = ++sequential;
            previous = position;
            actual.add(position + ":" + conversion);
        }
        java.util.Collections.sort(
                actual,
                new java.util.Comparator<String>() {
                    @Override
                    public int compare(String a, String b) {
                        int ai = Integer.parseInt(a.substring(0, a.indexOf(':')));
                        int bi = Integer.parseInt(b.substring(0, b.indexOf(':')));
                        return ai == bi
                                ? a.substring(a.indexOf(':')).compareTo(b.substring(b.indexOf(':')))
                                : Integer.compare(ai, bi);
                    }
                });
        if (actual.size() != expected.length())
            throw new IllegalStateException("i18n-resource-format-count");
        for (int i = 0; i < actual.size(); i++)
            if (!actual.get(i).equals(expected.getString(i)))
                throw new IllegalStateException("i18n-resource-format-signature");
    }

    private static JSONObject readLedger(byte[] content) throws Exception {
        if (content == null || content.length <= 0 || content.length > 1024 * 1024)
            throw new IllegalStateException("i18n-resource-ledger-file-invalid");
        byte[] bytes = content.clone();
        String text =
                StandardCharsets.UTF_8
                        .newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes))
                        .toString();
        return new JSONObject(text);
    }
}
