package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsInstalledAppCatalogTest {
    @Test
    void catalogIsImmutableAndOrderedByLabelThenPackage() {
        LauncherAppsInstalledAppDescriptor secondTie = descriptor("pkg.b", "Same", 2);
        LauncherAppsInstalledAppDescriptor firstTie = descriptor("pkg.a", "Same", 1);
        LauncherAppsInstalledAppDescriptor firstLabel = descriptor("pkg.z", "Alpha", 3);

        LauncherAppsInstalledAppCatalog catalog =
                LauncherAppsInstalledAppCatalog.create(
                        7, Arrays.asList(secondTie, firstTie, firstLabel), Locale.ROOT);

        assertEquals(7, catalog.generation());
        assertEquals(Arrays.asList(firstLabel, firstTie, secondTie), catalog.ordered());
        assertSame(firstTie, catalog.get("pkg.a"));
        assertTrue(catalog.contains("pkg.b"));
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        catalog.ordered().clear();
                    }
                });
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        catalog.byPackage().clear();
                    }
                });
    }

    @Test
    void duplicatePackagesAreRejectedInsteadOfNondeterministicallyOverwritten() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsInstalledAppCatalog.create(
                                1,
                                Arrays.asList(
                                        descriptor("same", "First", 1),
                                        descriptor("same", "Second", 2)),
                                Locale.ROOT);
                    }
                });
    }

    @Test
    void emptyCatalogRetainsRequestedGeneration() {
        LauncherAppsInstalledAppCatalog catalog =
                LauncherAppsInstalledAppCatalog.create(
                        9, Collections.<LauncherAppsInstalledAppDescriptor>emptyList(), null);
        assertEquals(9, catalog.generation());
        assertTrue(catalog.ordered().isEmpty());
    }

    private static LauncherAppsInstalledAppDescriptor descriptor(
            String packageName, String label, long lastUpdateTime) {
        return new LauncherAppsInstalledAppDescriptor(
                packageName, packageName + "/.Main", label, lastUpdateTime);
    }
}
