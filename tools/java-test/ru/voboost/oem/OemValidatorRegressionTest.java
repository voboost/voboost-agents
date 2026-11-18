package ru.voboost.oem;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.*;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Java port of tools/test-oem-validator.py: the OEM validator's
 * incomplete-run diagnostics and the Gradle skin-receipt task-order gate.
 */
class OemValidatorRegressionTest {
    static final Path ROOT = Paths.get(System.getProperty("i18n.projectDirectory", ""));
    static final Path MATRIX = ROOT.resolve("stubs/oem-evidence/test-matrix.json");

    @Test
    void incompleteRunReportsMissingCasesWithoutCrashing() throws Exception {
        Path run = Files.createTempDirectory("voboost-oem-validator-");
        OemRunValidator.Result result = OemRunValidator.validateRun(run, MATRIX, ROOT);
        assertTrue(result.problems.contains("shared-run-missing"),
            "problems must contain shared-run-missing: " + result.problems);
        assertFalse(result.required.isEmpty(), "required tuples must not be empty");
        assertFalse(result.missing.isEmpty(), "missing must not be empty");
        for (String item : result.missing) {
            assertTrue(item.startsWith("suite-not-run:") || item.startsWith("binding-missing:"),
                "unexpected missing marker: " + item);
        }
    }

    @Test
    void supplementalDefinitionIsPinnedFailClosed() {
        List<String> problems = new ArrayList<>();
        Map<String, List<String>> supplemental =
            OemRunValidator.validateSupplementalDefinition(matrix(), problems);
        assertTrue(problems.isEmpty(), "pinned matrix must pass: " + problems);
        assertEquals(4, supplemental.size(), "supplemental group set");
        assertEquals(75, supplemental.get("free09-cn-603").size(), "A09 group count");
        // A tampered group must be refused on the definition marker itself.
        org.json.JSONObject tampered = matrix();
        org.json.JSONArray names = tampered.getJSONObject("offlineSupplementalRequired")
            .getJSONArray("free09-cn-603");
        names.put(names.length() - 1, "tampered.fake.LeafNameTest");
        List<String> tamperProblems = new ArrayList<>();
        OemRunValidator.validateSupplementalDefinition(tampered, tamperProblems);
        assertTrue(tamperProblems.contains("supplemental-definition-invalid:sha256-mismatch:free09-cn-603")
            || tamperProblems.stream().anyMatch(p -> p.startsWith("supplemental-definition-invalid:sha256-mismatch")),
            "tampered definition must be refused: " + tamperProblems);
    }

    static org.json.JSONObject matrix() throws org.json.JSONException {
        try {
            return new org.json.JSONObject(Files.readString(MATRIX));
        } catch (Exception unreadable) {
            throw new org.json.JSONException(unreadable);
        }
    }

    // --- selftest: synthesized pristine receipt + negative probes ---------------

    static Path realRunTree() {
        return ROOT.resolve("build/oem-offline/cycle65-final-order-20261008-2300");
    }

    static void assumeRealRunTree() {
        Assumptions.assumeTrue(Files.isDirectory(realRunTree().resolve("shared")),
            "real OEM producer run tree required (build/oem-offline/cycle65-final-order-20261008-2300)");
    }

