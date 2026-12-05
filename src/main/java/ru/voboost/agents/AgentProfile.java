package ru.voboost.agents;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Typed confirmed settings projection from a desired document
 * ({@code profile} root field, present for the Settings process).
 *
 * <p>Carries the complete resident catalog surface rendered by Settings: startup mode,
 * ordered activation metadata, conflicts, typed enum definitions, and confirmed values. Produced
 * strictly by {@link AgentPlan} for bootstrap documents and defensively by {@link
 * #fromConfirmedSnapshot(String)} for request-correlated replayable mutation acknowledgements
 * carried by the dedicated {@code A} frame.
 */
public final class AgentProfile {
    private static final Set<String> GROUPS =
            new HashSet<>(
                    Arrays.asList(
                            "english-localization",
                            "russian-localization",
                            "vehicle",
                            "interface",
                            "unstable",
                            "media",
                            "system"));
    private final long desiredRevision;
    private final String snapshotIdentity;
    private final String startup;
    private final String configuredStartup;
    private final Map<String, Boolean> enabledById;
    private final Map<String, Boolean> groups;
    private final List<Entry> entries;
    private final Map<String, Entry> entriesById;

    private AgentProfile(
            long desiredRevision,
            String snapshotIdentity,
            String startup,
            String configuredStartup,
            List<Entry> entries,
            Map<String, Boolean> groups) {
        if (desiredRevision < 0 || snapshotIdentity == null || snapshotIdentity.isEmpty()) {
            throw new IllegalArgumentException("invalid-projection-revision");
        }
        this.desiredRevision = desiredRevision;
        this.snapshotIdentity = snapshotIdentity;
        this.startup = startup;
        this.configuredStartup = configuredStartup;
        this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
        this.groups = Collections.unmodifiableMap(new HashMap<>(groups));
        Map<String, Boolean> enabled = new LinkedHashMap<>();
        Map<String, Entry> indexed = new LinkedHashMap<>();
        for (Entry entry : entries) {
            enabled.put(entry.id, entry.enabled);
            indexed.put(entry.id, entry);
        }
        this.enabledById = Collections.unmodifiableMap(enabled);
        this.entriesById = Collections.unmodifiableMap(indexed);
    }

    /** Daemon-authored monotonic revision of the complete desired snapshot. */
    public long desiredRevision() {
        return desiredRevision;
    }

    /** Exact full-snapshot identity used to distinguish idempotent equal revisions. */
    public String snapshotIdentity() {
        return snapshotIdentity;
    }

    public String startup() {
        return startup;
    }

    /** Selection saved for the next vehicle start; startup() describes this session. */
    public String configuredStartup() {
        return configuredStartup;
    }

    /** Independently saved section switches, absent only on older projections. */
    public Map<String, Boolean> groups() {
        return groups;
    }

    /** Saved agent selection independently of the section switch. */
    public Map<String, Boolean> enabledById() {
        return enabledById;
    }

    public boolean enabled(String agentId) {
        Boolean value = enabledById.get(agentId);
        return value != null && value;
    }

    public List<Entry> entries() {
        return entries;
    }

    public Entry entry(String agentId) {
        return entriesById.get(agentId);
    }

    /**
     * Parse one replayable monotonic mutation-ACK desired snapshot defensively:
     * never throws, returns null when the document does not carry a usable
     * projection. The root {@code agents} array is process-local; the complete
     * settings surface comes from {@code profile.entries}.
     */
    public static AgentProfile fromConfirmedSnapshot(String document) {
        if (document == null || document.isEmpty() || document.length() > 1024 * 1024) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(document);
            Long desiredRevision = exactLong(root.opt("documentGeneration"));
            if (desiredRevision == null || desiredRevision < 0) return null;
            JSONObject projection = root.optJSONObject("profile");
            if (projection == null) return null;
            Set<String> profileKeys = Entry.keys(projection);
            boolean grouped = profileKeys.remove("groups");
            Map<String, Boolean> groups = new HashMap<>();
            if (grouped) {
                JSONObject sections = projection.optJSONObject("groups");
                if (sections == null) return null;
                Set<String> groupKeys = Entry.keys(sections);
                Set<String> required = new HashSet<>(groupKeys);
                required.remove("cluster");
                if (!required.equals(GROUPS)) return null;
                for (String group : groupKeys) {
                    Object selected = sections.opt(group);
                    if (!(selected instanceof Boolean)) return null;
                    groups.put(group, (Boolean) selected);
                }
            }
            if (!profileKeys.equals(new HashSet<>(Arrays.asList("startup", "entries")))
                    && !profileKeys.equals(
                            new HashSet<>(
                                    Arrays.asList("startup", "configuredStartup", "entries")))) {
                return null;
            }
            String startup = normalizeStartup(projection.optString("startup", null));
            String configuredStartup =
                    projection.has("configuredStartup")
                            ? normalizeStartup(projection.optString("configuredStartup", null))
                            : startup;
            if (startup == null || configuredStartup == null) return null;
            JSONArray entries = projection.optJSONArray("entries");
            if (entries == null || entries.length() > 64) return null;
            List<Entry> parsedEntries = new ArrayList<>();
            Map<String, Boolean> enabledById = new HashMap<>();
            int previousOrder = -1;
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry == null) return null;
                String id = entry.optString("id", null);
                JSONObject values = entry.optJSONObject("values");
                if (id == null
                        || id.isEmpty()
                        || values == null
                        || !(values.opt("enabled") instanceof Boolean)
                        || enabledById.containsKey(id)) {
                    return null;
                }
                enabledById.put(id, values.getBoolean("enabled"));
                Entry parsed =
                        Entry.parse(entry, values.getBoolean("enabled"), grouped ? groups : null);
                if (parsed == null || parsed.order() < 0 || parsed.order() <= previousOrder) {
                    return null;
                }
                previousOrder = parsed.order();
                parsedEntries.add(parsed);
            }
            return new AgentProfile(
                    desiredRevision, document, startup, configuredStartup, parsedEntries, groups);
        } catch (Throwable malformed) {
            return null;
        }
    }

    static AgentProfile create(String startup, Map<String, Boolean> ids) {
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<String, Boolean> item : ids.entrySet()) {
            entries.add(Entry.minimal(item.getKey(), Boolean.TRUE.equals(item.getValue())));
        }
        return new AgentProfile(
                0L,
                "local:" + normalizeStartup(startup) + ":" + ids.toString(),
                normalizeStartup(startup),
                normalizeStartup(startup),
                entries,
                Collections.<String, Boolean>emptyMap());
    }

    static AgentProfile withAuthority(
            AgentProfile projection, long desiredRevision, String snapshotIdentity) {
        if (projection == null) return null;
        return new AgentProfile(
                desiredRevision,
                snapshotIdentity,
                projection.startup,
                projection.configuredStartup,
                projection.entries,
                projection.groups);
    }

    private static Long exactLong(Object value) {
        if (value instanceof Integer) return ((Integer) value).longValue();
        if (value instanceof Long) return (Long) value;
        return null;
    }

    public static final class Entry {
        private final String id;
        private final boolean enabled;
        private final String status;
        private final String category;
        private final String group;
        private final int order;
        private final String applicability;
        private final Map<String, String> title;
        private final Map<String, String> description;
        private final boolean activationDefault;
        private final List<String> disables;
        private final List<Option> options;
        private final Map<String, String> optionValues;

        private Entry(
                String id,
                boolean enabled,
                String status,
                String category,
                String group,
                int order,
                String applicability,
                Map<String, String> title,
                Map<String, String> description,
                boolean activationDefault,
                List<String> disables,
                List<Option> options,
                Map<String, String> optionValues) {
            this.id = id;
            this.enabled = enabled;
            this.status = status;
            this.category = category;
            this.group = group;
            this.order = order;
            this.applicability = applicability;
            this.title = Collections.unmodifiableMap(new HashMap<>(title));
            this.description = Collections.unmodifiableMap(new HashMap<>(description));
            this.activationDefault = activationDefault;
            this.disables = Collections.unmodifiableList(new ArrayList<>(disables));
            this.options = Collections.unmodifiableList(new ArrayList<>(options));
            this.optionValues = Collections.unmodifiableMap(new LinkedHashMap<>(optionValues));
        }

        public String id() {
            return id;
        }

        public boolean enabled() {
            return enabled;
        }

        public String status() {
            return status;
        }

        public String category() {
            return category;
        }

        public String group() {
            return group;
        }

        public int order() {
            return order;
        }

        public String applicability() {
            return applicability;
        }

        public boolean applicabilityUnknown() {
            return "unknown".equals(applicability);
        }

        public boolean activationDefault() {
            return activationDefault;
        }

        public List<String> disables() {
            return disables;
        }

        public List<Option> options() {
            return options;
        }

        public String optionValue(String key) {
            return optionValues.get(key);
        }

        public String title(String language) {
            return localized(title, language);
        }

        public String description(String language) {
            return localized(description, language);
        }

        private static Entry parse(JSONObject value, boolean enabled, Map<String, Boolean> groups) {
            String id = value.optString("id", null);
            if (!safeToken(id)) return null;
            Set<String> entryKeys = keys(value);
            boolean hasGroup = entryKeys.remove("group");
            String group = value.optString("group", null);
            if ((groups != null) != hasGroup || (groups != null && !groups.containsKey(group)))
                return null;
            if (!entryKeys.equals(
                    new HashSet<>(
                            Arrays.asList(
                                    "id",
                                    "status",
                                    "category",
                                    "order",
                                    "applicability",
                                    "title",
                                    "description",
                                    "activation",
                                    "disables",
                                    "options",
                                    "values")))) return null;
            String status = value.optString("status", null);
            String category = value.optString("category", null);
            String applicability = value.optString("applicability", null);
            Object orderValue = value.opt("order");
            if (!("stable".equals(status) || "unstable".equals(status))
                    || category == null
                    || category.isEmpty()
                    || !("supported".equals(applicability) || "unknown".equals(applicability))
                    || !(orderValue instanceof Integer)) return null;
            Map<String, String> title = localizedMap(value.optJSONObject("title"));
            Map<String, String> description = localizedMap(value.optJSONObject("description"));
            if (!title.containsKey("en")
                    || !title.containsKey("ru")
                    || !description.containsKey("en")
                    || !description.containsKey("ru")) return null;
            JSONObject activation = value.optJSONObject("activation");
            if (activation == null
                    || !keys(activation).equals(new HashSet<>(Arrays.asList("type", "default")))
                    || !"checkbox".equals(activation.optString("type", null))
                    || !(activation.opt("default") instanceof Boolean)) return null;
            JSONArray rawDisables = value.optJSONArray("disables");
            JSONArray rawOptions = value.optJSONArray("options");
            JSONObject rawValues = value.optJSONObject("values");
            if (rawDisables == null
                    || rawOptions == null
                    || rawOptions.length() > 64
                    || rawValues == null) return null;
            List<String> disables = new ArrayList<>();
            Set<String> seenDisables = new HashSet<>();
            for (int index = 0; index < rawDisables.length(); index++) {
                Object disabled = rawDisables.opt(index);
                if (!(disabled instanceof String)
                        || !safeToken((String) disabled)
                        || id.equals(disabled)
                        || !seenDisables.add((String) disabled)) return null;
                disables.add((String) disabled);
            }
            List<Option> options = new ArrayList<>();
            Map<String, String> optionValues = new LinkedHashMap<>();
            Set<String> expectedValueKeys = new HashSet<>();
            expectedValueKeys.add("enabled");
            for (int index = 0; index < rawOptions.length(); index++) {
                Option option = Option.parse(rawOptions.optJSONObject(index));
                if (option == null || !expectedValueKeys.add(option.key())) return null;
                Object selected = rawValues.opt(option.key());
                if (!(selected instanceof String) || !option.accepts((String) selected))
                    return null;
                options.add(option);
                optionValues.put(option.key(), (String) selected);
            }
            if (!keys(rawValues).equals(expectedValueKeys)) return null;
            return new Entry(
                    id,
                    enabled,
                    status,
                    category,
                    group,
                    (Integer) orderValue,
                    applicability,
                    title,
                    description,
                    ((Boolean) activation.opt("default")).booleanValue(),
                    disables,
                    options,
                    optionValues);
        }

        private static Entry minimal(String id, boolean enabled) {
            return new Entry(
                    id,
                    enabled,
                    null,
                    null,
                    null,
                    0,
                    "supported",
                    Collections.<String, String>emptyMap(),
                    Collections.<String, String>emptyMap(),
                    false,
                    Collections.<String>emptyList(),
                    Collections.<Option>emptyList(),
                    Collections.<String, String>emptyMap());
        }

        private static Map<String, String> localizedMap(JSONObject value) {
            Map<String, String> result = new HashMap<>();
            if (value == null
                    || !(keys(value).equals(new HashSet<>(Arrays.asList("en", "ru")))
                            || keys(value)
                                    .equals(new HashSet<>(Arrays.asList("en", "ru", "zh"))))) {
                return result;
            }
            for (String language : new String[] {"en", "ru", "zh"}) {
                if (!value.has(language)) continue;
                Object text = value.opt(language);
                if (!(text instanceof String)
                        || ((String) text).isEmpty()
                        || ((String) text).getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                                > 512) return new HashMap<>();
                if (text instanceof String && !((String) text).isEmpty())
                    result.put(language, (String) text);
            }
            return result;
        }

        private static boolean safeToken(String value) {
            if (value == null || value.isEmpty() || value.length() > 128) return false;
            for (int index = 0; index < value.length(); index++) {
                char current = value.charAt(index);
                if (!((current >= 'a' && current <= 'z')
                        || (current >= '0' && current <= '9')
                        || current == '-')) return false;
            }
            return true;
        }

        private static Set<String> keys(JSONObject value) {
            Set<String> result = new HashSet<>();
            if (value == null) return result;
            Iterator<String> iterator = value.keys();
            while (iterator.hasNext()) result.add(iterator.next());
            return result;
        }

        private static String localized(Map<String, String> values, String language) {
            String exact = values.get(language);
            if (exact != null) return exact;
            String english = values.get("en");
            return english == null ? "" : english;
        }
    }

    /** One cataloged enum rendered as an OEM-compatible radio group. */
    public static final class Option {
        private final String key;
        private final String defaultValue;
        private final List<OptionValue> values;
        private final Set<String> allowed;

        private Option(String key, String defaultValue, List<OptionValue> values) {
            this.key = key;
            this.defaultValue = defaultValue;
            this.values = Collections.unmodifiableList(new ArrayList<>(values));
            Set<String> accepted = new HashSet<>();
            for (OptionValue value : values) accepted.add(value.value());
            this.allowed = Collections.unmodifiableSet(accepted);
        }

        public String key() {
            return key;
        }

        public String defaultValue() {
            return defaultValue;
        }

        public List<OptionValue> values() {
            return values;
        }

        public boolean accepts(String value) {
            return allowed.contains(value);
        }

        private static Option parse(JSONObject raw) {
            if (raw == null
                    || !Entry.keys(raw)
                            .equals(
                                    new HashSet<>(
                                            Arrays.asList("key", "type", "default", "values")))) {
                return null;
            }
            String key = raw.optString("key", null);
            String type = raw.optString("type", null);
            String defaultValue = raw.optString("default", null);
            JSONArray rawValues = raw.optJSONArray("values");
            if (!Entry.safeToken(key)
                    || !"enum".equals(type)
                    || !Entry.safeToken(defaultValue)
                    || rawValues == null
                    || rawValues.length() < 1
                    || rawValues.length() > 64) return null;
            List<OptionValue> values = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int index = 0; index < rawValues.length(); index++) {
                JSONObject rawValue = rawValues.optJSONObject(index);
                if (rawValue == null
                        || !Entry.keys(rawValue)
                                .equals(new HashSet<>(Arrays.asList("value", "title"))))
                    return null;
                String value = rawValue.optString("value", null);
                Map<String, String> title = Entry.localizedMap(rawValue.optJSONObject("title"));
                if (!Entry.safeToken(value)
                        || !seen.add(value)
                        || !title.containsKey("en")
                        || !title.containsKey("ru")) return null;
                values.add(new OptionValue(value, title));
            }
            Option parsed = new Option(key, defaultValue, values);
            return parsed.accepts(defaultValue) ? parsed : null;
        }
    }

    public static final class OptionValue {
        private final String value;
        private final Map<String, String> title;

        private OptionValue(String value, Map<String, String> title) {
            this.value = value;
            this.title = Collections.unmodifiableMap(new HashMap<>(title));
        }

        public String value() {
            return value;
        }

        public String title(String language) {
            return Entry.localized(title, language);
        }
    }

    private static String normalizeStartup(String value) {
        return "none".equals(value) || "hidden".equals(value) || "interface".equals(value)
                ? value
                : null;
    }
}
