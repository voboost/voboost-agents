package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.LinkedHashSet;

import org.junit.jupiter.api.Test;

class LauncherAppsPreferenceSeederTest {
    @Test
    void preservesEveryNonOwnedTokenOrderAndDuplicate() {
        LauncherAppsOrder base =
                LauncherAppsOrder.of(
                        Arrays.asList(
                                "A", "A", "existing.pkg", "owned.hidden", "owned.visible", "B"));
        LauncherAppsPreferenceSeeder.Result result =
                new LauncherAppsPreferenceSeeder()
                        .seed(
                                base,
                                Arrays.asList(
                                        descriptor("new.pkg"),
                                        descriptor("existing.pkg"),
                                        descriptor("owned.visible")),
                                new LinkedHashSet<String>(
                                        Arrays.asList("owned.hidden", "owned.visible")));

        assertEquals(
                Arrays.asList("A", "A", "existing.pkg", "owned.visible", "B", "new.pkg"),
                result.order().tokens());
        assertEquals(
                new LinkedHashSet<String>(Arrays.asList("owned.visible", "new.pkg")),
                result.ownedTokens());
        assertEquals(new LinkedHashSet<String>(Arrays.asList("new.pkg")), result.addedTokens());
        assertEquals(
                new LinkedHashSet<String>(Arrays.asList("owned.hidden")), result.removedTokens());
    }

    @Test
    void existingPackageTokenNeverBecomesAgentOwned() {
        LauncherAppsPreferenceSeeder.Result result =
                new LauncherAppsPreferenceSeeder()
                        .seed(
                                LauncherAppsOrder.of(Arrays.asList("existing.pkg", "OEM")),
                                Arrays.asList(descriptor("existing.pkg")),
                                java.util.Collections.<String>emptySet());

        assertEquals(Arrays.asList("existing.pkg", "OEM"), result.order().tokens());
        assertEquals(java.util.Collections.emptySet(), result.ownedTokens());
    }

    @Test
    void externallyMissingOwnedVisibleTokenIsRecreatedWithoutMovingOthers() {
        LauncherAppsPreferenceSeeder.Result result =
                new LauncherAppsPreferenceSeeder()
                        .seed(
                                LauncherAppsOrder.of(Arrays.asList("OEM-1", "OEM-2")),
                                Arrays.asList(descriptor("owned.pkg")),
                                new LinkedHashSet<String>(Arrays.asList("owned.pkg")));

        assertEquals(Arrays.asList("OEM-1", "OEM-2", "owned.pkg"), result.order().tokens());
        assertEquals(new LinkedHashSet<String>(Arrays.asList("owned.pkg")), result.ownedTokens());
    }

    @Test
    void nativePositionOfOwnedInstalledTokenSurvivesReconcile() {
        LauncherAppsPreferenceSeeder.Result result =
                new LauncherAppsPreferenceSeeder()
                        .seed(
                                LauncherAppsOrder.of(Arrays.asList("OEM-1", "owned.pkg", "OEM-2")),
                                Arrays.asList(descriptor("owned.pkg")),
                                new LinkedHashSet<String>(Arrays.asList("owned.pkg")));

        assertEquals(Arrays.asList("OEM-1", "owned.pkg", "OEM-2"), result.order().tokens());
    }

    private static LauncherAppsInstalledAppDescriptor descriptor(String packageName) {
        return new LauncherAppsInstalledAppDescriptor(
                packageName, packageName + "/.Main", packageName, 1);
    }
}
