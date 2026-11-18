package ru.voboost.agents;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import org.json.JSONObject;
import org.junit.Test;

import ru.voboost.oem.OemFixtureVerifier;

/** Structural fixture controls: valid slices, corruption, declared adaptations and production closure. */
public final class HookOemFixturesTest {
    private static final Path REPO = locateRepo();

    private static Path locateRepo() {
        for (Path directory = Paths.get("").toAbsolutePath();
                directory != null;
                directory = directory.getParent()) {
            if (Files.isDirectory(directory.resolve("stubs/fixtures"))
                    && Files.isRegularFile(
                            directory.resolve("tools/java/ru/voboost/oem/OemFixtureVerifier.java")))
                return directory;
        }
        throw new IllegalStateException("repo-root-not-found");
    }

    @Test
    public void fix01PristineFixturesVerify() throws Exception {
        assertEquals(
                Collections.emptyList(), OemFixtureVerifier.verify(REPO, Collections.emptyMap()));
    }

    @Test
    public void fix01CorruptedSliceFailsVerify() throws Exception {
        String path = outputPath("free09-cn-603");
        byte[] corrupted = Files.readAllBytes(REPO.resolve(path));
        corrupted[0] ^= 0x20;
        List<String> failures =
                OemFixtureVerifier.verify(REPO, Collections.singletonMap(path, corrupted));
        assertTrue(
                failures.toString(),
                failures.stream().anyMatch(failure -> failure.startsWith("JAVA " + path)));
    }

    @Test
    public void fix01MissingDeclaredMemberFailsVerify() throws Exception {
        String path = outputPath("free09-cn-603");
        byte[] corrupted =
                new String(Files.readAllBytes(REPO.resolve(path)), StandardCharsets.UTF_8)
                        .replace("performMenuOpen", "undeclaredMenuOpen")
                        .getBytes(StandardCharsets.UTF_8);
        List<String> failures =
                OemFixtureVerifier.verify(REPO, Collections.singletonMap(path, corrupted));
        assertTrue(failures.toString(), failures.contains("MEMBER free09-cn-603: performMenuOpen"));
    }

    @Test
    public void fix01FieldCannotReplaceCriticalMethod() throws Exception {
        assertMissingMember(
                addMember(
                        source().replace("performMenuOpen", "undeclaredMenuOpen"),
                        "int performMenuOpen;"),
                "performMenuOpen");
    }

    @Test
    public void fix01MethodCannotReplaceCriticalField() throws Exception {
        assertMissingMember(
                addMember(
                        source().replace("radioGroup", "undeclaredRadioGroup"),
                        "void radioGroup() {}"),
                "radioGroup");
    }

    @Test
    public void fix01NestedClassCannotSupplyCriticalMethod() throws Exception {
        assertMissingMember(
                addMember(
                        source().replace("performMenuOpen", "undeclaredMenuOpen"),
                        "class Nested { void performMenuOpen(int value) {} }"),
                "performMenuOpen");
    }

    @Test
    public void fix01LocalClassCannotSupplyCriticalMethod() throws Exception {
        assertMissingMember(
                addMember(
                        source().replace("performMenuOpen", "undeclaredMenuOpen"),
                        "void localOwner() { class Local { void performMenuOpen(int value) {} } }"),
                "performMenuOpen");
    }

    @Test
    public void fix01LocalVariableCannotSupplyCriticalField() throws Exception {
        assertMissingMember(
                addMember(
                        source().replace("radioGroup", "undeclaredRadioGroup"),
                        "void localOwner() { Object radioGroup = null; }"),
                "radioGroup");
    }

    @Test
    public void fix01WrongClassCannotSupplyCriticalMembers() throws Exception {
        assertMissingMember(
                source().replace("public class MainActivity", "public class WrongActivity"),
                "performMenuOpen");
    }

