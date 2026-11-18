package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

final class AgentOpenSpecGateSelectorsTest {
    private static final Pattern GATE = Pattern.compile("^# Gate: (.+)$", Pattern.MULTILINE);
    private static final Pattern JUNIT =
            Pattern.compile("^\\./gradlew :test --tests '([A-Za-z0-9_$.]+)\\.([A-Za-z0-9_$]+)'$");
    private static final Pattern TASK = Pattern.compile("^\\./gradlew ([A-Za-z][A-Za-z0-9]*)$");
    private static final Set<String> SUPPORTED_TASKS =
            new LinkedHashSet<>(
                    java.util.Arrays.asList(
                            "signAgents",
                            "verifyAgentEntryAbiDigest",
                            "verifyOemUiSemantics",
                            "verifyProductionDexOwnership",
                            "verifyReleaseCoverage",
                            "verifyRepositoryLayout",
                            "verifyStartupPriorityMetadata",
                            "verifyForcedEvStartupReadiness",
                            "verifyForcedEvModeCycles",
                            "verifyForcedEvResetPersistence",
                            "verifyForcedEvExplicitOff",
                            "verifyForcedEvOutage",
                            "verifyForcedEvIntentOrdering",
                            "verifyForcedEvOemInput",
                            "verifyForcedEvDrawerInput",
                            "verifyForcedEvDurableOff",
                            "verifyForcedEvFreshInput",
                            "verifyForcedEvInputFailure",
                            "verifyForcedEvOwnedOff",
                            "verifyForcedEvSettingsOff",
                            "verifyForcedEvInputSelection",
                            "verifyForcedEvUnknownHost",
                            "verifyProcessRestart",
                            "verifySettingsRestartSelection",
                            "verifyDialogTimeout",
                            "verifyDialogInterruption",
                            "verifyDialogTerminal",
                            "verifyTboxGesture",
                            "verifyDaemonSocketLifecycle",
                            "verifyLauncherApplicationReadiness",
                            "verifyLauncherUserApps",
                            "verifyLauncherOrderPersistence",
                            "verifyLauncherIconRendering",
                            "verifyLauncherIconPrewarm",
                            "verifyLauncherIconCache",
                            "verifyLauncherDynamicIcons",
                            "testLauncherAppsActivityIcons",
                            "verifyLauncherStockBindProvenance",
                            "verifyLauncherBindingOwnership",
                            "verifyTabRadioReplacement",
                            "verifyRussianDeleteStyle",
                            "verifySettingsPanelGeometry",
                            "verifySettingsQueuedRefresh",
                            "verifySystemLanguage",
                            "verifySettingsRadioAnimation",
                            "verifySettingsLayoutEvidence",
                            "verifySettingsSkinColors",
                            "verifyAgentBundleManifestContract",
                            "testNativeFontParity",
                            "testNativeFontRejection",
                            "testNativeFontSha256",
                            "testNativeFontLifecycle",
                            "testNativeRuntimeLifecycle"));

    @Test
    void everyDeclaredSelectorResolves() throws Exception {
        Set<String> commands = new LinkedHashSet<>();
        collect(Paths.get("openspec/specs"), commands);
        List<String> missing = unresolved(commands);
        assertTrue(!commands.isEmpty(), "OpenSpec must declare executable Gate commands");
        assertTrue(
                missing.isEmpty(),
                "OpenSpec Gate commands do not resolve (" + missing.size() + "): " + missing);
    }

