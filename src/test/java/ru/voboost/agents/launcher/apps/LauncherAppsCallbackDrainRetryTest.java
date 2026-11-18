package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;

class LauncherAppsCallbackDrainRetryTest {
    @Test
    void failedDrainPreservesCleanupAuthorityAndRetryCompletesAfterCallbackLeaves()
            throws Exception {
        AtomicInteger drains = new AtomicInteger();
        AtomicBoolean installed = new AtomicBoolean(true);
        AtomicInteger unhooks = new AtomicInteger();
        LauncherAppsRuntime runtime =
                new LauncherAppsRuntime(
                        hookTransaction(installed, unhooks),
                        new LauncherAppsRuntime.CallbackDrainer() {
                            @Override
                            public void drain() {
                                if (drains.getAndIncrement() == 0) {
                                    throw new IllegalStateException("callback-still-in-flight");
                                }
                            }
                        });

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.stop();
                    }
                });
        assertEquals(1, drains.get());
        assertEquals(true, installed.get(), "failed drain must retain hook protection");
        assertEquals(0, unhooks.get(), "hooks must remain installed while callbacks are in flight");

        runtime.stop();
        assertEquals(2, drains.get());
        assertEquals(false, installed.get(), "successful retry releases hook protection");
        assertEquals(1, unhooks.get(), "retry closes hooks only after successful draining");

        runtime.stop();
        assertEquals(2, drains.get(), "completed cleanup must remain idempotent");
        assertEquals(1, unhooks.get(), "completed cleanup must not unhook twice");
    }

    private static LauncherAppsHookTransaction hookTransaction(
            final AtomicBoolean installed, final AtomicInteger unhooks) throws Exception {
        Constructor<LauncherAppsHookTransaction> constructor =
                LauncherAppsHookTransaction.class.getDeclaredConstructor(java.util.List.class);
        constructor.setAccessible(true);
        ArrayList<HookHandle> handles = new ArrayList<>();
        handles.add(
                new HookHandle() {
                    @Override
                    public boolean installed() {
                        return installed.get();
                    }

                    @Override
                    public void unhook() {
                        unhooks.incrementAndGet();
                        installed.set(false);
                    }
                });
        return constructor.newInstance(handles);
    }
}
