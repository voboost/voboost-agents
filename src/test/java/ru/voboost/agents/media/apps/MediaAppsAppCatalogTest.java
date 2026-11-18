package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class MediaAppsAppCatalogTest {
    @Test
    void catalogOrdersAndCyclesDeterministically() {
        MediaAppsAppCatalog.Entry beta = entry("pkg.b", "Same", 2);
        MediaAppsAppCatalog.Entry alpha = entry("pkg.a", "Same", 1);
        MediaAppsAppCatalog.Entry first = entry("pkg.z", "Alpha", 3);

        MediaAppsAppCatalog catalog =
                MediaAppsAppCatalog.create(7, Arrays.asList(beta, alpha, first), Locale.ROOT);

        assertEquals(7, catalog.generation());
        assertEquals(Arrays.asList(first, alpha, beta), catalog.apps());
        assertSame(first, catalog.pickAfter(null));
        assertSame(alpha, catalog.pickAfter("pkg.z"));
        assertSame(first, catalog.pickAfter("pkg.b"));
        assertSame(first, catalog.pickAfter("missing"));
        assertSame(alpha, catalog.find("pkg.a"));
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        catalog.apps().clear();
                    }
                });
    }

    @Test
    void catalogRejectsDuplicatePackages() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        MediaAppsAppCatalog.create(
                                1,
                                Arrays.asList(
                                        entry("same", "First", 1), entry("same", "Second", 2)),
                                Locale.ROOT);
                    }
                });
    }

    @Test
    void emptyCatalogHasNoSuccessor() {
        MediaAppsAppCatalog catalog =
                MediaAppsAppCatalog.create(
                        9, Collections.<MediaAppsAppCatalog.Entry>emptyList(), null);
        assertTrue(catalog.apps().isEmpty());
        assertNull(catalog.pickAfter(null));
    }

    @Test
    void fixedOemPackagesAreExcluded() {
        assertTrue(MediaAppsAndroidMediaAppScanner.excludedPackage("com.qinggan.player"));
        assertTrue(MediaAppsAndroidMediaAppScanner.excludedPackage("com.tencent.wecarflow"));
        assertTrue(MediaAppsAndroidMediaAppScanner.excludedPackage("com.android.bluetooth"));
    }

    private static MediaAppsAppCatalog.Entry entry(
            String packageName, String label, long lastUpdateTime) {
        return new MediaAppsAppCatalog.Entry(
                packageName,
                packageName + "/.BrowseService",
                packageName + "/.Main",
                label,
                lastUpdateTime);
    }
}
