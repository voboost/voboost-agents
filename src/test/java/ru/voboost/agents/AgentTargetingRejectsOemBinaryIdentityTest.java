package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** Prevents OEM binary identity from becoming an agent applicability or targeting allowlist. */
class AgentTargetingRejectsOemBinaryIdentityTest {
    private static final Set<String> INTEGRITY_AND_CACHE_SHA_FILES =
            new HashSet<String>(
                    Arrays.asList(
                            "AgentPlan.java",
                            "AgentClusterState.java",
                            "AgentPlanUpdate.java",
                            "AgentContractCatalog.java",
                            "AgentContractSelector.java",
                            "AgentEntry.java",
                            "AgentRuntimeController.java",
                            "AgentStatusDocument.java",
                            "AgentBinaryPatchPlan.java",
                            "AgentCacheQuiesceRequest.java",
                            "AgentLauncherPageRequest.java",
                            "launcher/apps/LauncherAppsIconCache.java",
                            "launcher/apps/LauncherApplicationsInventory.java",
                            "launcher/apps/LauncherAppsIdentity.java",
                            "launcher/apps/LauncherAppsIconRenderPlan.java",
                            "font/cyrillic/FontCyrillicAssetFix.java",
                            "font/cyrillic/FontCyrillicPaintObserver.java",
                            "font/cyrillic/FontCyrillicSemiboldFix.java",
                            "font/cyrillic/FontCyrillicRegularFix.java"));
    private static final Pattern FIXED_SHA256 = Pattern.compile("\\b[0-9a-f]{64}\\b");

    @Test
    void metadataAndProducerContainNoOemBinaryIdentityAuthority() throws Exception {
        Path sourceRoot = sourceRoot();
        assertFalse(
                Files.exists(sourceRoot.resolve("AgentTargetIdentities.json")),
                "OEM target identity authority must not be checked in");

        try (java.util.stream.Stream<Path> files = Files.walk(sourceRoot)) {
            java.util.Iterator<Path> iterator = files.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (!path.getFileName().toString().endsWith(".json")) continue;
                String source = read(path);
                assertNoOemBinarySelector(path, source);
                assertFalse(
                        FIXED_SHA256.matcher(source.toLowerCase(Locale.ROOT)).find(),
                        "fixed binary SHA-256 is forbidden in agent JSON inputs: " + path);
                if (path.getFileName().toString().endsWith("Agent.json")) {
                    assertFalse(
                            new JSONObject(source).has("package"),
                            "agent metadata must not carry separate package authority: " + path);
                }
            }
        }

