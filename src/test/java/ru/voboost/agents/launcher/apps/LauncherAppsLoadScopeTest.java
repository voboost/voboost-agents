package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class LauncherAppsLoadScopeTest {
    @Test
    void scopeRestoresPreviousSnapshotAfterNestedSuccess() throws Throwable {
        final LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        final LauncherAppsSnapshot outer = snapshot(1);
        final LauncherAppsSnapshot inner = snapshot(2);

        scope.call(
                outer,
                new LauncherAppsLoadScope.ScopedCall<Object>() {
                    @Override
                    public Object run() throws Throwable {
                        assertSame(outer, scope.current());
                        scope.call(
                                inner,
                                new LauncherAppsLoadScope.ScopedCall<Object>() {
                                    @Override
                                    public Object run() {
                                        assertSame(inner, scope.current());
                                        return null;
                                    }
                                });
                        assertSame(outer, scope.current());
                        return null;
                    }
                });

        assertNull(scope.current());
    }

    @Test
    void scopeIsClearedAfterThrowable() {
        final LauncherAppsLoadScope scope = new LauncherAppsLoadScope();
        final RuntimeException expected = new RuntimeException("expected");
        try {
            scope.call(
                    snapshot(1),
                    new LauncherAppsLoadScope.ScopedCall<Object>() {
                        @Override
                        public Object run() {
                            throw expected;
                        }
                    });
            throw new AssertionError("Expected failure");
        } catch (Throwable failure) {
            assertSame(expected, failure);
        }
        assertNull(scope.current());
    }

    static LauncherAppsSnapshot snapshot(long generation) {
        return new LauncherAppsSnapshot(
                generation,
                LauncherAppsInstalledAppCatalog.create(
                        generation,
                        java.util.Collections.<LauncherAppsInstalledAppDescriptor>emptyList(),
                        java.util.Locale.ROOT),
                java.util.Collections.<Integer, java.util.Set<String>>emptyMap());
    }
}