    @Test
    public void fix01InterfaceCannotSupplyCriticalMembers() throws Exception {
        assertMissingMember(
                "package com.qinggan.app.setting.activity;\n"
                        + "public interface MainActivity {\n"
                        + "String[] MAIN_NAV_IDS = {}; List<RadioButton> MAIN_BTNS = null;\n"
                        + "QGRadioGroup radioGroup = null;\n"
                        + "default void performMenuOpen(int value) {}\n"
                        + "default void changeOrCreateFragment(String value) {}\n"
                        + "default Fragment createFragmentByTag(String value) { return null; }\n"
                        + "default void updateTheme() {}\n"
                        + "default void onWindowFocusChanged(boolean value) {}\n}",
                "performMenuOpen");
    }

    @Test
    public void fix01WrongPackageCannotSupplyCriticalMembers() throws Exception {
        assertMissingMember(
                source().replace(
                                "package com.qinggan.app.setting.activity;",
                                "package wrong.owner;"),
                "performMenuOpen");
    }

    @Test
    public void fix01MethodWithoutBodyCannotSupplyCriticalMethod() throws Exception {
        assertMissingMember(
                addMember(
                        source().replace("performMenuOpen", "undeclaredMenuOpen"),
                        "abstract void performMenuOpen(int value);"),
                "performMenuOpen");
    }

    @Test
    public void fix01WrongParameterTypeCannotSupplyCriticalMethod() throws Exception {
        assertMissingMember(
                source().replace("performMenuOpen(int i)", "performMenuOpen(String i)"),
                "performMenuOpen");
    }

    @Test
    public void fix01WrongReturnTypeCannotSupplyCriticalMethod() throws Exception {
        assertMissingMember(
                source().replace("Fragment createFragmentByTag", "Object createFragmentByTag"),
                "createFragmentByTag");
    }

    @Test
    public void fix01WrongFieldTypeCannotSupplyCriticalField() throws Exception {
        assertMissingMember(
                source().replace("QGRadioGroup radioGroup;", "Object radioGroup;"), "radioGroup");
    }

    private static String source() throws Exception {
        return new String(
                Files.readAllBytes(REPO.resolve(outputPath("free09-cn-603"))),
                StandardCharsets.UTF_8);
    }

    private static String addMember(String source, String member) {
        return source.replace(
                "public class MainActivity extends FragmentActivity {",
                "public class MainActivity extends FragmentActivity {\n" + member);
    }

    private static void assertMissingMember(String source, String member) throws Exception {
        String path = outputPath("free09-cn-603");
        List<String> failures =
                OemFixtureVerifier.verify(
                        REPO,
                        Collections.singletonMap(path, source.getBytes(StandardCharsets.UTF_8)));
        assertFalse(
                failures.toString(),
                failures.stream().anyMatch(failure -> failure.startsWith("JAVA " + path)));
        assertTrue(failures.toString(), failures.contains("MEMBER free09-cn-603: " + member));
    }

    @Test
    public void fix01EmptyImportInventoryFailsVerify() throws Exception {
        String path = "stubs/fixtures/free09-cn-603/setting-manifest.json";
        JSONObject manifest =
                new JSONObject(
                        new String(Files.readAllBytes(REPO.resolve(path)), StandardCharsets.UTF_8));
        manifest.put("imports", new org.json.JSONArray());
        List<String> failures =
                OemFixtureVerifier.verify(
                        REPO,
                        Collections.singletonMap(
                                path, manifest.toString().getBytes(StandardCharsets.UTF_8)));
        assertFalse("empty imports hid the entire fixture: " + failures, failures.isEmpty());
    }