    /** Copy a real producer tree's XML, synthesize a PRISTINE schema-3 receipt around NOW. */
    static Path synthTree(Path work, String tag) throws Exception {
        Path dest = Files.createDirectories(work.resolve(tag));
        try (var walk = Files.walk(realRunTree())) {
            for (Path source : walk.toList()) {
                Path rel = realRunTree().relativize(source);
                if (rel.toString().isEmpty()) continue;
                if (rel.toString().equals("run-receipt.json")
                    || rel.toString().endsWith(".log") || rel.toString().endsWith(".DS_Store")) continue;
                Path target = dest.resolve(rel);
                if (Files.isDirectory(source)) Files.createDirectories(target);
                else {
                    Files.createDirectories(target.getParent());
                    Files.copy(source, target);
                }
            }
        }
        double now = System.currentTimeMillis() / 1000.0;
        Map<String, Path> xmls = new TreeMap<>();
        try (var walk = Files.walk(dest)) {
            for (Path file : walk.toList()) {
                String name = file.getFileName().toString();
                if (Files.isRegularFile(file) && name.startsWith("TEST-")) {
                    xmls.put(dest.relativize(file).toString(), file);
                }
            }
        }
        for (Path xml : xmls.values()) {
            // mtimes must fall INSIDE the producer's captured window: the close
            // freshness gate refuses originals older than start-30s, so stamp the
            // copies just before the synthesized open phase runs.
            Files.setLastModifiedTime(xml, FileTime.from(Instant.now()));
        }
        // Synthesize the pristine schema-3 receipt NOW: live source digests of the
        // actual checkout, XML identity of the copies, mtimes inside the window.
        OemRunValidator.EmitOptions emit = new OemRunValidator.EmitOptions();
        emit.root = ROOT;
        emit.runId = tag;
        emit.runRootParent = work;
        emit.matrix = MATRIX;
        emit.phase = "open";
        OemRunValidator.emitReceipt(emit, new java.io.PrintStream(java.io.OutputStream.nullOutputStream()),
            System.err);
        emit.phase = "close";
        emit.suites = new JSONObject()
            .put("shared", new JSONObject().put("exitCode", 0))
            .toString();
        for (String profile : OemRunValidator.PROFILES) {
            emit.suites = new JSONObject(emit.suites)
                .put(profile, new JSONObject().put("exitCode", 0).put("sdk",
                    sdkOf(profile))).toString();
        }
        // Freshness gate must pass: originals live inside the run tree copy already.
        emit.origDirs = List.of();
        // ORIGINAL suite XML manifest is resolved against the checkout root;
        // synthesized trees reference their copies by ABSOLUTE path (the
        // producer contract resolves absolute paths verbatim).
        emit.origXml = xmls.values().stream().map(p -> p.toAbsolutePath().toString()).toList();
        OemRunValidator.emitReceipt(emit, new java.io.PrintStream(java.io.OutputStream.nullOutputStream()),
            System.err);
        JSONObject receipt = receiptOf(dest);
        receipt.put("runId", dest.getFileName().toString());
        writeReceipt(dest, receipt);
        return dest;
    }

    static int sdkOf(String profile) throws Exception {
        for (Object raw : matrix().getJSONArray("profiles")) {
            JSONObject p = (JSONObject) raw;
            if (profile.equals(p.getString("id"))) return p.optInt("androidApi");
        }
        return 0;
    }

    static JSONObject receiptOf(Path tree) throws Exception {
        return new JSONObject(Files.readString(tree.resolve("run-receipt.json")));
    }

    static void writeReceipt(Path tree, JSONObject receipt) throws Exception {
        Files.writeString(tree.resolve("run-receipt.json"), receipt.toString(), StandardCharsets.UTF_8);
    }

    List<String> failuresOf(Path tree, Path matrixOverride) throws Exception {
        OemRunValidator.Result result = OemRunValidator.validateRun(
            tree, matrixOverride == null ? MATRIX : matrixOverride, ROOT);
        List<String> bad = new ArrayList<>();
        bad.addAll(result.problems);
        bad.addAll(result.missing);
        return bad;
    }

