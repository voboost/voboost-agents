package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

import org.junit.jupiter.api.Test;

class LauncherAppsFirstProjectionOwningTest {
    private static final String PKG = "installed.pkg";

    private LauncherAppsSnapshot snapshot(long generation) {
        LauncherAppsInstalledAppDescriptor app =
                new LauncherAppsInstalledAppDescriptor(PKG, PKG + "/.Main", "Installed", 1);
        Map<Integer, Set<String>> owned = new HashMap<>();
        owned.put(0, Collections.singleton(PKG));
        owned.put(1, Collections.singleton(PKG));
        return new LauncherAppsSnapshot(
                generation,
                LauncherAppsInstalledAppCatalog.create(
                        generation, Collections.singletonList(app), Locale.ROOT),
                owned);
    }

    private Object call(
            LauncherAppsLoadScope scope,
            LauncherAppsBeanFactoryHook hook,
            long generation,
            int screen)
            throws Throwable {
        return scope.call(
                snapshot(generation),
                new LauncherAppsLoadScope.ScopedCall<Object>() {
                    @Override
                    public Object run() throws Throwable {
                        return hook.project(PKG, screen, null);
                    }
                });
    }

    @Test
    void readinessExceptionCannotBecomeLaterFirstSuccess() throws Throwable {
        List<String> rows = new ArrayList<>();
        boolean[] fail = {true};
        LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        LauncherAppsFirstProjectionEvidence evidence =
                new LauncherAppsFirstProjectionEvidence(
                        new LauncherAppsFirstProjectionEvidence.Sink() {
                            @Override
                            public void first(
                                    String pkg,
                                    int screen,
                                    long gen,
                                    boolean ready,
                                    boolean emitted,
                                    String result) {
                                rows.add(screen + ":" + result);
                            }
                        });
        LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        new LauncherAppsItemRegistry(),
                        new LauncherAppsBeanFactoryHook.IconReadiness() {
                            @Override
                            public boolean ready(String pkg, int screen, long gen) {
                                if (fail[0]) throw new IllegalStateException("ready failed");
                                return true;
                            }
                        },
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String pkg) throws Throwable {
                                return new Object();
                            }
                        },
                        evidence);
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        call(scope, hook, 7, 0);
                    }
                });
        fail[0] = false;
        assertNotNull(call(scope, hook, 7, 0));
        assertNotNull(call(scope, hook, 7, 1));
        assertEquals(Arrays.asList("0:failed", "1:emitted"), rows);
    }

    @Test
    void creatorExceptionDeferredAndStaleSnapshotsCannotReplaceCurrentFirst() throws Throwable {
        List<String> rows = new ArrayList<>();
        boolean[] ready = {true}, fail = {true};
        LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        LauncherAppsFirstProjectionEvidence evidence =
                new LauncherAppsFirstProjectionEvidence(
                        new LauncherAppsFirstProjectionEvidence.Sink() {
                            @Override
                            public void first(
                                    String pkg,
                                    int screen,
                                    long gen,
                                    boolean iconReady,
                                    boolean emitted,
                                    String result) {
                                rows.add(gen + ":" + screen + ":" + result);
                            }
                        });
        LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        new LauncherAppsItemRegistry(),
                        new LauncherAppsBeanFactoryHook.IconReadiness() {
                            @Override
                            public boolean ready(String pkg, int screen, long gen) {
                                return ready[0];
                            }
                        },
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String pkg) throws Throwable {
                                if (fail[0]) throw new IllegalStateException("creator failed");
                                return new Object();
                            }
                        },
                        evidence);
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        call(scope, hook, 7, 0);
                    }
                });
        fail[0] = false;
        ready[0] = false;
        assertNull(call(scope, hook, 8, 0));
        ready[0] = true;
        assertNotNull(call(scope, hook, 7, 0));
        assertNotNull(call(scope, hook, 8, 0));
        assertNotNull(call(scope, hook, 8, 1));
        assertEquals(Arrays.asList("7:0:failed", "8:0:deferred", "8:1:emitted"), rows);
    }

    @Test
    void nullBeanAndRegisterFailureRemainFirstOutcomes() throws Throwable {
        List<String> rows = new ArrayList<>();
        LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        boolean[] nullBean = {true}, failRegister = {true};
        java.lang.reflect.Field registrations =
                LauncherAppsItemRegistry.class.getDeclaredField("registrations");
        registrations.setAccessible(true);
        registrations.set(
                registry,
                new HashMap<Object, Object>() {
                    @Override
                    public Object put(Object key, Object value) {
                        if (failRegister[0]) throw new IllegalStateException("register failed");
                        return super.put(key, value);
                    }
                });
        LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        registry,
                        new LauncherAppsBeanFactoryHook.IconReadiness() {
                            @Override
                            public boolean ready(String pkg, int screen, long gen) {
                                return true;
                            }
                        },
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String pkg) throws Throwable {
                                return nullBean[0] ? null : new Object();
                            }
                        },
                        new LauncherAppsFirstProjectionEvidence(
                                new LauncherAppsFirstProjectionEvidence.Sink() {
                                    @Override
                                    public void first(
                                            String pkg,
                                            int screen,
                                            long gen,
                                            boolean ready,
                                            boolean emitted,
                                            String result) {
                                        rows.add(
                                                screen + ":" + ready + ":" + emitted + ":"
                                                        + result);
                                    }
                                }));
        assertNull(call(scope, hook, 7, 0));
        nullBean[0] = false;
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        call(scope, hook, 7, 1);
                    }
                });
        failRegister[0] = false;
        assertNotNull(call(scope, hook, 7, 0));
        assertNotNull(call(scope, hook, 7, 1));
        assertEquals(Arrays.asList("0:true:false:deferred", "1:true:false:failed"), rows);
    }

    @Test
    void bypassReadinessCannotClaimPreparedPixels() throws Throwable {
        List<Boolean> rows = new ArrayList<>();
        LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        new LauncherAppsItemRegistry(),
                        null,
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String pkg) throws Throwable {
                                return new Object();
                            }
                        },
                        new LauncherAppsFirstProjectionEvidence(
                                new LauncherAppsFirstProjectionEvidence.Sink() {
                                    @Override
                                    public void first(
                                            String pkg,
                                            int screen,
                                            long gen,
                                            boolean ready,
                                            boolean emitted,
                                            String result) {
                                        rows.add(ready);
                                    }
                                }));
        assertNotNull(call(scope, hook, 7, 0));
        assertEquals(Collections.singletonList(false), rows);
    }

    @Test
    void safeDeferredDoesNotPublishAndLaterGenerationCannotReplaceFirstEmitted() throws Throwable {
        final List<String> published = new ArrayList<>();
        final boolean[] ready = {false};
        LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        new LauncherAppsItemRegistry(),
                        new LauncherAppsBeanFactoryHook.IconReadiness() {
                            @Override
                            public boolean ready(String pkg, int screen, long generation) {
                                return ready[0];
                            }
                        },
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String pkg) {
                                return new Object();
                            }
                        },
                        new LauncherAppsFirstProjectionEvidence(),
                        new LauncherAppsFirstEmittedEvidence(
                                new LauncherAppsFirstEmittedEvidence.Sink() {
                                    @Override
                                    public void first(
                                            String pkg,
                                            int screen,
                                            long generation,
                                            boolean iconReady,
                                            long at) {
                                        published.add(generation + ":" + screen + ":" + iconReady);
                                    }
                                }));
        assertNull(call(scope, hook, 7, 0));
        assertTrue(published.isEmpty());
        ready[0] = true;
        assertNotNull(call(scope, hook, 7, 0));
        assertNotNull(call(scope, hook, 8, 0));
        assertNotNull(call(scope, hook, 7, 0));
        assertNotNull(call(scope, hook, 8, 1));
        assertEquals(Arrays.asList("7:0:true", "8:1:true"), published);
    }

    @Test
    void removalPrunesOnlyWhenObservedInNewCatalogAndReinstallCannotForgePriorMarker()
            throws Throwable {
        final List<String> published = new ArrayList<>();
        final LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        final LauncherAppsBeanFactoryHook hook =
                new LauncherAppsBeanFactoryHook(
                        scope,
                        new LauncherAppsItemRegistry(),
                        new LauncherAppsBeanFactoryHook.IconReadiness() {
                            @Override
                            public boolean ready(String pkg, int screen, long generation) {
                                return true;
                            }
                        },
                        new LauncherAppsBeanFactoryHook.BeanCreator() {
                            @Override
                            public Object createInstalledBean(String pkg) {
                                return new Object();
                            }
                        },
                        new LauncherAppsFirstProjectionEvidence(),
                        new LauncherAppsFirstEmittedEvidence(
                                new LauncherAppsFirstEmittedEvidence.Sink() {
                                    @Override
                                    public void first(
                                            String pkg,
                                            int screen,
                                            long generation,
                                            boolean ready,
                                            long at) {
                                        published.add(pkg + ":" + generation + ":" + screen);
                                    }
                                }));
        assertNotNull(call(scope, hook, 7, 0));
        assertNotNull(call(scope, hook, 8, 0)); // absent catalog was not observed: no new marker.
        LauncherAppsInstalledAppDescriptor other =
                new LauncherAppsInstalledAppDescriptor("other.pkg", "other.pkg/.Main", "Other", 1);
        Map<Integer, Set<String>> owned = new HashMap<>();
        owned.put(0, Collections.singleton("other.pkg"));
        LauncherAppsSnapshot absent =
                new LauncherAppsSnapshot(
                        9,
                        LauncherAppsInstalledAppCatalog.create(
                                9, Collections.singletonList(other), Locale.ROOT),
                        owned);
        assertNotNull(
                scope.call(
                        absent,
                        new LauncherAppsLoadScope.ScopedCall<Object>() {
                            @Override
                            public Object run() throws Throwable {
                                return hook.project("other.pkg", 0, null);
                            }
                        }));
        assertNotNull(call(scope, hook, 8, 0)); // stale scope cannot reset current claim.
        assertNotNull(call(scope, hook, 10, 0));
        assertEquals(Arrays.asList(PKG + ":7:0", "other.pkg:9:0", PKG + ":10:0"), published);
    }
}
