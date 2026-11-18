package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import android.content.pm.ApplicationInfo;

import org.junit.jupiter.api.Test;

class LauncherWindowClassificationLockTest {
    public static final class Record {
        public ApplicationInfo appInfo;
        public Object service;
    }

    @Test
    void eligibilityCannotBeClassifiedBeforeConfigurationTransactionLock() throws Exception {
        final LauncherWindowAgent agent = new LauncherWindowAgent();
        final Record record = new Record();
        final Object owner = new Object();
        record.service = owner;
        set(agent, "contract", LauncherWindowContract.forSdk(28));
        set(agent, "enabled", true);
        set(agent, "service", Record.class.getField("service"));
        set(agent, "appInfo", Record.class.getField("appInfo"));
        final Method apply = LauncherWindowAgent.class.getDeclaredMethod("apply", Object.class);
        apply.setAccessible(true);
        final CountDownLatch entered = new CountDownLatch(1);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread callback =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                entered.countDown();
                                try {
                                    apply.invoke(agent, record);
                                } catch (Throwable error) {
                                    failure.set(error);
                                }
                            }
                        });
        try {
            synchronized (owner) {
                callback.start();
                assertTrue(entered.await(2, TimeUnit.SECONDS));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (callback.isAlive()
                        && callback.getState() != Thread.State.BLOCKED
                        && System.nanoTime() < deadline) Thread.yield();
                assertEquals(
                        Thread.State.BLOCKED,
                        callback.getState(),
                        "Even an ineligible record must be classified under the config lock");
            }
        } finally {
            callback.join(2000);
        }
        assertFalse(callback.isAlive());
        assertNull(failure.get());
    }

    private static void set(Object owner, String name, Object value) throws Exception {
        Field field = LauncherWindowAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }
}
