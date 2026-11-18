package ru.voboost.i18n;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

/** Read exact compiled EN values through the pinned Android resource compiler. */
public final class I18nCompiledReadback {
    private I18nCompiledReadback() {}

    public static JSONObject read(Path compiler, Path apk) throws Exception {
        Process process = new ProcessBuilder(compiler.toString(), "dump", "resources", apk.toString()).redirectErrorStream(true).start();
        java.util.concurrent.ExecutorService reader = java.util.concurrent.Executors.newSingleThreadExecutor();
        byte[] bytes;
        try {
            bytes = reader.submit(() -> process.getInputStream().readNBytes(8 * 1024 * 1024 + 1)).get(30, TimeUnit.SECONDS);
            I18nResources.require(bytes.length <= 8 * 1024 * 1024, "compiled-readback-output-bound");
            I18nResources.require(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0, "compiled-readback-command-failed");
        } finally { if (process.isAlive()) process.destroyForcibly(); reader.shutdownNow(); }
        return parse(new String(bytes, StandardCharsets.UTF_8));
    }

    static JSONObject parse(String dump) {
        Map<String, String> values = new TreeMap<>();
        Matcher resources = Pattern.compile("(?ms)^    resource 0x[0-9a-f]+ ((?:string|array|plurals)/[^\\n]+)\\n(.*?)(?=^    resource |^  type |\\z)").matcher(dump);
        while (resources.find()) {
            String key = resources.group(1).strip();
            Matcher configurations = Pattern.compile("(?ms)^      \\(([^)]*)\\) (.*?)(?=^      \\(|\\z)").matcher(resources.group(2));
            while (configurations.find()) {
                I18nResources.require("en".equals(configurations.group(1)), "compiled-readback-non-English-qualifier");
                String body = configurations.group(2).strip();
                String value;
                if (key.startsWith("string/")) value = text(body);
                else if (key.startsWith("array/")) {
                    int opening = body.indexOf('[');
                    I18nResources.require(body.startsWith("(array) size=") && opening >= 0, "compiled-readback-array-shape");
                    JSONArray items = new JSONArray(body.substring(opening));
                    for (Object item : items) I18nResources.require(item instanceof String, "compiled-readback-non-text-array");
                    value = I18nResources.canonicalJson(items);
                } else {
                    I18nResources.require(body.startsWith("(plurals) size="), "compiled-readback-plural-shape");
                    JSONObject quantities = new JSONObject();
                    for (String line : body.split("\\R")) {
                        Matcher item = Pattern.compile("\\s*(one|other)=(.*)").matcher(line);
                        if (item.matches()) {
                            I18nResources.require(!quantities.has(item.group(1)), "compiled-readback-plural-duplicate");
                            quantities.put(item.group(1), text(item.group(2)));
                        } else I18nResources.require(line.strip().startsWith("(plurals) size="), "compiled-readback-plural-quantity-unverified");
                    }
                    I18nResources.require(quantities.keySet().equals(java.util.Set.of("one", "other")), "compiled-readback-English-plural-forms");
                    value = I18nResources.canonicalJson(quantities);
                }
                I18nResources.require(values.putIfAbsent(key, value) == null, "compiled-readback-duplicate-resource");
            }
        }
        I18nResources.require(!values.isEmpty(), "compiled-readback-empty");
        return new JSONObject(values);
    }

    private static String text(String encoded) {
        String value = encoded.strip();
        I18nResources.require(value.startsWith("\"") && value.endsWith("\""), "compiled-readback-text-required");
        // aapt2 dump prints decoded scalar text verbatim, including quotes and backslashes.
        // Its printer adds the six-space configuration indent after an actual newline.
        return value.substring(1, value.length() - 1).replace("\n      ", "\n");
    }
}
