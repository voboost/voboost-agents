package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class LauncherAppsItemBinderTest {
    @Test
    void reportsOriginalFailureAndExactBindingStage() {
        for (boolean metadata : new boolean[] {true, false}) {
            LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
            Object bean = new Object();
            registry.register(bean, descriptor(), 4);
            final IllegalArgumentException failure = new IllegalArgumentException("tmp detached");
            final List<Object> seen = new ArrayList<>();
            LauncherAppsItemBinder binder =
                    new LauncherAppsItemBinder(
                            registry,
                            new LauncherAppsItemBinder.FailureListener() {
                                @Override
                                public void onBinderMetadataFailure(String packageName) {
                                    throw new AssertionError("must preserve the original failure");
                                }

                                @Override
                                public void onBindingFailure(
                                        String packageName, String stage, Throwable cause) {
                                    seen.add(stage);
                                    seen.add(cause);
                                }
                            });
            FakeTarget target = new FakeTarget();
            if (!metadata) target.resetFailure = failure;
            LauncherAppsItemBinder.Result result =
                    binder.bind(
                            bean,
                            4,
                            target,
                            new LauncherAppsItemBinder.MetadataProvider() {
                                @Override
                                public Object icon(LauncherAppsInstalledAppDescriptor value) {
                                    if (metadata) throw failure;
                                    return new Object();
                                }
                            });
            assertEquals(LauncherAppsItemBinder.Result.FAILED, result);
            assertEquals(metadata ? "metadata" : "reset", seen.get(0));
            assertSame(failure, seen.get(1));
            assertTrue(target.hidden);
        }
    }

    @Test
    void fatalBindFailurePropagatesAfterHideWithCleanupSuppressed() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        registry.register(bean, descriptor(), 4);
        final ThreadDeath fatal = new ThreadDeath();
        final IllegalStateException hideFailure =
                new IllegalStateException("synthetic-hide-failure");
        FakeTarget target = new FakeTarget();
        target.hideFailure = hideFailure;

        ThreadDeath escaped =
                assertThrows(
                        ThreadDeath.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() {
                                binder(registry, new ArrayList<String>())
                                        .bind(
                                                bean,
                                                4,
                                                target,
                                                new LauncherAppsItemBinder.MetadataProvider() {
                                                    @Override
                                                    public Object icon(
                                                            LauncherAppsInstalledAppDescriptor
                                                                    descriptor) {
                                                        throw fatal;
                                                    }
                                                });
                            }
                        });

        assertSame(fatal, escaped);
        assertEquals(
                java.util.Collections.singletonList(hideFailure),
                java.util.Arrays.asList(escaped.getSuppressed()));
        assertEquals(java.util.Collections.singletonList("hide"), target.calls);
    }

    @Test
    void fatalHideFailureSupersedesOrdinaryBindFailure() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        registry.register(bean, descriptor(), 4);
        final IllegalStateException bindFailure =
                new IllegalStateException("synthetic-bind-failure");
        final ThreadDeath fatalHide = new ThreadDeath();
        FakeTarget target = new FakeTarget();
        target.hideFailure = fatalHide;

        ThreadDeath escaped =
                assertThrows(
                        ThreadDeath.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() {
                                binder(registry, new ArrayList<String>())
                                        .bind(
                                                bean,
                                                4,
                                                target,
                                                new LauncherAppsItemBinder.MetadataProvider() {
                                                    @Override
                                                    public Object icon(
                                                            LauncherAppsInstalledAppDescriptor
                                                                    descriptor) {
                                                        throw bindFailure;
                                                    }
                                                });
                            }
                        });

        assertSame(fatalHide, escaped);
        assertSame(bindFailure, escaped.getSuppressed()[0]);
    }

    @Test
    void registeredCurrentBeanIsFullyBoundBeforeAnyOemFallback() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        LauncherAppsInstalledAppDescriptor descriptor = descriptor();
        registry.register(bean, descriptor, 4);
        final List<String> failures = new ArrayList<>();
        LauncherAppsItemBinder binder = binder(registry, failures);
        FakeTarget target = new FakeTarget();
        final Object icon = new Object();

        LauncherAppsItemBinder.Result result =
                binder.bind(
                        bean,
                        4,
                        target,
                        new LauncherAppsItemBinder.MetadataProvider() {
                            @Override
                            public Object icon(LauncherAppsInstalledAppDescriptor value) {
                                assertSame(descriptor, value);
                                return icon;
                            }
                        });

        assertEquals(LauncherAppsItemBinder.Result.BOUND, result);
        assertEquals(
                java.util.Arrays.asList("reset", "label:Installed", "icon", "tag", "show"),
                target.calls);
        assertSame(icon, target.icon);
        assertSame(bean, target.tag);
        assertTrue(failures.isEmpty());
    }

    @Test
    void metadataFailureHidesItemAndNeverReturnsPassThrough() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        registry.register(bean, descriptor(), 4);
        final List<String> failures = new ArrayList<>();
        FakeTarget target = new FakeTarget();

        LauncherAppsItemBinder.Result result =
                binder(registry, failures)
                        .bind(
                                bean,
                                4,
                                target,
                                new LauncherAppsItemBinder.MetadataProvider() {
                                    @Override
                                    public Object icon(
                                            LauncherAppsInstalledAppDescriptor descriptor) {
                                        return null;
                                    }
                                });

        assertEquals(LauncherAppsItemBinder.Result.FAILED, result);
        assertTrue(target.hidden);
        assertEquals(java.util.Collections.singletonList("installed.pkg"), failures);
    }

    @Test
    void staleManagedBeanNeverFallsThroughToZeroResourceOemBind() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        registry.register(bean, descriptor(), 3);
        final List<String> failures = new ArrayList<>();
        FakeTarget target = new FakeTarget();
        assertEquals(
                LauncherAppsItemBinder.Result.FAILED,
                binder(registry, failures).bind(bean, 4, target, null));
        assertEquals(java.util.Collections.singletonList("hide"), target.calls);
        assertEquals(java.util.Collections.singletonList("installed.pkg"), failures);
    }

    @Test
    void unknownOemBeanPassesThroughWithoutTouchingTarget() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        final List<String> failures = new ArrayList<>();
        assertEquals(
                LauncherAppsItemBinder.Result.PASS_THROUGH,
                binder(registry, failures).bind(new Object(), 4, null, null));
        assertTrue(failures.isEmpty());
    }

    private static LauncherAppsItemBinder binder(
            LauncherAppsItemRegistry registry, final List<String> failures) {
        return new LauncherAppsItemBinder(
                registry,
                new LauncherAppsItemBinder.FailureListener() {
                    @Override
                    public void onBinderMetadataFailure(String packageName) {
                        failures.add(packageName);
                    }
                });
    }

    private static LauncherAppsInstalledAppDescriptor descriptor() {
        return new LauncherAppsInstalledAppDescriptor(
                "installed.pkg", "installed.pkg/.Main", "Installed", 1);
    }

    private static final class FakeTarget implements LauncherAppsItemBinder.BindingTarget {
        final List<String> calls = new ArrayList<>();
        Object icon;
        Object tag;
        boolean hidden;
        Throwable hideFailure;
        RuntimeException resetFailure;

        @Override
        public void resetRecycledState() {
            calls.add("reset");
            if (resetFailure != null) throw resetFailure;
        }

        @Override
        public void setLabel(String label) {
            calls.add("label:" + label);
        }

        @Override
        public void setIcon(Object icon) {
            calls.add("icon");
            this.icon = icon;
        }

        @Override
        public void setItemTag(Object bean) {
            calls.add("tag");
            this.tag = bean;
        }

        @Override
        public void show() {
            calls.add("show");
        }

        @Override
        public void hide() throws RuntimeException {
            calls.add("hide");
            if (hideFailure instanceof RuntimeException) {
                throw (RuntimeException) hideFailure;
            }
            if (hideFailure instanceof ThreadDeath) throw (ThreadDeath) hideFailure;
            hidden = true;
        }
    }
}
