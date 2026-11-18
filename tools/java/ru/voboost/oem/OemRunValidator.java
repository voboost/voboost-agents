package ru.voboost.oem;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Offline OEM acceptance validator (Java port of tools/verify-oem-results.py,
 * v3 strict run-receipt identity). Exit 0 only when everything required is
 * green AND identity holds.
 */
public final class OemRunValidator {
    private OemRunValidator() {}

    public static final List<String> PROFILES = List.of(
        "free09-cn-603", "free11-cn-720", "free11-ru-rc71", "free11-ru-rc1");
    /** Pinned supplemental groups: profile -> (count, sha256 of sorted-join). */
    public static final Map<String, GroupPin> SUPPLEMENTAL_GROUPS = new LinkedHashMap<>();
    static {
        SUPPLEMENTAL_GROUPS.put("free09-cn-603",
            new GroupPin(75, "ebc9a955b0ee48f50083a0d1f4b1f85a1c584d1148032b495728da981d593411"));
        SUPPLEMENTAL_GROUPS.put("free11-cn-720",
            new GroupPin(8, "f2896a115a6c1f5e9fb1f21655a18a427f1a377fb0c274da1ebf37980ce7f1b2"));
        SUPPLEMENTAL_GROUPS.put("free11-ru-rc71",
            new GroupPin(8, "2775a1846e4989224187ab07ca0457cbbba107facc21cc16c94ae49e8a8cef19"));
        SUPPLEMENTAL_GROUPS.put("free11-ru-rc1",
            new GroupPin(8, "2775a1846e4989224187ab07ca0457cbbba107facc21cc16c94ae49e8a8cef19"));
    }
    public static final String SUPPLEMENTAL_PROFILE = "free09-cn-603";
    public static final String SHARED_SUITE = "shared";
    public static final int SCHEMA = 3;
    public static final String RUN_RECEIPT = "run-receipt.json";
    public static final String SOURCE_MATRIX_KEY = "stubs/oem-evidence/test-matrix.json:sha256";

    public static final List<String> SOURCE_INPUTS = List.of(
        "src/main/java", "src/test/java", "stubs/settings-oem/src", "stubs/ime-oem/src",
        "stubs/keyboard-lifecycle-fixture/lifecycle", "stubs/launcher/src",
        "stubs/systemservice/src", "stubs/test-support/src", "stubs/fixtures",
        "stubs/settings/src", "stubs/settings/build.gradle.kts", "src/test/resources",
        "build.gradle.kts", "settings.gradle.kts", "stubs/settings-oem/build.gradle.kts",
        "stubs/ime-oem/build.gradle.kts", "stubs/launcher/build.gradle.kts",
        "stubs/systemservice/build.gradle.kts", "stubs/oem-evidence/test-matrix.json",
        "stubs/oem-evidence/oem-case-bindings.json", "gradle/oem-offline.gradle.kts",
        "tools/java/ru/voboost/oem/OemRunValidator.java",
        "tools/java-test/ru/voboost/oem/OemValidatorRegressionTest.java");
    public static final List<String> INJECT_KEYS = List.of(
        "daemon/src", "daemon/Cargo.toml", "daemon/build.rs", "Cargo.lock",
        "implant/state_reply_decode.h", "implant/state_reply_decode_test.cpp",
        "implant/downlink_framer.h", "implant/implant.cpp");
    public static final String DRIVER_BINARY_IDENTITY_KEY = "inject:driverBinarySha256";
    static final long MAX_RUN_WINDOW_S = 24L * 3600L;
    static final long XML_START_TOLERANCE_S = 30L;
    static final long XML_END_TOLERANCE_S = 60L;

    public static final class GroupPin {
        public final int count;
        public final String sha256;
        GroupPin(int count, String sha256) { this.count = count; this.sha256 = sha256; }
    }

    /** Validation outcome: problems (hard) + missing (coverage) + required tuple count. */
    public static final class Result {
        public final List<String> problems = new ArrayList<>();
        public final List<String> missing = new ArrayList<>();
        public final List<Object> required = new ArrayList<>();
    }

    // --- primitives -----------------------------------------------------------

    public static String normLeaf(String name) {
        String canonical = name.trim();
        if (canonical.endsWith("()")) canonical = canonical.substring(0, canonical.length() - 2);
        return canonical;
    }