    @Test
    public void fix01EmptyMemberInventoryCannotHideAMissingCriticalMethod() throws Exception {
        String path = "stubs/fixtures/free09-cn-603/setting-manifest.json";
        JSONObject manifest =
                new JSONObject(
                        new String(Files.readAllBytes(REPO.resolve(path)), StandardCharsets.UTF_8));
        JSONObject imported = manifest.getJSONArray("imports").getJSONObject(0);
        imported.put("selectedMembers", new org.json.JSONArray());
        String source = imported.getString("outputPath");
        Map<String, byte[]> overrides = new HashMap<>();
        overrides.put(path, manifest.toString().getBytes(StandardCharsets.UTF_8));
        overrides.put(
                source,
                new String(Files.readAllBytes(REPO.resolve(source)), StandardCharsets.UTF_8)
                        .replace("performMenuOpen", "undeclaredMenuOpen")
                        .getBytes(StandardCharsets.UTF_8));
        List<String> failures = OemFixtureVerifier.verify(REPO, overrides);
        assertFalse(
                "empty selectedMembers hid a missing critical method: " + failures,
                failures.isEmpty());
    }

    @Test
    public void fix01OutputRolesCannotHideACorruptedJavaSlice() throws Exception {
        String path = "stubs/fixtures/free09-cn-603/setting-manifest.json";
        JSONObject manifest =
                new JSONObject(
                        new String(Files.readAllBytes(REPO.resolve(path)), StandardCharsets.UTF_8));
        JSONObject imported = manifest.getJSONArray("imports").getJSONObject(0);
        String javaPath = imported.getString("outputPath");
        imported.put("outputPath", imported.getString("resourceOutputPath"));
        Map<String, byte[]> overrides = new HashMap<>();
        overrides.put(path, manifest.toString().getBytes(StandardCharsets.UTF_8));
        overrides.put(javaPath, "not Java".getBytes(StandardCharsets.UTF_8));
        List<String> failures = OemFixtureVerifier.verify(REPO, overrides);
        assertTrue(
                "redirected metadata hid corrupt Java: " + failures,
                failures.stream().anyMatch(failure -> failure.startsWith("JAVA " + javaPath)));
    }

    @Test
    public void fix03UndeclaredAdaptationFailsVerify() throws Exception {
        String path = "stubs/fixtures/free11-cn-720/setting-manifest.json";
        JSONObject manifest =
                new JSONObject(
                        new String(Files.readAllBytes(REPO.resolve(path)), StandardCharsets.UTF_8));
        manifest.getJSONArray("imports")
                .getJSONObject(0)
                .getJSONArray("transformations")
                .put("undeclared-silent-rewrite");
        List<String> failures =
                OemFixtureVerifier.verify(
                        REPO,
                        Collections.singletonMap(
                                path, manifest.toString().getBytes(StandardCharsets.UTF_8)));
        assertTrue(
                failures.toString(),
                failures.contains("UNDECLARED free11-cn-720: undeclared-silent-rewrite"));
    }

    private static String outputPath(String profile) throws Exception {
        return new JSONObject(
                        new String(
                                Files.readAllBytes(
                                        REPO.resolve(
                                                "stubs/fixtures/"
                                                        + profile
                                                        + "/setting-manifest.json")),
                                StandardCharsets.UTF_8))
                .getJSONArray("imports")
                .getJSONObject(0)
                .getString("outputPath");
    }

    @Test
    public void fix04FixtureClassesAbsentFromProductionClosure() throws Exception {
        Set<String> forbidden =
                Set.of(
                        "HookOemBoundary.java",
                        "OemHookAdapter.java",
                        "AgentFixtureContexts.java",
                        "BoldRadioButton.java",
                        "QGRadioGroup.java");
        try (var paths = Files.walk(REPO.resolve("src/main/java"))) {
            assertTrue(
                    "fixture classes leaked into production",
                    paths.noneMatch(path -> forbidden.contains(path.getFileName().toString())));
        }
        for (String profile :
                List.of("free09-cn-603", "free11-cn-720", "free11-ru-rc71", "free11-ru-rc1")) {
            try (var paths =
                    Files.walk(REPO.resolve("stubs/settings-oem/src/" + profile + "/java"))) {
                assertTrue(
                        "production class in fixture tree: " + profile,
                        paths.noneMatch(
                                path -> path.getFileName().toString().equals("AgentEntry.java")));
            }
        }
    }
}