    @Test
    void exactLauncherTasksAndJUnitMethodsResolveButUnknownCommandsAndSelectorsStayRejected() {
        Set<String> supported =
                new LinkedHashSet<>(
                        java.util.Arrays.asList(
                                "./gradlew verifyLauncherOrderPersistence",
                                "./gradlew verifyLauncherIconRendering",
                                "./gradlew verifyLauncherIconPrewarm",
                                "./gradlew verifyLauncherIconCache",
                                "./gradlew verifyLauncherDynamicIcons",
                                "./gradlew testLauncherAppsActivityIcons",
                                "./gradlew :test --tests"
                                    + " 'ru.voboost.agents.AgentOpenSpecGateSelectorsTest.everyDeclaredSelectorResolves'"));
        assertTrue(unresolved(supported).isEmpty(), "exact maintained commands must resolve");
        Set<String> unsupported =
                new LinkedHashSet<>(
                        java.util.Arrays.asList(
                                "./gradlew verifyLauncherOrderPersistenceUnknown",
                                "./gradlew verifyLauncherIconRendering --exclude-tests",
                                "./gradlew unregisteredTask",
                                "./gradlew testLauncherAppsActivityIconsUnknown",
                                "./gradlew testLauncherAppsActivityIcons --exclude-tests",
                                "./gradlew ../testLauncherAppsActivityIcons",
                                "./gradlew :stubs:launcher:testCompleteReleaseUnitTest --tests"
                                        + " 'ru.voboost.agents.launcher.apps.MissingTest.missing'",
                                "./gradlew verifyLauncherIconCacheUnknown",
                                "./gradlew verifyLauncherDynamicIcons --exclude-tests",
                                "./gradlew :test --tests"
                                    + " 'ru.voboost.agents.AgentOpenSpecGateSelectorsTest.noSuchMethod'",
                                "./gradlew :test --tests"
                                        + " 'ru.voboost.agents.AbsentTest.noSuchMethod'",
                                "./gradlew :test --tests"
                                        + " 'ru.voboost.agents.AgentOpenSpecGateSelectorsTest'"));
        assertEquals(
                unsupported.size(),
                unresolved(unsupported).size(),
                "unknown tasks, extra options, missing/class-only selectors must all remain"
                        + " errors");
    }

    @Test
    void exactSettingsSkinColorTaskResolvesButUnknownVariantsStayRejected() {
        assertTrue(
                unresolved(java.util.Collections.singleton("./gradlew verifySettingsSkinColors"))
                        .isEmpty());
        Set<String> unsupported =
                new LinkedHashSet<>(
                        java.util.Arrays.asList(
                                "./gradlew verifySettingsSkinColorsUnknown",
                                "./gradlew verifySettingsSkinColors --exclude-tests",
                                "./gradlew ../verifySettingsSkinColors"));
        assertEquals(unsupported.size(), unresolved(unsupported).size());
    }

    @Test
    void exactForcedEvInputAndLauncherOwnershipTasksResolveButVariantsStayRejected() {
        for (String task :
                java.util.Arrays.asList(
                        "verifyForcedEvDrawerInput",
                        "verifyForcedEvDurableOff",
                        "verifyForcedEvFreshInput",
                        "verifyForcedEvInputFailure",
                        "verifyForcedEvOwnedOff",
                        "verifyForcedEvSettingsOff",
                        "verifyLauncherBindingOwnership")) {
            assertTrue(unresolved(java.util.Collections.singleton("./gradlew " + task)).isEmpty());
            Set<String> unsupported =
                    new LinkedHashSet<>(
                            java.util.Arrays.asList(
                                    "./gradlew " + task + "Unknown",
                                    "./gradlew " + task + " --exclude-tests",
                                    "./gradlew ../" + task));
            assertEquals(unsupported.size(), unresolved(unsupported).size(), task);
        }
    }

    private static List<String> unresolved(Set<String> commands) {
        List<String> missing = new ArrayList<>();
        ClassLoader loader = AgentOpenSpecGateSelectorsTest.class.getClassLoader();
        for (String command : commands) {
            Matcher junit = JUNIT.matcher(command);
            if (!junit.matches()) {
                Matcher task = TASK.matcher(command);
                if (!task.matches() || !SUPPORTED_TASKS.contains(task.group(1))) {
                    missing.add("unsupported command: " + command);
                }
                continue;
            }
            String className = junit.group(1);
            String methodName = junit.group(2);
            String simpleClassName = className.substring(className.lastIndexOf('.') + 1);
            if (!simpleClassName.endsWith("Test") && !simpleClassName.endsWith("TestUnit")) {
                missing.add("class-only selector: " + command);
                continue;
            }
            try {
                Class<?> type = Class.forName(className, false, loader);
                boolean found = false;
                for (Method method : type.getDeclaredMethods()) {
                    if (method.getName().equals(methodName)
                            && method.getParameterTypes().length == 0
                            && method.getAnnotation(Test.class) != null) {
                        found = true;
                        break;
                    }
                }
                if (!found) missing.add(command);
            } catch (ClassNotFoundException failure) {
                missing.add(command);
            }
        }
        return missing;
    }

    private static void collect(Path directory, Set<String> commands) throws IOException {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                if (Files.isDirectory(entry)) {
                    collect(entry, commands);
                } else if (entry.getFileName().toString().equals("spec.md")) {
                    String text = new String(Files.readAllBytes(entry), StandardCharsets.UTF_8);
                    Matcher matcher = GATE.matcher(text);
                    while (matcher.find()) commands.add(matcher.group(1));
                }
            }
        }
    }
}
