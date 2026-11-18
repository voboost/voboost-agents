package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class HookBackupPublicationTest {
    public static final class Stock {
        static final AtomicInteger calls = new AtomicInteger();
        static final IllegalArgumentException failure =
                new IllegalArgumentException("stock-failure");

        public static String original(boolean fail) {
            calls.incrementAndGet();
            if (fail) throw failure;
            return "stock-result";
        }
    }

    private static final class Bridge implements HookEngine.NativeBridge {
        final boolean publish;
        final boolean reject;
        final boolean fail;
        final Method original;
        final AtomicReference<Object> result = new AtomicReference<>();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        HookCallback callback;
        boolean activated;
        boolean returned;

        Bridge(boolean publish, boolean reject, boolean fail) throws Exception {
            this.publish = publish;
            this.reject = reject;
            this.fail = fail;
            original = Stock.class.getMethod("original", boolean.class);
        }

        public Method hook(Member target, Object hooker, Method entry) {
            callback = (HookCallback) hooker;
            // Models the native publisher boundary before target activation.
            if (reject) return null;
            if (publish) callback.setBackup(original);
            activated = true;
            final CountDownLatch done = new CountDownLatch(1);
            Thread peer =
                    new Thread(
                            new Runnable() {
                                public void run() {
                                    try {
                                        assertFalse(
                                                returned,
                                                "dispatch must happen before native hook returns");
                                        result.set(
                                                callback.invoke(
                                                        new Object[] {Boolean.valueOf(fail)}));
                                    } catch (Throwable caught) {
                                        failure.set(caught);
                                    } finally {
                                        done.countDown();
                                    }
                                }
                            });
            peer.start();
            try {
                assertTrue(done.await(3, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
            returned = true;
            return original;
        }

        public boolean unhook(Member target) {
            activated = false;
            return true;
        }
    }

    @Test
    void latePublicationReproducesMissingBackupBeforeNativeReturn() throws Exception {
        Stock.calls.set(0);
        Bridge bridge = new Bridge(false, false, false);
        HookHandle handle =
                new HookEngine("publication-test", bridge)
                        .hook(bridge.original, new HookMethod() {});
        assertTrue(handle.installed());
        assertInstanceOf(IllegalStateException.class, bridge.failure.get());
        assertEquals("LSPlant hook has no backup method", bridge.failure.get().getMessage());
        assertEquals(0, Stock.calls.get());
    }

    @Test
    void preactivationPublicationPreservesStockResultThrowableAndInFlightBackupAfterUnhook()
            throws Throwable {
        for (boolean fail : new boolean[] {false, true}) {
            Stock.calls.set(0);
            Bridge bridge = new Bridge(true, false, fail);
            HookHandle handle =
                    new HookEngine("publication-test", bridge)
                            .hook(bridge.original, new HookMethod() {});
            assertTrue(handle.installed());
            assertEquals(1, Stock.calls.get());
            if (fail) assertSame(Stock.failure, bridge.failure.get());
            else {
                assertNull(bridge.failure.get());
                assertEquals("stock-result", bridge.result.get());
            }
            handle.unhook();
            assertFalse(handle.installed());
            // An already dispatched old callback retains its genuine backup.
            assertEquals("stock-result", bridge.callback.invoke(new Object[] {Boolean.FALSE}));
            assertEquals(2, Stock.calls.get());
        }
    }

    @Test
    void rejectedPublisherNeverActivatesOrInvokesStock() throws Exception {
        Stock.calls.set(0);
        Bridge bridge = new Bridge(true, true, false);
        HookHandle handle =
                new HookEngine("publication-test", bridge)
                        .hook(bridge.original, new HookMethod() {});
        assertFalse(handle.installed());
        assertFalse(bridge.activated);
        assertFalse(bridge.returned);
        assertEquals(0, Stock.calls.get());
        assertNull(bridge.result.get());
        assertNull(bridge.failure.get());
    }
}
