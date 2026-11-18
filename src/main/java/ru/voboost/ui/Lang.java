package ru.voboost.ui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Localized text carried by UI specs. Specs store language variants, never
 * pre-resolved strings, so re-texting the built tree is a single pass.
 *
 * Resolution rule (single for the whole UI):
 *   resolve(language) = values[language] ?? values["en"] ?? first non-empty
 */
public final class Lang {
    private final Map<String, String> values;

    private Lang(Map<String, String> values) {
        this.values = values;
    }

    /**
     * Builds from code/text pairs: {@code Lang.of("ru","Первый","en","First")}.
     *
     * @throws IllegalArgumentException on odd argument count, duplicate language
     *     code, empty code, blank text, or more than four languages.
     */
    public static Lang of(String... pairs) {
        if (pairs == null || pairs.length == 0 || pairs.length % 2 != 0) {
            throw new IllegalArgumentException("Lang.of expects non-empty code/text pairs");
        }
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            String code = pairs[i];
            String text = pairs[i + 1];
            if (code == null || code.isEmpty()) {
                throw new IllegalArgumentException("Lang code must be non-empty");
            }
            if (text == null || text.trim().isEmpty()) {
                throw new IllegalArgumentException(
                        "Lang text for '" + code + "' must be non-empty");
            }
            if (text.length() > 4096) {
                throw new IllegalArgumentException(
                        "Lang text exceeds 4096 chars for '" + code + "'");
            }
            if (map.put(code, text) != null) {
                throw new IllegalArgumentException("Duplicate Lang code: " + code);
            }
        }
        if (map.size() > 4) {
            throw new IllegalArgumentException(
                    "Lang supports at most 4 languages, got " + map.size());
        }
        return new Lang(map);
    }

    public Map<String, String> raw() {
        return Collections.unmodifiableMap(values);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Lang)) {
            return false;
        }
        return values.equals(((Lang) o).values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    public String resolve(String language) {
        String direct = values.get("zh-CN".equals(language) ? "zh" : language);
        if (direct != null) {
            return direct;
        }
        String english = values.get("en");
        if (english != null) {
            return english;
        }
        for (String text : values.values()) {
            if (text != null && !text.isEmpty()) {
                return text;
            }
        }
        return "";
    }
}
