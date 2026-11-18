package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class HookOriginalFailureTest {
    static final RuntimeException FAILURE = new RuntimeException("PRIVATE MESSAGE");
    static int originals;
    static final java.util.concurrent.atomic.AtomicInteger concurrentOriginals =
            new java.util.concurrent.atomic.AtomicInteger();

    public static Object concurrentFail(int value, Object privateValue) {
        concurrentOriginals.incrementAndGet();
        throw new IllegalStateException();
    }

    public static Object fail(int value, Object privateValue) {
        originals++;
        throw FAILURE;
    }

    public static Object success(int value, Object privateValue) {
        return privateValue;
    }

    static final class Sink implements HookOriginalFailure.Sink {
        final List<String>
                android = java.util.Collections.synchronizedList(new ArrayList<String>()),
                daemon = java.util.Collections.synchronizedList(new ArrayList<String>());
        boolean broken;

        public void android(String value) {
            android.add(value);
            if (broken) throw new AssertionError();
        }

        public void daemon(String value) {
            daemon.add(value);
            if (broken) throw new AssertionError();
        }
    }

    private HookCallback callback(Sink sink, HookMethod hook, String name) throws Exception {
        Method target = HookOriginalFailureTest.class.getMethod(name, int.class, Object.class);
        HookCallback result = new HookCallback(hook, target, sink);
        result.setBackup(target);
        return result;
    }

    private static Throwable failure(HookCallback callback, Object[] args) {
        try {
            callback.invoke(args);
        } catch (Throwable failure) {
            return failure;
        }
        throw new AssertionError("expected original failure");
    }

    @Test
    void sameThrowableAndAfterWithIndependentBrokenSinks() throws Exception {
        Sink sink = new Sink();
        sink.broken = true;
        int[] after = {0};
        originals = 0;
        HookCallback callback =
                callback(
                        sink,
                        new HookMethod() {
                            protected void after(HookParam p) {
                                assertEquals(1, sink.daemon.size());
                                after[0]++;
                                assertSame(FAILURE, p.throwable());
                            }
                        },
                        "fail");
        assertSame(FAILURE, failure(callback, new Object[] {null, 0, "PRIVATE VALUE"}));
        assertEquals(1, originals);
        assertEquals(1, after[0]);
        String text = sink.android.get(0);
        assertTrue(text.contains("arg0=java.lang.Integer:0"));
        assertTrue(text.contains("#fail(int,java.lang.Object):java.lang.Object"));
        assertFalse(text.contains("PRIVATE"));
    }

    @Test
    void normalReturnDoesNotTouchSink() throws Throwable {
        Sink sink = new Sink();
        Object value = new Object();
        assertSame(
                value,
                callback(sink, new HookMethod() {}, "success")
                        .invoke(new Object[] {null, 4, value}));
        assertTrue(sink.android.isEmpty());
        assertTrue(sink.daemon.isEmpty());
    }

    @Test
    void staticMissingReceiverSlotIsNormalized() throws Exception {
        Sink sink = new Sink();
        HookCallback callback = callback(sink, new HookMethod() {}, "fail");
        assertSame(FAILURE, failure(callback, new Object[] {7, new Object()}));
        assertTrue(sink.android.get(0).contains("normalized_count=3"));
        assertTrue(sink.android.get(0).contains("arg0=java.lang.Integer:7"));
    }

    @Test
    void everyFailureRetainsOriginalAndAfter() throws Exception {
        Sink sink = new Sink();
        int[] after = {0};
        originals = 0;
        HookCallback callback =
                callback(
                        sink,
                        new HookMethod() {
                            protected void after(HookParam p) {
                                after[0]++;
                            }
                        },
                        "fail");
        for (int i = 0; i < 17; i++)
            assertSame(FAILURE, failure(callback, new Object[] {null, 0, null}));
        assertEquals(17, sink.android.size());
        assertEquals(17, sink.daemon.size());
        assertEquals(17, originals);
        assertEquals(17, after[0]);
    }

    @Test
    void formatterFailureCannotEscape() {
        Sink sink = new Sink();
        HookOriginalFailure.report(sink, this, null, null, null, null, null, null, true, 1);
        assertTrue(sink.android.isEmpty());
    }

    @Test
    void nestedCallsRetainOwnArguments() throws Exception {
        Sink sink = new Sink();
        HookCallback[] callbacks = new HookCallback[1];
        callbacks[0] =
                callback(
                        sink,
                        new HookMethod() {
                            protected void before(HookParam p) {
                                if (p.<Integer>arg(0) == 1)
                                    assertSame(
                                            FAILURE,
                                            failure(callbacks[0], new Object[] {null, 2, null}));
                            }
                        },
                        "fail");
        assertSame(FAILURE, failure(callbacks[0], new Object[] {null, 1, null}));
        assertTrue(sink.android.get(0).contains("arg0=java.lang.Integer:2"));
        assertTrue(sink.android.get(1).contains("arg0=java.lang.Integer:1"));
    }

    @Test
    void overflowSizedCounterNeverDropsFailuresOrWraps() throws Exception {
        Sink sink = new Sink();
        HookCallback callback = callback(sink, new HookMethod() {}, "fail");
        java.lang.reflect.Field field = HookCallback.class.getDeclaredField("failureReports");
        field.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger budget =
                (java.util.concurrent.atomic.AtomicInteger) field.get(callback);
        budget.set(Integer.MAX_VALUE);
        assertSame(FAILURE, failure(callback, new Object[] {null, 0, null}));
        assertEquals(Integer.MAX_VALUE, budget.get());
        assertEquals(1, sink.android.size());
        assertEquals(1, sink.daemon.size());
        assertTrue(sink.daemon.get(0).contains("sequence=" + Integer.MAX_VALUE));
    }

    @Test
    void targetFormatterFailureStillRunsAfterAndPreservesOriginal() throws Exception {
        Sink sink = new Sink();
        final int[] after = {0};
        java.lang.reflect.Member broken =
                new java.lang.reflect.Member() {
                    public Class<?> getDeclaringClass() {
                        throw new AssertionError("formatter");
                    }

                    public String getName() {
                        throw new AssertionError("formatter");
                    }

                    public int getModifiers() {
                        return 0;
                    }

                    public boolean isSynthetic() {
                        return false;
                    }
                };
        HookCallback callback =
                new HookCallback(
                        new HookMethod() {
                            protected void after(HookParam p) {
                                after[0]++;
                            }
                        },
                        broken,
                        sink);
        callback.setBackup(
                HookOriginalFailureTest.class.getMethod("fail", int.class, Object.class));
        assertSame(FAILURE, failure(callback, new Object[] {null, 0, null}));
        assertEquals(1, after[0]);
        assertTrue(sink.android.isEmpty());
    }

    @Test
    void diagnosticPrecedesThrowingAfterAndKeepsSuppression() throws Exception {
        final Sink sink = new Sink();
        final RuntimeException original = new RuntimeException();
        final RuntimeException cleanup = new RuntimeException();
        HookCallback callback =
                callback(
                        sink,
                        new HookMethod() {
                            protected void after(HookParam p) {
                                assertEquals(1, sink.android.size());
                                assertEquals(1, sink.daemon.size());
                                p.setThrowable(original);
                                throw cleanup;
                            }
                        },
                        "concurrentFail");
        Throwable actual = failure(callback, new Object[] {null, 8, null});
        // Original invocation failure has precedence over after's attempted replacement.
        assertTrue(actual instanceof IllegalStateException);
        assertEquals(1, actual.getSuppressed().length);
        assertSame(cleanup, actual.getSuppressed()[0]);
    }

    @Test
    void concurrentFailuresAndArgumentsRemainInvocationLocal() throws Exception {
        final Sink sink = new Sink();
        final java.util.concurrent.atomic.AtomicInteger after =
                new java.util.concurrent.atomic.AtomicInteger();
        concurrentOriginals.set(0);
        final HookCallback callback =
                callback(
                        sink,
                        new HookMethod() {
                            protected void after(HookParam p) {
                                after.incrementAndGet();
                            }
                        },
                        "concurrentFail");
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(8);
        List<java.util.concurrent.Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 32; i++) {
                final int value = i;
                futures.add(
                        pool.submit(
                                new java.util.concurrent.Callable<Boolean>() {
                                    public Boolean call() {
                                        return failure(callback, new Object[] {null, value, null})
                                                instanceof IllegalStateException;
                                    }
                                }));
            }
            for (java.util.concurrent.Future<Boolean> future : futures)
                assertTrue(future.get(10, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        assertEquals(32, concurrentOriginals.get());
        assertEquals(32, after.get());
        assertEquals(32, sink.android.size());
        assertEquals(32, sink.daemon.size());
        java.util.Set<Integer> values = new java.util.HashSet<>();
        for (String line : sink.android) {
            int start =
                    line.indexOf("arg0=java.lang.Integer:") + "arg0=java.lang.Integer:".length();
            values.add(Integer.parseInt(line.substring(start, line.indexOf(' ', start))));
            assertTrue(sink.daemon.contains(line));
            assertTrue(line.length() <= 3000);
        }
        assertEquals(32, values.size());
    }

    @Test
    void unicodeMessageRespectsModifiedUtf8PipeLimit() throws Exception {
        StringBuilder source = new StringBuilder();
        for (int i = 0; i < 2000; i++) source.append("\uD83D\uDE80中\u0000");
        String result = HookOriginalFailure.boundedMessage(source.toString());
        int bytes = 0;
        for (int i = 0; i < result.length(); i++) {
            char value = result.charAt(i);
            bytes += value != 0 && value <= 0x7f ? 1 : value <= 0x7ff ? 2 : 3;
        }
        assertTrue(bytes <= 3000);
        assertTrue(result.getBytes("UTF-8").length <= 3000);
        assertTrue(result.endsWith(" [truncated]"));
        int end = result.length() - " [truncated]".length();
        assertFalse(Character.isHighSurrogate(result.charAt(end - 1)));
    }
}