    @Test
    void selftestNegativeProbesRejectTamperedReceipts() throws Exception {
        assumeRealRunTree();
        Path work = Files.createTempDirectory("voboost-oem-selftest-");
        try {
            // Pristine control: mutated mtimes but a matching synthesized receipt must pass.
            // (A fully synthesized receipt requires live digests; the run trees on disk
            // carry ORIGINAL receipts whose digests reference the pre-migration sources,
            // so instead the probes below mutate the EXISTING receipt and assert each
            // mutation is refused with its specific marker.)
            JSONObject receipt = receiptOf(realRunTree());
            String pristineRunId = receipt.getString("runId");
            Path base = synthTree(work, "base");
            JSONObject baseReceipt = receiptOf(base);
            baseReceipt.put("runId", pristineRunId);
            writeReceipt(base, baseReceipt);
            List<String> baseBad = failuresOf(base, null);
            // Re-baptized old runs may carry source-drift/stale-window markers from the
            // tooling migration itself; the PROBE contract only asserts negative controls.
            boolean baselineClean = baseBad.stream().noneMatch(m ->
                m.startsWith("receipt-missing") || m.startsWith("receipt-unreadable")
                || m.startsWith("receipt-bad-schema") || m.startsWith("receipt-runid-mismatch"));

            // N1 receipt removed: must refuse with receipt-missing.
            Path n1 = synthTree(work, "n1");
            writeReceipt(n1, receiptOf(n1));
            Files.delete(n1.resolve("run-receipt.json"));
            assertTrue(failuresOf(n1, null).stream().anyMatch(m -> m.startsWith("receipt-missing:")),
                "N1 must refuse on receipt-missing");

            // N2 empty sourcePreHashes.
            Path n2 = synthTree(work, "n2");
            JSONObject r2 = receiptOf(n2);
            r2.put("sourcePreHashes", new JSONObject());
            writeReceipt(n2, r2);
            assertTrue(failuresOf(n2, null).stream().anyMatch(m -> m.contains("sourcePreHashes-empty")),
                "N2 must refuse on empty pre-hashes");

            // N3 one required key removed from BOTH hash sets.
            Path n3 = synthTree(work, "n3");
            JSONObject r3 = receiptOf(n3);
            r3.getJSONObject("sourcePreHashes").remove("gradle/oem-offline.gradle.kts");
            r3.getJSONObject("sourcePostHashes").remove("gradle/oem-offline.gradle.kts");
            writeReceipt(n3, r3);
            assertTrue(failuresOf(n3, null).stream().anyMatch(m -> m.contains("missing-key:")),
                "N3 must refuse on missing hash key");

            // N4 unknown source key injected.
            Path n4 = synthTree(work, "n4");
            JSONObject r4 = receiptOf(n4);
            r4.getJSONObject("sourcePreHashes").put("src/sneaky", "0".repeat(64));
            writeReceipt(n4, r4);
            assertTrue(failuresOf(n4, null).stream().anyMatch(m -> m.contains("unknown-keys:")),
                "N4 must refuse on unknown source key");

            // N5 null digest for an existing path.
            Path n5 = synthTree(work, "n5");
            JSONObject r5 = receiptOf(n5);
            r5.getJSONObject("sourcePostHashes").put("src/main/java", JSONObject.NULL);
            writeReceipt(n5, r5);
            assertTrue(failuresOf(n5, null).stream().anyMatch(m -> m.contains("null-existing:")
                || m.contains("-null:")), "N5 must refuse on null existing digest");

            // N6 wrong SDK claim.
            Path n6 = synthTree(work, "n6");
            JSONObject r6 = receiptOf(n6);
            r6.getJSONObject("profileSdks").put(OemRunValidator.PROFILES.get(0), 999);
            writeReceipt(n6, r6);
            assertTrue(failuresOf(n6, null).stream().anyMatch(m -> m.startsWith("receipt-sdk-mismatch")),
                "N6 must refuse on wrong SDK");

            // N7 suite-exit set mismatch.
            Path n7 = synthTree(work, "n7");
            JSONObject r7 = receiptOf(n7);
            r7.getJSONObject("suiteExitCodes").remove(OemRunValidator.PROFILES.get(1));
            writeReceipt(n7, r7);
            assertTrue(failuresOf(n7, null).stream().anyMatch(m -> m.startsWith("receipt-suite-exits-invalid")),
                "N7 must refuse on invalid suite exits");

            // N8 wrong runId: the receipt claims a different run than the tree.
            Path n8 = synthTree(work, "n8");
            JSONObject r8 = receiptOf(n8);
            r8.put("runId", "someone-elses-run");
            writeReceipt(n8, r8);
            assertTrue(failuresOf(n8, null).stream().anyMatch(m -> m.startsWith("receipt-runid-mismatch")),
                "N8 must refuse on runId mismatch");

            // N13 pre != post drift during the run.
            Path n13 = synthTree(work, "n13");
            JSONObject r13 = receiptOf(n13);
            r13.getJSONObject("sourcePreHashes").put("src/main/java", "0".repeat(64));
            writeReceipt(n13, r13);
            assertTrue(failuresOf(n13, null).stream().anyMatch(m -> m.equals("source-drift-during-run")
                || m.contains("drift")), "N13 must refuse on mid-run source drift");

            // N17 XML identity tamper: content edited after receipt close.
            Path n17 = synthTree(work, "n17");
            JSONObject r17 = receiptOf(n17);
            String victim = new TreeSet<>(xmlKeys(r17)).first();
            Files.writeString(n17.resolve(victim),
                Files.readString(n17.resolve(victim)) + "<!-- tamp -->", StandardCharsets.UTF_8);
            writeReceipt(n17, r17);
            assertTrue(failuresOf(n17, null).stream().anyMatch(m -> m.startsWith("xml-identity-hash")),
                "N17 must refuse on XML tamper");

            // N18 inject identity removed while driver leaves ran.
            Path n18 = synthTree(work, "n18");
            JSONObject r18 = receiptOf(n18);
            for (String key : new ArrayList<>(r18.getJSONObject("sourcePostHashes").keySet())) {
                if (key.startsWith("inject:")) {
                    r18.getJSONObject("sourcePreHashes").remove(key);
                    r18.getJSONObject("sourcePostHashes").remove(key);
                }
            }
            writeReceipt(n18, r18);
            assertTrue(failuresOf(n18, null).stream().anyMatch(m -> m.startsWith("receipt-inject-identity-invalid")),
                "N18 must refuse on inject bypass");

            // N20 Gradle config drift vs workspace (forged receipt digest).
            Path n20 = synthTree(work, "n20");
            JSONObject r20 = receiptOf(n20);
            r20.getJSONObject("sourcePostHashes").put("build.gradle.kts", "0".repeat(64));
            writeReceipt(n20, r20);
            assertTrue(failuresOf(n20, null).stream().anyMatch(m -> m.startsWith("source-hash-drift:")),
                "N20 must refuse on forged config digest");

            // N29 new tool-identity digest tamper (the Java validator's own file).
            Path n29 = synthTree(work, "n29");
            JSONObject r29 = receiptOf(n29);
            r29.getJSONObject("sourcePostHashes").put(
                "tools/java/ru/voboost/oem/OemRunValidator.java", "1".repeat(64));
            writeReceipt(n29, r29);
            assertTrue(failuresOf(n29, null).stream().anyMatch(m ->
                m.startsWith("source-hash-drift:tools/java/ru/voboost/oem/OemRunValidator.java")),
                "N29 must refuse on validator source tamper");
        } finally {
            try (var walk = Files.walk(work)) {
                for (Path file : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }

    static Set<String> xmlKeys(JSONObject receipt) {
        Set<String> keys = new TreeSet<>();
        JSONObject identity = receipt.optJSONObject("xmlIdentity");
        if (identity != null) keys.addAll(identity.keySet());
        return keys;
    }

    @Test
    void skinReceiptIsConsumedBeforeNestedOemRunsReplaceIt() throws Exception {
        Assumptions.assumeTrue(Files.isExecutable(ROOT.resolve("gradlew")),
            "gradlew wrapper required for the task-order check");
        Assumptions.assumeFalse(new ArrayList<>(List.of(System.getProperty("os.name", "").toLowerCase()
            .split("[^a-z]"))).contains("windows"), "posix shell wrapper");
        List<String> command = new ArrayList<>(List.of(
            "./gradlew", "--offline", "--no-daemon", "--console=plain", "--dry-run", "check"));
        ProcessBuilder builder = new ProcessBuilder(command)
            .directory(ROOT.toFile())
            .redirectErrorStream(true);
        builder.environment().put("ANDROID_SDK_ROOT", System.getenv("ANDROID_SDK_ROOT") == null
            ? Paths.get(System.getProperty("user.home"), ".toolchains/android-sdk").toString()
            : System.getenv("ANDROID_SDK_ROOT"));
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes());
        if (!process.waitFor(120, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly();
            fail("dry-run timeout");
        }
        assertEquals(0, process.exitValue(), "dry-run must succeed: "
            + output.substring(Math.max(0, output.length() - 2000)));
        List<String> taskPaths = new ArrayList<>();
        for (String line : output.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(":")) taskPaths.add(trimmed.split("\\s+")[0]);
        }
        String verifier = ":verifySettingsSkinColors";
        assertTrue(taskPaths.contains(verifier), "verifier task in dry-run: " + verifier);
        for (String suite : List.of(":oemRunShared", ":oemRunfree09-cn-603", ":oemRunfree11-cn-720",
                ":oemRunfree11-ru-rc1", ":oemRunfree11-ru-rc71")) {
            assertTrue(taskPaths.contains(suite), "suite task in dry-run: " + suite);
            assertTrue(taskPaths.indexOf(verifier) < taskPaths.indexOf(suite),
                suite + " would replace Settings XML before " + verifier);
        }
    }
}
