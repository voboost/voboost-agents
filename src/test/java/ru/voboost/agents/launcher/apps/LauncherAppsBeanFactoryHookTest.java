package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class LauncherAppsBeanFactoryHookTest {
    @Test
    void callsOutsideScopeAndStockResultsRemainUntouched() throws Throwable {
        Fixture fixture = new Fixture();
        Object stock = new Object();

        assertSame(stock, fixture.hook.project("Navigation", 0, stock));
        assertSame(stock, fixture.inScope(fixture.snapshot(), "Navigation", 0, stock));
        assertNull(fixture.inScope(fixture.snapshot(), "unknown", 0, null));
    }

    @Test
    void ownedCatalogPackageCreatesAndRegistersInstalledBean() throws Throwable {
        Fixture fixture = new Fixture();
        LauncherAppsSnapshot snapshot = fixture.snapshot();

        Object bean = fixture.inScope(snapshot, "installed.pkg", 0, null);

        LauncherAppsItemRegistry.Registration registration = fixture.registry.find(bean);
        assertEquals("installed.pkg", registration.descriptor().packageName());
        assertEquals(snapshot.generation(), registration.generation());
        assertEquals(0, registration.screenId());
    }

    @Test
    void eachProjectedBeanRetainsItsOemScreenIdentity() throws Throwable {
        Fixture fixture = new Fixture();
        Map<Integer, Set<String>> owned = new HashMap<>();
        owned.put(0, new LinkedHashSet<String>(Collections.singletonList("installed.pkg")));
        owned.put(1, new LinkedHashSet<String>(Collections.singletonList("installed.pkg")));
        LauncherAppsSnapshot snapshot =
                new LauncherAppsSnapshot(7, fixture.snapshot().catalog(), owned);
        Object main = fixture.inScope(snapshot, "installed.pkg", 0, null);
        Object secondary = fixture.inScope(snapshot, "installed.pkg", 1, null);
        assertEquals(0, fixture.registry.find(main).screenId());
        assertEquals(1, fixture.registry.find(secondary).screenId());
    }

    @Test
    void ownedTokenWithoutCurrentCatalogEntryIsNotProjected() throws Throwable {
        Fixture fixture = new Fixture();

        assertNull(fixture.inScope(fixture.snapshotWithoutCatalog(), "installed.pkg", 0, null));
        assertEquals(0, fixture.registry.size());
    }

    private static final class Fixture {
        final LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        final LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        final LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        registry,
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String packageName) {
                                return new Object();
                            }
                        });

        LauncherAppsSnapshot snapshot() {
            LauncherAppsInstalledAppDescriptor descriptor =
                    new LauncherAppsInstalledAppDescriptor(
                            "installed.pkg", "installed.pkg/.Main", "Installed", 1);
            return snapshotWithCatalog(
                    LauncherAppsInstalledAppCatalog.create(
                            7, Collections.singletonList(descriptor), Locale.ROOT));
        }

        LauncherAppsSnapshot snapshotWithoutCatalog() {
            return snapshotWithCatalog(
                    LauncherAppsInstalledAppCatalog.create(
                            7,
                            Collections.<LauncherAppsInstalledAppDescriptor>emptyList(),
                            Locale.ROOT));
        }

        private LauncherAppsSnapshot snapshotWithCatalog(LauncherAppsInstalledAppCatalog catalog) {
            Map<Integer, Set<String>> owned = new HashMap<>();
            owned.put(0, new LinkedHashSet<String>(Collections.singletonList("installed.pkg")));
            return new LauncherAppsSnapshot(7, catalog, owned);
        }

        Object inScope(
                final LauncherAppsSnapshot snapshot,
                final String token,
                final int screenId,
                final Object oemResult)
                throws Throwable {
            return scope.call(
                    snapshot,
                    new LauncherAppsLoadScope.ScopedCall<Object>() {
                        @Override
                        public Object run() throws Throwable {
                            return hook.project(token, screenId, oemResult);
                        }
                    });
        }
    }
}