        Path producer = repositoryRoot().resolve("build.gradle.kts");
        String build = read(producer);
        assertNoOemBinarySelector(producer, build);
        assertFalse(
                build.contains("\"package\" to process"),
                "producer must not derive a package identity from a process name");
    }

    @Test
    void runtimeApplicabilityUsesContractsInsteadOfApkIdentity() throws Exception {
        Path root = sourceRoot();
        Set<String> shaFiles = new HashSet<String>();
        Set<String> fixedDigests = new HashSet<String>();
        try (java.util.stream.Stream<Path> files = Files.walk(root)) {
            java.util.Iterator<Path> iterator = files.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (!path.toString().endsWith(".java")) continue;
                String source = read(path);
                String text = source.toLowerCase(Locale.ROOT);
                String relative = root.relativize(path).toString().replace('\\', '/');
                assertNoRuntimeBinaryIdentity(relative, source);
                Matcher matcher = FIXED_SHA256.matcher(text);
                while (matcher.find()) {
                    assertTrue(
                            Arrays.asList(
                                            "font/cyrillic/FontCyrillicPatchPlan.java",
                                            "font/cyrillic/FontCyrillicRegularFix.java")
                                    .contains(relative),
                            "only exact verified font patch owners may embed a fixed binary"
                                    + " SHA-256: "
                                    + relative);
                    fixedDigests.add(matcher.group());
                }
                if (hasUnownedSha(relative, source)) {
                    shaFiles.add(relative);
                }
            }
        }

        assertEquals(
                INTEGRITY_AND_CACHE_SHA_FILES,
                shaFiles,
                "SHA terminology must stay inside the exact integrity and derivative-cache owners");
        assertEquals(
                new HashSet<String>(
                        Arrays.asList(
                                "305f942097a1b65d1dca1c357c0197acf62346eea83e2fbe95cc55f62821f000",
                                "e8e460cdb59f41367d7c345aa1004f7d65c14c27685e60da5646a1385e846777",
                                "b90b145194f1206b3d515e05d2bc2f27f2411aa0b6897f61755d7b812fe083c1",
                                "4f03e27101265730adf4634746350eb44aef725e8d8601a48a366a03cf8b6bd0")),
                fixedDigests,
                "the semibold and regular patches retain only their exact input and output"
                        + " digests");
        String fontPlan = read(root.resolve("font/cyrillic/FontCyrillicPatchPlan.java"));
        assertTrue(
                fontPlan.indexOf("1_644_272") >= 0
                        && fontPlan.indexOf("1_644_272") != fontPlan.lastIndexOf("1_644_272"),
                "the semibold patch must retain exact input and output byte-size boundaries");
    }

    @Test
    void certificatePinsDoNotAuthorizeOtherBinaryDigests() throws Exception {
        String owner = "AgentPwTransportMain.java";
        String source = read(sourceRoot().resolve(owner));
        assertFalse(hasUnownedSha(owner, source));
        assertTrue(hasUnownedSha("AgentContractSelector.java", source));
        for (String input : Arrays.asList("apkBytes", "Files.readAllBytes(apk)")) {
            String digest = "MessageDigest.getInstance(\"SHA-256\").digest(" + input + ");";
            assertTrue(hasUnownedSha(owner, source + digest));
            assertTrue(hasUnownedSha(owner, source.replace("stored.getEncoded()", input)));
            assertTrue(
                    hasUnownedSha(
                            owner,
                            source.replaceAll("\\s+", "")
                                    .replace("digest(encoded)", "digest(" + input + ")")));
            assertTrue(
                    hasUnownedSha(
                            owner,
                            source.replaceAll("\\s+", "")
                                    .replace(
                                            "digest(chain[0].getEncoded())",
                                            "digest(" + input + ")")));
        }
    }

    @Test
    void certificatePinOwnerStillRejectsOemBinaryRouting() throws Exception {
        String owner = "AgentPwTransportMain.java";
        String source = read(sourceRoot().resolve(owner));
        assertNoRuntimeBinaryIdentity(owner, source);
        for (String routing :
                Arrays.asList(
                        "if (application.sourceDir.equals(expectedApk)) selectAgent();",
                        "if (info.getLongVersionCode() == 42) selectAgent();",
                        "if (info.versionName.equals(expectedVersion)) selectAgent();",
                        "getPackageArchiveInfo(expectedApk, 0);")) {
            assertBinaryRoutingRejected(owner, source + routing);
        }
    }

    private static boolean hasUnownedSha(String relative, String source) {
        String text = source.replaceAll("\\s+", "");
        if (relative.equals("AgentPwTransportMain.java")) {
            // Only the two paired X509 certificate inputs are excluded, never their owner.
            text =
                    text.replace(
                                    "byte[]encoded=stored.getEncoded();if(!MessageDigest.isEqual("
                                        + "MessageDigest.getInstance(\"SHA-256\").digest(encoded),clientPin))",
                                    "")
                            .replace(
                                    "MessageDigest.getInstance(\"SHA-256\").digest(chain[0].getEncoded())",
                                    "");
        }
        text = text.toLowerCase(Locale.ROOT);
        return text.contains("sha256") || text.contains("sha-256");
    }

    @Test
    void launcherPageRequestIntegrityOwnerStillRejectsOemBinaryRouting() throws Exception {
        String owner = "AgentLauncherPageRequest.java";
        String source = read(sourceRoot().resolve(owner));
        assertTrue(source.contains("catalogSha256.equals(catalog)"));
        assertTrue(source.contains("generationId.equals(generation)"));
        assertTrue(source.contains("documentGeneration == document"));
        assertNoRuntimeBinaryIdentity(owner, source);
        for (String routing :
                Arrays.asList(
                        "if (application.sourceDir.equals(expectedApk)) selectAgent();",
                        "if (info.getLongVersionCode() == 42) selectAgent();",
                        "if (info.versionName.equals(expectedVersion)) selectAgent();",
                        "getPackageArchiveInfo(expectedApk, 0);")) {
            assertBinaryRoutingRejected(owner, source + routing);
        }
    }

    private static final String USER_ICON_CACHE_KEY =
            "String identity =\n"
                + "                            LauncherAppsIconCache.key(\n"
                + "                                    descriptor.packageName(),\n"
                + "                                    descriptor.componentName(),\n"
                + "                                    Long.toString(info.getLongVersionCode()),\n"
                + "                                    Long.toString(info.lastUpdateTime),\n"
                + "                                    \"activity-source-v2\",\n"
                + "                                    iconOwner,\n"
                + "                                    Integer.toString(iconResource),\n"
                + "                                    sourceIdentity(application));\n";

    private static final String USER_ICON_SOURCE_IDENTITY =
            "private static String sourceIdentity(ApplicationInfo application) {\n"
                + "        if (application.sourceDir == null)\n"
                + "            throw new IllegalArgumentException(\"icon-source-apk-required\");\n"
                + "        StringBuilder result = new StringBuilder();\n"
                + "        java.util.List<String> paths = new java.util.ArrayList<>();\n"
                + "        paths.add(application.sourceDir);\n"
                + "        if (application.splitSourceDirs != null)\n"
                + "            java.util.Collections.addAll(paths, application.splitSourceDirs);\n"
                + "        for (String path : paths) {\n"
                + "            java.io.File file = new java.io.File(path);\n"
                + "            result.append(path.length())\n"
                + "                    .append(':')\n"
                + "                    .append(path)\n"
                + "                    .append(':')\n"
                + "                    .append(file.length())\n"
                + "                    .append(':')\n"
                + "                    .append(file.lastModified())\n"
                + "                    .append(';');\n"
                + "        }\n"
                + "        return result.toString();\n"
                + "    }\n";

    @Test
    void userIconCacheMetadataDoesNotAuthorizeBinaryRoutingEvenInsideItsOwner() {
        String owner = "launcher/apps/LauncherAppsIconCatalog.java";
        String cacheMetadata = USER_ICON_CACHE_KEY + USER_ICON_SOURCE_IDENTITY;
        assertNoRuntimeBinaryIdentity(owner, cacheMetadata);
        assertBinaryRoutingRejected("AgentContractSelector.java", cacheMetadata);
        for (String routing :
                Arrays.asList(
                        "if (application.sourceDir.equals(expectedApk)) selectAgent();",
                        "if (info.getLongVersionCode() == 42) selectAgent();",
                        "if (info.versionName.equals(expectedVersion)) selectAgent();",
                        "getPackageArchiveInfo(expectedApk, 0);")) {
            assertBinaryRoutingRejected(owner, cacheMetadata + routing);
        }
        assertBinaryRoutingRejected(
                owner,
                USER_ICON_CACHE_KEY.replace(
                                "sourceIdentity(application)", "selectAgent(application.sourceDir)")
                        + USER_ICON_SOURCE_IDENTITY);
    }

    private static final String THEME_ICON_CACHE_KEY =
            "return LauncherAppsIconCache.key(theme, context.getPackageName(),"
                + " Long.toString(info.getLongVersionCode()), Long.toString(info.lastUpdateTime));";

    @Test
    void themeIconCacheVersionDoesNotAuthorizeRuntimeBinaryRouting() {
        String owner = "launcher/apps/LauncherAppsRuntime.java";
        assertNoRuntimeBinaryIdentity(owner, THEME_ICON_CACHE_KEY);
        assertBinaryRoutingRejected("AgentContractSelector.java", THEME_ICON_CACHE_KEY);
        assertBinaryRoutingRejected(
                owner,
                THEME_ICON_CACHE_KEY + "if (info.getLongVersionCode() == 42) selectAgent();");
        assertBinaryRoutingRejected(
                owner,
                THEME_ICON_CACHE_KEY
                        + "if (application.sourceDir.equals(expectedApk)) selectAgent();");
        assertBinaryRoutingRejected(
                owner, THEME_ICON_CACHE_KEY.replace("LauncherAppsIconCache.key", "selectAgent"));
    }

    private static void assertBinaryRoutingRejected(final String owner, final String source) {
        assertThrows(
                AssertionError.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        assertNoRuntimeBinaryIdentity(owner, source);
                    }
                });
    }

    private static void assertNoRuntimeBinaryIdentity(String relative, String source) {
        String text = source.replaceAll("\\s+", "");
        if (relative.equals("launcher/apps/LauncherAppsIconCatalog.java")) {
            // Only these exact metadata-to-cache-key flows are permitted, never the whole owner.
            text =
                    text.replace(USER_ICON_CACHE_KEY.replaceAll("\\s+", ""), "")
                            .replace(USER_ICON_SOURCE_IDENTITY.replaceAll("\\s+", ""), "");
        }
        if (relative.equals("launcher/apps/LauncherAppsRuntime.java")) {
            text = text.replace(THEME_ICON_CACHE_KEY.replaceAll("\\s+", ""), "");
        }
        text = text.toLowerCase(Locale.ROOT);
        assertTrue(
                !text.contains("sourcedir")
                        && !text.contains("versionname")
                        && !text.contains("versioncode")
                        && !text.contains("getpackagearchiveinfo"),
                "OEM APK identity is forbidden in runtime applicability code: " + relative);
    }

    private static void assertNoOemBinarySelector(Path path, String source) {
        String text = source.toLowerCase(Locale.ROOT);
        for (String forbidden :
                Arrays.asList(
                        "agenttargetidentities",
                        "baseapkpaths",
                        "signercertificate",
                        "apksha256",
                        "apk_sha256",
                        "apk-sha256",
                        "apk_path",
                        "apkpath",
                        "file_stamp",
                        "filestamp",
                        "certificate_sha256",
                        "expect_package",
                        "expected_package",
                        "target_package",
                        "\"/system/",
                        "\"/vendor/")) {
            assertFalse(text.contains(forbidden), "OEM binary selector " + forbidden + ": " + path);
        }
    }

    private static Path sourceRoot() {
        Path root = Paths.get("src/main/java/ru/voboost/agents");
        return Files.isDirectory(root) ? root : Paths.get("agents").resolve(root);
    }

    private static Path repositoryRoot() {
        return Paths.get("");
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