    static String sha256Hex(byte[] bytes) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte value : bytes) text.append(String.format("%02x", value));
        return text.toString();
    }

    /** RelPath + content digest order: files sorted by path, each contributing path bytes + content bytes. */
    public static String dirHash(Path path) throws IOException {
        if (!Files.isDirectory(path)) return null;
        MessageDigest digest = digestOf();
        List<Path> files = new ArrayList<>();
        try (var walk = Files.walk(path)) {
            walk.filter(Files::isRegularFile).forEach(files::add);
        }
        Collections.sort(files);
        for (Path file : files) {
            digest.update(path.relativize(file).toString().getBytes(StandardCharsets.UTF_8));
            digest.update(Files.readAllBytes(file));
        }
        return hex(digest.digest());
    }

    public static String fileHash(Path path) {
        if (!Files.isRegularFile(path)) return null;
        try {
            byte[] bytes;
            try (InputStream in = Files.newInputStream(path)) {
                bytes = in.readAllBytes();
            }
            return sha256Hex(bytes);
        } catch (IOException | OutOfMemoryError unreadable) {
            return null;
        }
    }

    static MessageDigest digestOf() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    public static Map<String, String> sourceDigests(Path projectRoot, Path injectRoot, Path matrixPath) throws IOException {
        Map<String, String> digests = new TreeMap<>();
        for (String rel : SOURCE_INPUTS) {
            Path p = projectRoot.resolve(rel);
            String value = dirHash(p);
            if (value == null) value = fileHash(p);
            digests.put(rel, value);
        }
        Path matrix = matrixPath != null ? matrixPath
            : projectRoot.resolve(SOURCE_MATRIX_KEY.substring(0, SOURCE_MATRIX_KEY.indexOf(':')));
        digests.put(SOURCE_MATRIX_KEY, fileHash(matrix));
        if (injectRoot != null && Files.isDirectory(injectRoot)) {
            for (String rel : INJECT_KEYS) {
                Path p = injectRoot.resolve(rel);
                String value = dirHash(p);
                if (value == null) value = fileHash(p);
                digests.put("inject:" + rel, value);
            }
        }
        return digests;
    }

    public static Map<String, String> xmlIdentity(Path runRoot) throws IOException {
        Map<String, String> ident = new TreeMap<>();
        for (Path suite : sortedChildren(runRoot)) {
            if (!Files.isDirectory(suite)) continue;
            for (Path xml : sortedChildren(suite)) {
                if (!Files.isRegularFile(xml) || !xml.getFileName().toString().startsWith("TEST-")) continue;
                ident.put(runRoot.relativize(xml).toString(), fileHash(xml));
            }
        }
        return ident;
    }

    static Long mtimeEpoch(Path file) {
        try {
            return Files.getLastModifiedTime(file).toInstant().toEpochMilli() / 1000L;
        } catch (IOException unreadable) {
            return null;
        }
    }

    static String iso(long epochSeconds) {
        try {
            return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(
                Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()));
        } catch (Exception outOfRange) {
            return Long.toString(epochSeconds);
        }
    }

    static List<Path> sortedChildren(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        List<Path> children = new ArrayList<>();
        try (var stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) children.add(child);
        }
        Collections.sort(children);
        return children;
    }

    // --- bindings / scope ------------------------------------------------------

    public static final class Bindings {
        public final Map<String, List<String>> bindings = new TreeMap<>();
        public final Map<String, Object> scope;
        Bindings(Map<String, Object> scope) { this.scope = scope; }
    }

    public static Bindings loadBindings(Path matrixPath) throws IOException {
        Path path = matrixPath.resolveSibling("oem-case-bindings.json");
        if (!Files.isRegularFile(path)) return new Bindings(Map.of());
        Map<String, Object> wrapper = toMap(new JSONObject(Files.readString(path, StandardCharsets.UTF_8)));
        Object candidate = wrapper.get("bindings") instanceof JSONObject ? wrapper.get("bindings") : wrapper;
        Map<String, List<String>> raw = new TreeMap<>();
        if (candidate instanceof JSONObject) {
            JSONObject bindings = (JSONObject) candidate;
            for (String key : bindings.keySet()) {
                List<String> leaves = new ArrayList<>();
                for (Object x : bindings.getJSONArray(key)) {
                    if (x instanceof String) leaves.add(normLeaf((String) x));
                }
                if (!leaves.isEmpty()) raw.put(key, leaves);
            }
        }
        Object nested = wrapper.get("leafScope");
        Bindings result = new Bindings(nested instanceof JSONObject ? toMap((JSONObject) nested) : Map.of());
        result.bindings.putAll(raw);
        return result;
    }

    static Map<String, Object> toMap(JSONObject object) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (String key : object.keySet()) map.put(key, object.get(key));
        return map;
    }

    public static boolean leafIsShared(String leaf, Map<String, Object> scope) {
        List<String> perProfile = stringList(scope.get("perProfileClassPrefixes"));
        List<String> shared = stringList(scope.get("sharedClassPrefixes"));
        for (String prefix : perProfile) if (leaf.startsWith(prefix)) return false;
        for (String prefix : shared) if (leaf.startsWith(prefix)) return true;
        throw new IllegalArgumentException("leaf-scope-unclassified:" + leaf);
    }

    public static Map<String, Integer> matrixProfileSdks(JSONObject matrix) {
        Map<String, Integer> sdks = new TreeMap<>();
        for (Object rawProfile : matrix.optJSONArray("profiles") == null ? new JSONArray() : matrix.getJSONArray("profiles")) {
            if (rawProfile instanceof JSONObject) {
                JSONObject profile = (JSONObject) rawProfile;
                if (profile.has("id")) sdks.put(profile.getString("id"), profile.optInt("androidApi"));
            }
        }
        return sdks;
    }

    public static String sdkProbeLeaf(Map<String, Object> scope) {
        Object leaf = scope.get("sdkProbeLeaf");
        if (!(leaf instanceof String) || ((String) leaf).isEmpty())
            throw new IllegalArgumentException("bindings-leaf-scope:sdkProbeLeaf-missing");
        return normLeaf((String) leaf);
    }

    static List<String> stringList(Object value) {
        List<String> list = new ArrayList<>();
        if (value == null) return list;
        if (value instanceof Collection) {
            for (Object x : (Collection<?>) value) if (x != null) list.add(String.valueOf(x));
        } else if (value instanceof Iterable) {
            for (Object x : (Iterable<?>) value) if (x != null) list.add(String.valueOf(x));
        }
        return list;
    }

    // --- producer ---------------------------------------------------------------

    public static final class EmitOptions {
        public Path root;
        public String runId = "";
        public Path matrix;
        public String phase = "";
        public String command = "";
        public String suites = "";
        public Path injectDir;
        public String driverSha = "";
        public List<String> origDirs = List.of();
        public List<String> origXml = List.of();
        public Path runRootParent;
    }

    public static int emitReceipt(EmitOptions options, PrintStream out, PrintStream err) throws IOException {
        Path runDir = options.runRootParent != null
            ? options.runRootParent.resolve(options.runId)
            : options.root.resolve("build").resolve("oem-offline").resolve(options.runId);
        Path path = runDir.resolve(RUN_RECEIPT);
        if ("open".equals(options.phase)) {
            if (Files.isRegularFile(path)) {
                err.println("run receipt already open: " + path);
                return 2;
            }
            Files.createDirectories(runDir);
            Map<String, String> pre = sourceDigests(options.root, options.injectDir, options.matrix);
            JSONObject preJson = new JSONObject();
            for (var entry : pre.entrySet()) {
                if (entry.getValue() == null) preJson.put(entry.getKey(), JSONObject.NULL);
                else preJson.put(entry.getKey(), entry.getValue());
            }
            preJson.put(DRIVER_BINARY_IDENTITY_KEY, options.driverSha.isEmpty() ? JSONObject.NULL : options.driverSha);
            JSONObject receipt = new JSONObject()
                .put("schema", SCHEMA)
                .put("runId", options.runId)
                .put("command", options.command)
                .put("startedAtEpoch", System.currentTimeMillis() / 1000.0)
                .put("sourcePreHashes", preJson)
                .put("injectRoot", options.injectDir == null ? JSONObject.NULL : options.injectDir.toAbsolutePath().toString())
                .put("sourceKeys", JSONObject.NULL);
            writeJson(path, receipt);
            out.println("run receipt opened start=" + receipt.getDouble("startedAtEpoch"));
            return 0;
        }
        if ("close".equals(options.phase)) {
            if (!Files.isRegularFile(path)) {
                err.println("run receipt missing; run --phase-open first");
                return 2;
            }
            JSONObject receipt = new JSONObject(Files.readString(path, StandardCharsets.UTF_8));
            if (receipt.optInt("schema") != SCHEMA || !receipt.has("sourcePreHashes")) {
                err.println("open receipt is not schema " + SCHEMA);
                return 2;
            }
            Map<String, String> post = sourceDigests(options.root, options.injectDir, options.matrix);
            JSONObject preObject = receipt.getJSONObject("sourcePreHashes");
            boolean preHasDriver = preObject.has(DRIVER_BINARY_IDENTITY_KEY);
            String preDriver = preHasDriver && !preObject.isNull(DRIVER_BINARY_IDENTITY_KEY)
                ? preObject.getString(DRIVER_BINARY_IDENTITY_KEY) : null;
            if (!options.driverSha.isEmpty()) post.put(DRIVER_BINARY_IDENTITY_KEY, options.driverSha);
            else if (preDriver != null) post.put(DRIVER_BINARY_IDENTITY_KEY, preDriver);
            else post.put(DRIVER_BINARY_IDENTITY_KEY, null);
            JSONObject postJson = new JSONObject();
            for (var entry : post.entrySet()) {
                if (entry.getValue() == null) postJson.put(entry.getKey(), JSONObject.NULL);
                else postJson.put(entry.getKey(), entry.getValue());
            }
            if (!stringSet(preObject.keySet()).equals(post.keySet())) {
                err.println("source digest key set changed during run");
                return 3;
            }
            List<String> drift = new ArrayList<>();
            for (String key : post.keySet()) {
                String before = preObject.has(key) && !preObject.isNull(key)
                    ? preObject.getString(key) : null;
                String after = post.get(key);
                if (!Objects.equals(before, after)) drift.add(key);
            }
            if (!drift.isEmpty()) {
                for (String key : drift) err.println("source drift during run: " + key);
                return 3;
            }
            double started = receipt.getDouble("startedAtEpoch");
            JSONObject suitesMeta = options.suites.isEmpty()
                ? new JSONObject() : new JSONObject(options.suites);
            // Freshness gate on the ORIGINAL suite outputs: a stale original
            // cannot be refreshed by copying it into the run tree.
            Map<String, JSONObject> origIdentity = new TreeMap<>();
            if (!options.origXml.isEmpty()) {
                for (String relFile : options.origXml) {
                    Path full = options.root.resolve(relFile);
                    if (!Files.isRegularFile(full)) {
                        err.println("original suite XML missing: " + relFile);
                        return 4;
                    }
                    Long mtime = mtimeEpoch(full);
                    if (mtime != null && mtime < (long) Math.floor(started) - XML_START_TOLERANCE_S) {
                        err.println("stale ORIGINAL XML refused: " + full + " (copy would re-stamp it)");
                        return 4;
                    }
                    origIdentity.put(relFile, identityEntry(full));
                }
            } else {
                for (String relDir : options.origDirs) {
                    Path od = options.root.resolve(relDir);
                    if (!Files.isDirectory(od)) {
                        err.println("original results dir missing: " + relDir);
                        return 4;
                    }
                    List<Path> xmls = new ArrayList<>();
                    try (var stream = Files.newDirectoryStream(od, "TEST-*.xml")) {
                        for (Path xml : stream) xmls.add(xml);
                    }
                    Collections.sort(xmls);
                    for (Path full : xmls) {
                        Long mtime = mtimeEpoch(full);
                        if (mtime != null && mtime < (long) Math.floor(started) - XML_START_TOLERANCE_S) {
                            err.println("stale ORIGINAL XML refused: " + full + " (copy would re-stamp it)");
                            return 4;
                        }
                        origIdentity.put(options.root.relativize(full).toString(), identityEntry(full));
                    }
                }
            }
            if (origIdentity.isEmpty()) {
                err.println("no original suite XML found in --orig-dirs/--orig-xml");
                return 4;
            }
            JSONObject profileSdks = new JSONObject();
            for (String profile : PROFILES) {
                JSONObject meta = suitesMeta.optJSONObject(profile);
                profileSdks.put(profile, meta == null ? 0 : meta.optInt("sdk", 0));
            }
            JSONObject suiteExits = new JSONObject();
            for (String suite : suitesMeta.keySet()) suiteExits.put(suite, suitesMeta.getJSONObject(suite).optInt("exitCode", 1));
            Map<String, String> identity = xmlIdentity(runDir);
            JSONObject xmlIdentJson = new JSONObject();
            Map<String, Long> mtimesNow = xmlMtimes(runDir);
            for (var entry : identity.entrySet()) {
                Long mtime = mtimesNow.get(entry.getKey());
                xmlIdentJson.put(entry.getKey(), new JSONObject()
                    .put("sha256", entry.getValue())
                    .put("mtimeEpoch", mtime == null ? -1.0 : mtime.doubleValue()));
            }
            receipt.put("endedAtEpoch", System.currentTimeMillis() / 1000.0)
                .put("sourcePostHashes", postJson)
                .put("sourceKeys", new JSONArray(new ArrayList<>(post.keySet())))
                .put("profileSdks", profileSdks)
                .put("suiteExitCodes", suiteExits)
                .put("xmlIdentity", xmlIdentJson)
                .put("origXmlIdentity", new JSONObject(origIdentity));
            writeJson(path, receipt);
            out.println("run receipt closed end=" + receipt.getDouble("endedAtEpoch"));
            return 0;
        }
        err.println("unknown phase: " + options.phase);
        return 2;
    }

    static JSONObject identityEntry(Path file) {
        Long mtime = mtimeEpoch(file);
        return new JSONObject().put("sha256", fileHash(file)).put("mtimeEpoch", mtime == null ? -1.0 : mtime.doubleValue());
    }

    static Set<String> stringSet(Iterable<String> keys) {
        Set<String> set = new TreeSet<>();
        for (String key : keys) set.add(key);
        return set;
    }

    static void writeJson(Path path, JSONObject object) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, pretty(object) + "\n", StandardCharsets.UTF_8);
    }

    /** Obj-canon JSON with sorted keys + Python-float-compatible number rendering. */
    static String pretty(JSONObject object) {
        StringBuilder text = new StringBuilder();
        writePretty(object, text, 0);
        return text.toString();
    }

    static void writePretty(Object value, StringBuilder text, int depth) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            List<String> keys = new ArrayList<>(object.keySet());
            Collections.sort(keys);
            if (keys.isEmpty()) { text.append("{}"); return; }
            text.append("{\n");
            for (int i = 0; i < keys.size(); i++) {
                text.append("  ".repeat(depth + 1)).append(JSONObject.quote(keys.get(i))).append(": ");
                writePretty(object.get(keys.get(i)), text, depth + 1);
                text.append(i + 1 < keys.size() ? ",\n" : "\n");
            }
            text.append("  ".repeat(depth)).append("}");
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            if (array.isEmpty()) { text.append("[]"); return; }
            text.append("[\n");
            for (int i = 0; i < array.length(); i++) {
                text.append("  ".repeat(depth + 1));
                writePretty(array.get(i), text, depth + 1);
                text.append(i + 1 < array.length() ? ",\n" : "\n");
            }
            text.append("  ".repeat(depth)).append("]");
        } else if (value == null || value == JSONObject.NULL) {
            text.append("null");
        } else if (value instanceof Number) {
            text.append(number((Number) value));
        } else if (value instanceof Boolean) {
            text.append(value);
        } else {
            text.append(JSONObject.quote(String.valueOf(value)));
        }
    }

    static String number(Number value) {
        if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte) {
            return value.toString();
        }
        double d = value.doubleValue();
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            // Python renders 3.0 as 3.0
            if (d == (long) d) return (long) d + ".0";
        }
        return Double.toString(d);
    }

    // --- supplemental definition check -------------------------------------------

    public static Map<String, List<String>> validateSupplementalDefinition(JSONObject matrix, List<String> problems) {
        try {
            if (!matrix.has("offlineSupplementalRequired") || matrix.isNull("offlineSupplementalRequired")) {
                problems.add("supplemental-definition-invalid:group-missing");
                return Map.of();
            }
            Object suppRaw = matrix.get("offlineSupplementalRequired");
            if (!(suppRaw instanceof JSONObject)) {
                problems.add("supplemental-definition-invalid:not-an-object");
                return Map.of();
            }
            JSONObject supp = (JSONObject) suppRaw;
            if (!supp.keySet().equals(new HashSet<>(SUPPLEMENTAL_GROUPS.keySet()))) {
                if (supp.isEmpty()) problems.add("supplemental-definition-invalid:profile-set-empty");
                else problems.add("supplemental-definition-invalid:profile-set:" + String.join(",", new TreeSet<>(supp.keySet())));
                return Map.of();
            }
            Map<String, List<String>> result = new TreeMap<>();
            for (String pid : new TreeSet<>(SUPPLEMENTAL_GROUPS.keySet())) {
                GroupPin want = SUPPLEMENTAL_GROUPS.get(pid);
                Object leavesRaw = supp.get(pid);
                if (!(leavesRaw instanceof JSONArray)) {
                    problems.add("supplemental-definition-invalid:leaves-not-a-list:" + pid);
                    return Map.of();
                }
                List<String> names = new ArrayList<>();
                for (Object x : (JSONArray) leavesRaw) {
                    if (!(x instanceof String)) {
                        problems.add("supplemental-definition-invalid:bad-leaf-entry:" + pid);
                        return Map.of();
                    }
                    names.add(normLeaf((String) x));
                }
                if (names.isEmpty()) {
                    problems.add("supplemental-definition-invalid:leaves-empty:" + pid);
                    return Map.of();
                }
                if (new HashSet<>(names).size() != names.size()) {
                    problems.add("supplemental-definition-invalid:leaves-duplicated:" + pid);
                    return Map.of();
                }
                if (names.size() != want.count) {
                    problems.add("supplemental-definition-invalid:count:" + pid + ":" + names.size());
                    return Map.of();
                }
                List<String> sorted = new ArrayList<>(names);
                Collections.sort(sorted);
                String digest = sha256Hex((String.join("\n", sorted) + "\n").getBytes(StandardCharsets.UTF_8));
                if (!digest.equals(want.sha256)) {
                    problems.add("supplemental-definition-invalid:sha256-mismatch:" + pid);
                    return Map.of();
                }
                result.put(pid, names);
            }
            return result;
        } catch (Exception unreadable) {
            problems.add("supplemental-definition-invalid:matrix-unreadable");
            return Map.of();
        }
    }

    // --- validator ------------------------------------------------------------------

    static JSONObject jsonOrNull(JSONObject object, String key) {
        return object != null && object.has(key) && !object.isNull(key) && object.get(key) instanceof JSONObject
            ? object.getJSONObject(key) : null;
    }

    static Set<String> keysOf(JSONObject digests) {
        Set<String> keys = new TreeSet<>();
        if (digests != null) for (String key : digests.keySet()) keys.add(key);
        return keys;
    }

    static String digestOrNull(JSONObject digests, String key) {
        if (digests == null || !digests.has(key) || digests.isNull(key)) return null;
        Object value = digests.get(key);
        return value instanceof String && !((String) value).isEmpty() ? (String) value : null;
    }

    static JSONObject checkRunReceipt(Path runRoot, String expectedRun, JSONObject matrix,
        Path matrixPath, Path projectRoot, Set<String> allLeaves, List<String> problems) throws IOException {
        Path path = runRoot.resolve(RUN_RECEIPT);
        if (!Files.isRegularFile(path)) {
            problems.add("receipt-missing:" + RUN_RECEIPT);
            return null;
        }
        JSONObject receipt;
        try {
            receipt = new JSONObject(Files.readString(path, StandardCharsets.UTF_8));
        } catch (Exception unreadable) {
            problems.add("receipt-unreadable:" + unreadable.getMessage());
            return null;
        }
        if (receipt.optInt("schema") != SCHEMA) {
            problems.add("receipt-bad-schema:" + receipt.opt("schema"));
            return null;
        }
        if (!expectedRun.equals(receipt.optString("runId"))) {
            problems.add("receipt-runid-mismatch:" + receipt.opt("runId"));
            return null;
        }
        JSONObject pre = jsonOrNull(receipt, "sourcePreHashes");
        JSONObject post = jsonOrNull(receipt, "sourcePostHashes");
        for (String[] named : new String[][] {{"sourcePreHashes", null}, {"sourcePostHashes", null}}) {
            JSONObject digests = "sourcePreHashes".equals(named[0]) ? pre : post;
            if (digests == null || digests.isEmpty()) {
                problems.add("receipt-" + named[0] + "-empty");
                return null;
            }
            Set<String> required = new TreeSet<>(SOURCE_INPUTS);
            required.add(SOURCE_MATRIX_KEY);
            Set<String> unknown = new TreeSet<>(keysOf(digests));
            unknown.removeAll(required);
            for (String key : INJECT_KEYS) { unknown.remove(key); unknown.remove("inject:" + key); }
            unknown.remove(DRIVER_BINARY_IDENTITY_KEY);
            if (!unknown.isEmpty()) {
                problems.add("receipt-" + named[0] + "-unknown-keys:" + unknown.iterator().next());
                return null;
            }
            Set<String> missingKeys = new TreeSet<>(required);
            missingKeys.removeAll(keysOf(digests));
            if (!missingKeys.isEmpty()) {
                problems.add("receipt-" + named[0] + "-missing-key:" + missingKeys.iterator().next());
                return null;
            }
            for (String key : new TreeSet<>(digests.keySet())) {
                String digest = digestOrNull(digests, key);
                if (key.equals(SOURCE_MATRIX_KEY)) continue;
                if (key.equals(DRIVER_BINARY_IDENTITY_KEY)) {
                    if (digest == null) problems.add("receipt-" + named[0] + "-driver-sha-null");
                    continue;
                }
                String injectPrefixed = key.startsWith("inject:") ? key.substring("inject:".length()) : null;
                Path base = injectPrefixed != null
                    ? Paths.get(receipt.optString("injectRoot", ""))
                    : projectRoot;
                String relPath = injectPrefixed != null ? injectPrefixed : key;
                if (injectPrefixed != null && receipt.optString("injectRoot", "").isEmpty()) {
                    problems.add("receipt-inject-root-missing");
                    continue;
                }
                String actual = dirHash(base.resolve(relPath));
                if (actual == null) actual = fileHash(base.resolve(relPath));
                if (digest == null) {
                    if (SOURCE_INPUTS.contains(relPath) && actual != null) {
                        problems.add("receipt-" + named[0] + "-null-existing:" + relPath);
                        continue;
                    }
                    problems.add("receipt-" + named[0] + "-null:" + relPath);
                    continue;
                }
                if ("sourcePostHashes".equals(named[0]) && actual == null) {
                    problems.add("receipt-sourcePostHashes-nonexistent-path:" + relPath);
                    continue;
                }
                if ("sourcePostHashes".equals(named[0]) && !digest.equals(actual)) {
                    problems.add("source-hash-drift:" + relPath);
                }
            }
        }
        if (pre != null && post != null && !keysOf(pre).equals(keysOf(post))) {
            problems.add("receipt-source-pre-post-keyset");
        }
        String matrixDigest = fileHash(matrixPath);
        for (String name : List.of("sourcePreHashes", "sourcePostHashes")) {
            JSONObject digests = "sourcePreHashes".equals(name) ? pre : post;
            String got = digests == null ? null : digestOrNull(digests, SOURCE_MATRIX_KEY);
            if (got != null && matrixDigest != null && !got.equals(matrixDigest)) {
                problems.add("source-hash-drift:" + name + ":" + SOURCE_MATRIX_KEY);
            }
        }
        if (pre != null && post != null) {
            for (String key : post.keySet()) {
                String before = digestOrNull(pre, key);
                String after = digestOrNull(post, key);
                if (!Objects.equals(before, after)) { problems.add("source-drift-during-run"); break; }
            }
        }
        Object startedRaw = receipt.opt("startedAtEpoch");
        Object endedRaw = receipt.opt("endedAtEpoch");
        if (!(startedRaw instanceof Number) || !(endedRaw instanceof Number)
            || ((Number) startedRaw).doubleValue() >= ((Number) endedRaw).doubleValue()) {
            problems.add("receipt-window-invalid");
            return null;
        }
        double ended = ((Number) endedRaw).doubleValue();
        if (Math.abs(System.currentTimeMillis() / 1000.0 - ended) > MAX_RUN_WINDOW_S) {
            problems.add("receipt-window-stale:" + iso((long) ended));
            return null;
        }
        JSONObject sdks = jsonOrNull(receipt, "profileSdks");
        Map<String, Integer> expectedSdks = matrixProfileSdks(matrix);
        Set<String> profileSuiteSet = new HashSet<>(PROFILES);
        profileSuiteSet.add(SHARED_SUITE);
        if (sdks == null || !sdks.keySet().equals(new TreeSet<>(PROFILES))) {
            problems.add("receipt-profile-sdks-invalid");
        } else {
            for (String profile : PROFILES) {
                if (sdks.optInt(profile) != expectedSdks.getOrDefault(profile, Integer.MIN_VALUE)) {
                    problems.add("receipt-sdk-mismatch:" + profile + ":" + sdks.opt(profile)
                        + "!=" + expectedSdks.get(profile));
                }
            }
        }
        JSONObject exits = jsonOrNull(receipt, "suiteExitCodes");
        if (exits == null || !exits.keySet().equals(profileSuiteSet)) {
            problems.add("receipt-suite-exits-invalid");
        } else {
            for (String suite : new TreeSet<>(exits.keySet())) {
                if (exits.optInt(suite) != 0) problems.add("suite-failed:" + suite + ":" + exits.opt(suite));
            }
        }
        boolean ranDriver = allLeaves.stream().anyMatch(l -> l.startsWith("ru.voboost.agents.AgentOemDaemonDriverContractTest"));
        if (ranDriver) {
            Set<String> want = new TreeSet<>();
            for (String key : INJECT_KEYS) want.add("inject:" + key);
            want.add(DRIVER_BINARY_IDENTITY_KEY);
            Set<String> have = new TreeSet<>();
            for (String key : keysOf(post)) if (key.startsWith("inject:")) have.add(key);
            if (!have.equals(want)) {
                problems.add("receipt-inject-identity-invalid:" + have + "!=" + want);
            } else if (digestOrNull(post, DRIVER_BINARY_IDENTITY_KEY) == null) {
                problems.add("receipt-driver-binary-sha-missing");
            }
        }
        return receipt;
    }

    static final class SuiteParse {
        final Map<String, int[]> cases = new HashMap<>();
        int total = 0;
    }

    /** Minimal DOM parse of a Jest/Gradle-style TEST-*.xml suite file. */
    static SuiteParse parseSuite(Path xmlPath) throws Exception {
        javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        org.w3c.dom.Document document = factory.newDocumentBuilder().parse(xmlPath.toFile());
        org.w3c.dom.Element root = document.getDocumentElement();
        SuiteParse result = new SuiteParse();
        result.total = root.hasAttribute("tests") ? Integer.parseInt(root.getAttribute("tests")) : 0;
        org.w3c.dom.NodeList testcases = root.getElementsByTagName("testcase");
        for (int i = 0; i < testcases.getLength(); i++) {
            org.w3c.dom.Element tc = (org.w3c.dom.Element) testcases.item(i);
            String name = normLeaf(tc.getAttribute("classname") + "." + tc.getAttribute("name"));
            int failed = countChildren(tc, "failure") + countChildren(tc, "error");
            int skipped = countChildren(tc, "skipped");
            result.cases.put(name, new int[] {failed, skipped});
        }
        return result;
    }

    static int countChildren(org.w3c.dom.Element element, String tag) {
        return element.getElementsByTagName(tag).getLength();
    }

    static void checkXmlIdentity(Path runRoot, JSONObject receipt, List<String> problems) throws IOException {
        JSONObject expect = jsonOrNull(receipt, "xmlIdentity");
        if (expect == null || expect.isEmpty()) {
            problems.add("receipt-xml-identity-empty");
            return;
        }
        Map<String, String> actual = xmlIdentity(runRoot);
        // Structured receipts store {sha256, mtimeEpoch} per XML file.
        boolean structured = !expect.isEmpty()
            && expect.get(expect.keys().next()) instanceof JSONObject;
        if (structured && !actual.keySet().equals(expect.keySet())) {
            problems.add("xml-identity-set-mismatch");
        }
        Map<String, Long> mtimes = structured ? xmlMtimes(runRoot) : null;
        for (String rel : new TreeSet<>(actual.keySet())) {
            if (!expect.has(rel)) {
                if (structured) continue;
                problems.add("xml-identity-set-mismatch");
                continue;
            }
            Object entry = expect.get(rel);
            if (structured) {
                JSONObject meta = (JSONObject) entry;
                if (!actual.get(rel).equals(meta.optString("sha256"))) {
                    problems.add("xml-identity-hash:" + rel);
                } else {
                    double got = mtimes.containsKey(rel) ? mtimes.get(rel) : -1.0;
                    double want = meta.optDouble("mtimeEpoch", -1.0);
                    if (Math.abs(got - want) > 2) problems.add("xml-identity-mtime:" + rel);
                }
            } else if (!actual.get(rel).equals(expect.optString(rel))) {
                problems.add("xml-identity-hash:" + rel);
            }
        }
        JSONObject orig = jsonOrNull(receipt, "origXmlIdentity");
        if (orig == null || orig.isEmpty()) {
            problems.add("receipt-orig-identity-empty");
            return;
        }
        for (String orel : new TreeSet<>(orig.keySet())) {
            Object metaRaw = orig.get(orel);
            String sha = metaRaw instanceof JSONObject ? ((JSONObject) metaRaw).optString("sha256") : String.valueOf(metaRaw);
            String name = Paths.get(orel).getFileName().toString();
            boolean matched = false;
            for (String key : expect.keySet()) {
                Object entry = expect.get(key);
                String entrySha = entry instanceof JSONObject ? ((JSONObject) entry).optString("sha256") : String.valueOf(entry);
                if (Paths.get(key).getFileName().toString().equals(name) && entrySha.equals(sha)) { matched = true; break; }
            }
            if (!matched) problems.add("orig-copy-mismatch:" + orel);
        }
    }

    static Map<String, Long> xmlMtimes(Path runRoot) throws IOException {
        Map<String, Long> mtimes = new TreeMap<>();
        for (Path suite : sortedChildren(runRoot)) {
            if (!Files.isDirectory(suite)) continue;
            for (Path xml : sortedChildren(suite)) {
                if (!Files.isRegularFile(xml) || !xml.getFileName().toString().startsWith("TEST-")) continue;
                Long mtime = mtimeEpoch(xml);
                if (mtime != null) mtimes.put(runRoot.relativize(xml).toString(), mtime);
            }
        }
        return mtimes;
    }

    public static Result validateRun(Path runRoot, Path matrixPath, Path checkout) throws Exception {
        Result result = new Result();
        List<String> problems = result.problems, missing = result.missing;
        if (!Files.isDirectory(runRoot)) {
            problems.add("run-root-missing:" + runRoot);
            return result;
        }
        JSONObject matrix = new JSONObject(Files.readString(matrixPath, StandardCharsets.UTF_8));
        JSONArray requiredRaw = matrix.optJSONArray("offlineAcceptance") == null
            ? new JSONArray() : matrix.getJSONArray("offlineAcceptance");
        if (requiredRaw.isEmpty()) {
            problems.add("matrix-no-offline-acceptance");
            return result;
        }
        for (Object entry : requiredRaw) result.required.add(entry);
        Bindings loaded = loadBindings(matrixPath);
        if (loaded.bindings.isEmpty()) {
            problems.add("bindings-empty-or-missing");
            return result;
        }
        String expectedRun = runRoot.getFileName().toString();
        Path projectRoot = checkout != null ? checkout
            : matrixPath.toAbsolutePath().getParent().getParent().getParent();

        // Legacy v2 per-suite receipts are refused outright.
        for (Path legacy : sortedChildren(runRoot)) {
            if (Files.isDirectory(legacy) && Files.isRegularFile(legacy.resolve("receipt.json"))) {
                problems.add("receipt-legacy-schema:" + legacy.getFileName());
            }
        }
        Map<String, Map<String, int[]>> suites = new TreeMap<>();
        Set<String> allLeaves = new TreeSet<>();
        for (Path suiteDir : sortedChildren(runRoot)) {
            if (!Files.isDirectory(suiteDir)) continue;
            String suite = suiteDir.getFileName().toString();
            List<Path> xmls = new ArrayList<>();
            try (var stream = Files.newDirectoryStream(suiteDir, "TEST-*.xml")) {
                for (Path xml : stream) xmls.add(xml);
            }
            Collections.sort(xmls);
            if (xmls.isEmpty()) problems.add("no-xml:" + suite);
            Map<String, int[]> leaves = new HashMap<>();
            int total = 0;
            for (Path xml : xmls) {
                SuiteParse parsed;
                try {
                    parsed = parseSuite(xml);
                } catch (Exception unreadable) {
                    problems.add("xml-unreadable:" + suite + ":" + unreadable.getMessage());
                    continue;
                }
                total += parsed.total;
                for (var entry : parsed.cases.entrySet()) {
                    int failed = entry.getValue()[0], skipped = entry.getValue()[1];
                    if (failed > 0) problems.add("case-failed:" + suite + ":" + entry.getKey());
                    if (skipped > 0) problems.add("case-skipped:" + suite + ":" + entry.getKey());
                    leaves.put(entry.getKey(), entry.getValue());
                }
            }
            if (!suite.equals(SHARED_SUITE) && total == 0) problems.add("profile-zero-tests:" + suite);
            allLeaves.addAll(leaves.keySet());
            suites.put(suite, leaves);
        }
        if (!suites.containsKey(SHARED_SUITE)) problems.add("shared-run-missing");
        for (String profile : PROFILES) {
            if (!suites.containsKey(profile)) problems.add("profile-run-missing:" + profile);
        }
        JSONObject receipt = checkRunReceipt(runRoot, expectedRun, matrix, matrixPath, projectRoot, allLeaves, problems);
        if (receipt != null) {
            checkXmlIdentity(runRoot, receipt, problems);
            try {
                String probe = sdkProbeLeaf(loaded.scope);
                for (String profile : PROFILES) {
                    if (!suites.getOrDefault(profile, Map.of()).containsKey(probe)) {
                        problems.add("sdk-observable-missing:" + profile + ":" + probe);
                    }
                }
            } catch (IllegalArgumentException noProbe) {
                problems.add(noProbe.getMessage());
            }
            Map<String, List<String>> supplemental = validateSupplementalDefinition(matrix, problems);
            for (var entry : supplemental.entrySet()) {
                String pid = entry.getKey();
                List<String> names = new ArrayList<>();
                for (Object x : (List<?>) entry.getValue()) names.add(normLeaf(String.valueOf(x)));
                if (names.isEmpty()) { problems.add("supplemental-list-empty:" + pid); continue; }
                Set<String> seen = new HashSet<>();
                List<String> duplicates = new ArrayList<>();
                for (String name : names) if (!seen.add(name)) duplicates.add(name);
                if (!duplicates.isEmpty()) {
                    Collections.sort(duplicates);
                    problems.add("supplemental-list-duplicates:" + pid + ":" + duplicates.get(0));
                    continue;
                }
                if (!suites.containsKey(pid)) { problems.add("supplemental-suite-not-run:" + pid); continue; }
                for (String leaf : names) {
                    if (!suites.getOrDefault(pid, Map.of()).containsKey(leaf)) {
                        problems.add("supplemental-leaf-not-run:" + pid + ":" + leaf);
                    }
                }
            }
        }
        for (Object rawEntry : requiredRaw) {
            String caseId;
            String profile = null;
            if (rawEntry instanceof JSONObject) {
                caseId = ((JSONObject) rawEntry).optString("caseId");
                profile = ((JSONObject) rawEntry).optString("profile", null);
            } else {
                caseId = String.valueOf(rawEntry);
            }
            List<String> leavesFor = loaded.bindings.getOrDefault(caseId + "@" + profile, List.of());
            if (leavesFor.isEmpty()) {
                missing.add("binding-missing:" + caseId + "@" + profile);
                continue;
            }
            if (profile != null && !suites.containsKey(profile)) {
                missing.add("suite-not-run:[" + caseId + "]@" + profile);
                continue;
            }
            for (String leaf : leavesFor) {
                Map<String, int[]> where = null;
                try {
                    if (leafIsShared(leaf, loaded.scope)) where = suites.get(SHARED_SUITE);
                    else if (profile != null) where = suites.get(profile);
                } catch (IllegalArgumentException unclassified) {
                    problems.add(unclassified.getMessage() + ":" + caseId + "@" + profile);
                    continue;
                }
                if (where == null) {
                    missing.add("suite-not-run:" + caseId + "@" + profile + ":" + leaf);
                    continue;
                }
                if (!where.containsKey(leaf)) {
                    missing.add("leaf-not-run:" + caseId + "@" + profile + ":" + leaf);
                }
            }
        }
        return result;
    }

    // --- CLI ----------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        int exit = cli(System.out, System.err, args);
        if (exit != 0) System.exit(exit);
    }

    public static int cli(PrintStream out, PrintStream err, String[] args) throws Exception {
        if (args.length < 1) {
            err.println("usage: OemRunValidator <validate|emit-receipt|selftest> [options]");
            return 2;
        }
        Map<String, List<String>> options = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) { err.println("unknown argument: " + arg); return 2; }
            String key = arg.substring(2);
            List<String> values = options.computeIfAbsent(key, k -> new ArrayList<>());
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) values.add(args[++i]);
            else values.add("");
        }
        switch (args[0]) {
            case "emit-receipt": {
                EmitOptions emit = new EmitOptions();
                emit.root = Paths.get(required(options, err, "root"));
                emit.runId = required(options, err, "run-id");
                emit.matrix = Paths.get(required(options, err, "matrix"));
                emit.phase = optional(options, "phase", "");
                emit.command = optional(options, "command", "");
                emit.suites = optional(options, "suites", "");
                String injectDir = optional(options, "inject-dir", "");
                if (!injectDir.isEmpty()) emit.injectDir = Paths.get(injectDir);
                emit.driverSha = optional(options, "driver-sha", "");
                emit.origDirs = options.getOrDefault("orig-dirs", List.of());
                emit.origXml = options.getOrDefault("orig-xml", List.of());
                String runRootParent = optional(options, "run-root-parent", "");
                if (!runRootParent.isEmpty()) emit.runRootParent = Paths.get(runRootParent);
                return emitReceipt(emit, out, err);
            }
            case "validate": {
                Path output = Paths.get(required(options, err, "output"));
                Path matrix = Paths.get(required(options, err, "matrix"));
                String checkout = optional(options, "checkout", "");
                Result result = validateRun(output, matrix, checkout.isEmpty() ? null : Paths.get(checkout));
                for (String problem : result.problems) out.println("FAIL " + problem);
                for (String item : result.missing) out.println("MISSING " + item);
                if (!result.problems.isEmpty() || !result.missing.isEmpty()) {
                    out.println("accepted=NO");
                    return 1;
                }
                List<String> defProblems = new ArrayList<>();
                JSONObject matrixJson = new JSONObject(Files.readString(matrix, StandardCharsets.UTF_8));
                Map<String, List<String>> supplemental = validateSupplementalDefinition(matrixJson, defProblems);
                int supplementalN = defProblems.isEmpty()
                    ? supplemental.values().stream().mapToInt(List::size).sum() : 0;
                out.println(supplementalN > 0
                    ? "accepted=YES tuples=" + result.required.size() + " supplemental=" + supplementalN
                    : "accepted=YES tuples=" + result.required.size());
                return 0;
            }
            default:
                err.println("unknown mode: " + args[0]);
                return 2;
        }
    }

    static String required(Map<String, List<String>> options, PrintStream err, String key) {
        List<String> values = options.get(key);
        if (values == null || values.isEmpty() || values.get(0).isEmpty()) {
            err.println("--" + key + " is required");
            System.exit(2);
        }
        return values.get(0);
    }

    static String optional(Map<String, List<String>> options, String key, String fallback) {
        List<String> values = options.get(key);
        return values != null && !values.isEmpty() && !values.get(0).isEmpty() ? values.get(0) : fallback;
    }
}
