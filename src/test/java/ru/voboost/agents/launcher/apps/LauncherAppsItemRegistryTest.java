package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class LauncherAppsItemRegistryTest {
    @org.junit.jupiter.api.Test
    void refreshRequiresExistingIdentityCurrentCatalogAndScreenOwnership() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        LauncherAppsInstalledAppDescriptor old =
                new LauncherAppsInstalledAppDescriptor(
                        "installed.pkg", "installed.pkg/.Main", "Old", 1);
        LauncherAppsInstalledAppDescriptor updated =
                new LauncherAppsInstalledAppDescriptor(
                        "installed.pkg", "installed.pkg/.Main", "Updated", 2);
        registry.register(bean, old, 3, 1);
        LauncherAppsInstalledAppCatalog catalog =
                LauncherAppsInstalledAppCatalog.create(
                        4, java.util.Collections.singletonList(updated), java.util.Locale.ROOT);
        java.util.Map<Integer, java.util.Set<String>> owned = new java.util.HashMap<>();
        owned.put(0, java.util.Collections.singleton("installed.pkg"));
        org.junit.jupiter.api.Assertions.assertEquals(
                3,
                registry.refresh(bean, new LauncherAppsSnapshot(4, catalog, owned)).generation());
        owned.put(1, java.util.Collections.singleton("installed.pkg"));
        LauncherAppsSnapshot current = new LauncherAppsSnapshot(4, catalog, owned);
        org.junit.jupiter.api.Assertions.assertNull(registry.refresh(new Object(), current));
        org.junit.jupiter.api.Assertions.assertEquals(
                4, registry.refresh(bean, current).generation());
        org.junit.jupiter.api.Assertions.assertSame(updated, registry.find(bean).descriptor());
        org.junit.jupiter.api.Assertions.assertEquals(1, registry.find(bean).screenId());
        LauncherAppsInstalledAppCatalog empty =
                LauncherAppsInstalledAppCatalog.create(
                        5, java.util.Collections.emptyList(), java.util.Locale.ROOT);
        org.junit.jupiter.api.Assertions.assertEquals(
                4, registry.refresh(bean, new LauncherAppsSnapshot(5, empty, owned)).generation());
    }

    @Test
    void registryUsesObjectIdentityEvenWhenBeansCompareEqual() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        EqualBean first = new EqualBean();
        EqualBean second = new EqualBean();
        LauncherAppsInstalledAppDescriptor descriptor =
                new LauncherAppsInstalledAppDescriptor("pkg", "pkg/.Main", "Pkg", 1);

        registry.register(first, descriptor, 3);

        assertEquals(3, registry.find(first).generation());
        assertNull(registry.find(second));
        registry.clear();
        assertEquals(0, registry.size());
    }

    private static final class EqualBean {
        @Override
        public boolean equals(Object other) {
            return other instanceof EqualBean;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }
}
