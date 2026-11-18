package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class LauncherAppsNxpReconcileTest {
    @Test
    void secondReconcileDoesNotReclassifyPriorOwnedVisibleTokenAsStock() {
        LauncherAppsInstalledAppDescriptor owned = descriptor("owned.pkg");
        LauncherAppsInstalledAppDescriptor added = descriptor("added.pkg");
        LauncherAppsInstalledAppCatalog catalog =
                LauncherAppsInstalledAppCatalog.create(2, Arrays.asList(owned, added), Locale.ROOT);
        LinkedHashSet<String> priorOwned = new LinkedHashSet<>(Collections.singleton("owned.pkg"));

        List<LauncherAppsInstalledAppDescriptor> eligible =
                LauncherAppsRuntime.withoutStockApps(
                        catalog, Arrays.asList("OEM", "owned.pkg"), priorOwned);
        LauncherAppsPreferenceSeeder.Result reconciled =
                new LauncherAppsPreferenceSeeder()
                        .seed(
                                LauncherAppsOrder.of(Arrays.asList("OEM", "owned.pkg")),
                                eligible,
                                priorOwned);

        assertEquals(Arrays.asList("OEM", "owned.pkg", "added.pkg"), reconciled.order().tokens());
        assertEquals(
                new LinkedHashSet<>(Arrays.asList("owned.pkg", "added.pkg")),
                reconciled.ownedTokens());
    }

    @Test
    void readinessWaitsForViewProjectionAndPublishesOnce() {
        LauncherAppsReadinessGate gate = new LauncherAppsReadinessGate();
        LauncherAppsReconcileResult waiting =
                new LauncherAppsReconcileResult(new JSONObject(), false);
        LauncherAppsReconcileResult projected =
                new LauncherAppsReconcileResult(new JSONObject(), true);

        assertFalse(gate.accept(waiting, true));
        assertFalse(gate.accept(projected, false));
        assertTrue(gate.accept(projected, true));
        assertFalse(gate.accept(projected, true));
    }

    private static LauncherAppsInstalledAppDescriptor descriptor(String packageName) {
        return new LauncherAppsInstalledAppDescriptor(
                packageName, packageName + "/.Main", packageName, 1);
    }
}
