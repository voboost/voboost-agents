package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

import org.junit.jupiter.api.Test;

class LauncherAppsFirstBindOwningTest {
    private static final String PKG = "installed.pkg";
    private final LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
    private final List<String> rows = new ArrayList<>();
    private final LauncherAppsItemBinder binder =
            new LauncherAppsItemBinder(
                    registry,
                    new LauncherAppsItemBinder.FailureListener() {
                        @Override
                        public void onBinderMetadataFailure(String pkg) {}
                    },
                    new LauncherAppsFirstBindEvidence(
                            new LauncherAppsFirstBindEvidence.Sink() {
                                @Override
                                public void first(String pkg, int screen, long gen, String result) {
                                    rows.add(gen + ":" + screen + ":" + result);
                                }
                            }));

    private Object bean(long generation, int screen) {
        Object bean = new Object();
        registry.register(
                bean,
                new LauncherAppsInstalledAppDescriptor(PKG, PKG + "/.Main", "Installed", 1),
                generation,
                screen);
        return bean;
    }

    private LauncherAppsItemBinder.BindingTarget target() {
        return new LauncherAppsItemBinder.BindingTarget() {
            public void resetRecycledState() {}

            public void setLabel(String label) {}

            public void setIcon(Object icon) {}

            public void setItemTag(Object bean) {}

            public void show() {}

            public void hide() {}
        };
    }

    @Test
    void actualFailedBindCannotBeReplacedBySuccessOrStaleGeneration() {
        Object first = bean(7, 0);
        assertEquals(
                LauncherAppsItemBinder.Result.FAILED,
                binder.bind(
                        first,
                        7,
                        target(),
                        new LauncherAppsItemBinder.MetadataProvider() {
                            @Override
                            public Object icon(LauncherAppsInstalledAppDescriptor app)
                                    throws Throwable {
                                return null;
                            }
                        }));
        assertEquals(
                LauncherAppsItemBinder.Result.BOUND,
                binder.bind(
                        first,
                        7,
                        target(),
                        new LauncherAppsItemBinder.MetadataProvider() {
                            @Override
                            public Object icon(LauncherAppsInstalledAppDescriptor app)
                                    throws Throwable {
                                return new Object();
                            }
                        }));
        Object next = bean(8, 0);
        binder.bind(
                next,
                8,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        binder.bind(
                first,
                7,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        binder.bind(
                next,
                8,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        binder.bind(
                bean(8, 1),
                8,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        assertEquals(Arrays.asList("7:0:failed", "8:0:bound", "8:1:bound"), rows);
    }

    @Test
    void fatalMetadataFailureRetainsFailedFirstBeforeRethrow() {
        Object first = bean(7, 0);
        ThreadDeath fatal = new ThreadDeath();
        assertSame(
                fatal,
                assertThrows(
                        ThreadDeath.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                binder.bind(
                                        first,
                                        7,
                                        target(),
                                        new LauncherAppsItemBinder.MetadataProvider() {
                                            @Override
                                            public Object icon(
                                                    LauncherAppsInstalledAppDescriptor app)
                                                    throws Throwable {
                                                throw fatal;
                                            }
                                        });
                            }
                        }));
        binder.bind(
                first,
                7,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        assertEquals(Collections.singletonList("7:0:failed"), rows);
    }

    @Test
    void setIconShowAndHideFailuresCannotBecomeLaterFirstBound() {
        for (String stage : Arrays.asList("icon", "show", "hide")) {
            List<String> local = new ArrayList<>();
            LauncherAppsItemBinder owned =
                    new LauncherAppsItemBinder(
                            registry,
                            new LauncherAppsItemBinder.FailureListener() {
                                @Override
                                public void onBinderMetadataFailure(String pkg) {}
                            },
                            new LauncherAppsFirstBindEvidence(
                                    new LauncherAppsFirstBindEvidence.Sink() {
                                        @Override
                                        public void first(
                                                String pkg, int screen, long gen, String result) {
                                            local.add(result);
                                        }
                                    }));
            Object app = bean(7, 0);
            LauncherAppsItemBinder.BindingTarget failing =
                    new LauncherAppsItemBinder.BindingTarget() {
                        public void resetRecycledState() {}

                        public void setLabel(String label) {}

                        public void setIcon(Object icon) {
                            if (stage.equals("icon")) throw new IllegalStateException(stage);
                        }

                        public void setItemTag(Object bean) {}

                        public void show() {
                            if (stage.equals("show")) throw new IllegalStateException(stage);
                        }

                        public void hide() {
                            if (stage.equals("hide")) throw new IllegalStateException(stage);
                        }
                    };
            assertEquals(
                    LauncherAppsItemBinder.Result.FAILED,
                    owned.bind(
                            app,
                            7,
                            failing,
                            new LauncherAppsItemBinder.MetadataProvider() {
                                @Override
                                public Object icon(LauncherAppsInstalledAppDescriptor metadata)
                                        throws Throwable {
                                    return stage.equals("hide") ? null : new Object();
                                }
                            }));
            owned.bind(
                    app,
                    7,
                    target(),
                    new LauncherAppsItemBinder.MetadataProvider() {
                        @Override
                        public Object icon(LauncherAppsInstalledAppDescriptor metadata)
                                throws Throwable {
                            return new Object();
                        }
                    });
            assertEquals(Collections.singletonList("failed"), local);
        }
    }

    @Test
    void fatalHideFailureRetainsFirstAndPreservesSuppressedOriginal() {
        Object app = bean(7, 0);
        ThreadDeath fatal = new ThreadDeath();
        IllegalStateException original = new IllegalStateException("metadata failed");
        LauncherAppsItemBinder.BindingTarget failing =
                new LauncherAppsItemBinder.BindingTarget() {
                    public void resetRecycledState() {}

                    public void setLabel(String label) {}

                    public void setIcon(Object icon) {}

                    public void setItemTag(Object bean) {}

                    public void show() {}

                    public void hide() {
                        throw fatal;
                    }
                };
        assertSame(
                fatal,
                assertThrows(
                        ThreadDeath.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                binder.bind(
                                        app,
                                        7,
                                        failing,
                                        new LauncherAppsItemBinder.MetadataProvider() {
                                            @Override
                                            public Object icon(
                                                    LauncherAppsInstalledAppDescriptor metadata)
                                                    throws Throwable {
                                                throw original;
                                            }
                                        });
                            }
                        }));
        assertSame(original, fatal.getSuppressed()[0]);
        binder.bind(
                app,
                7,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor metadata)
                            throws Throwable {
                        return new Object();
                    }
                });
        assertEquals(Collections.singletonList("7:0:failed"), rows);
    }

    @Test
    void invalidManagedTargetCannotBecomeLaterFirstSuccess() {
        Object first = bean(7, 0);
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        binder.bind(first, 7, null, null);
                    }
                });
        binder.bind(
                first,
                7,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        assertEquals(Collections.singletonList("7:0:failed"), rows);
    }

    @Test
    void unmanagedAndStaleRegistrationsDoNotConsumeManagedFirst() {
        binder.bind(new Object(), 7, null, null);
        Object first = bean(7, 0);
        binder.bind(first, 8, target(), null);
        binder.bind(
                first,
                7,
                target(),
                new LauncherAppsItemBinder.MetadataProvider() {
                    @Override
                    public Object icon(LauncherAppsInstalledAppDescriptor app) throws Throwable {
                        return new Object();
                    }
                });
        assertEquals(Collections.singletonList("7:0:bound"), rows);
    }
}
