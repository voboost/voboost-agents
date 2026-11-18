package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class LauncherAppsClickHandlerTest {
    @Test
    void registeredCurrentBeanUsesResolvedIntentAndExactScreen() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        LauncherAppsInstalledAppDescriptor descriptor = descriptor();
        registry.register(bean, descriptor, 5);
        final Object intent = new Object();
        final Object context = new Object();
        final List<Object> invocation = new ArrayList<>();
        final List<String> reconciles = new ArrayList<>();
        LauncherAppsClickHandler handler =
                new LauncherAppsClickHandler(
                        registry,
                        new LauncherAppsClickHandler.LaunchIntentResolver() {
                            @Override
                            public Object resolve(LauncherAppsInstalledAppDescriptor value) {
                                assertSame(descriptor, value);
                                return intent;
                            }
                        },
                        new LauncherAppsClickHandler.LauncherInvoker() {
                            @Override
                            public void start(Object ctx, Object resolved, int screenId) {
                                invocation.add(ctx);
                                invocation.add(resolved);
                                invocation.add(screenId);
                            }
                        },
                        requester(reconciles));

        assertTrue(handler.handle(bean, 5, context, 1));
        assertEquals(java.util.Arrays.asList(context, intent, 1), invocation);
        assertTrue(reconciles.isEmpty());
    }

    @Test
    void packageDisappearanceConsumesClickAndRequestsReconcile() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object bean = new Object();
        registry.register(bean, descriptor(), 5);
        final List<String> reconciles = new ArrayList<>();
        LauncherAppsClickHandler handler =
                new LauncherAppsClickHandler(
                        registry,
                        new LauncherAppsClickHandler.LaunchIntentResolver() {
                            @Override
                            public Object resolve(LauncherAppsInstalledAppDescriptor value) {
                                return null;
                            }
                        },
                        new LauncherAppsClickHandler.LauncherInvoker() {
                            @Override
                            public void start(Object context, Object intent, int screenId) {
                                throw new AssertionError("Must not launch");
                            }
                        },
                        requester(reconciles));

        assertTrue(handler.handle(bean, 5, new Object(), 0));
        assertEquals(java.util.Collections.singletonList("installed.pkg"), reconciles);
    }

    @Test
    void builtInUnknownAndStaleBeansRemainOemPassthrough() {
        LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
        Object stale = new Object();
        registry.register(stale, descriptor(), 4);
        LauncherAppsClickHandler handler =
                new LauncherAppsClickHandler(
                        registry,
                        new LauncherAppsClickHandler.LaunchIntentResolver() {
                            @Override
                            public Object resolve(LauncherAppsInstalledAppDescriptor value) {
                                throw new AssertionError("Must not resolve");
                            }
                        },
                        new LauncherAppsClickHandler.LauncherInvoker() {
                            @Override
                            public void start(Object context, Object intent, int screenId) {
                                throw new AssertionError("Must not launch");
                            }
                        },
                        requester(new ArrayList<String>()));

        assertFalse(handler.handle(new Object(), 5, new Object(), 0));
        assertFalse(handler.handle(stale, 5, new Object(), 0));
    }

    private static LauncherAppsClickHandler.ReconcileRequester requester(
            final List<String> requests) {
        return new LauncherAppsClickHandler.ReconcileRequester() {
            @Override
            public void requestPackageReconcile(String packageName) {
                requests.add(packageName);
            }
        };
    }

    private static LauncherAppsInstalledAppDescriptor descriptor() {
        return new LauncherAppsInstalledAppDescriptor(
                "installed.pkg", "installed.pkg/.Main", "Installed", 1);
    }
}
