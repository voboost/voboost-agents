package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class FontCyrillicReadDiagnosticsTest {
    private static void read(InputStream input) throws Exception {
        Method method =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "readBoundedFont", InputStream.class);
        method.setAccessible(true);
        try {
            method.invoke(null, input);
        } catch (InvocationTargetException failure) {
            throw (Exception) failure.getCause();
        }
    }

    @Test
    void blockedOpenReadAndCloseExposeOnlyTheirUnreturnedOperation() throws Exception {
        for (final String blocked : new String[] {"open", "read", "close"}) {
            final List<String> events = new CopyOnWriteArrayList<>();
            final CountDownLatch entered = new CountDownLatch(1);
            final CountDownLatch release = new CountDownLatch(1);
            final CountDownLatch done = new CountDownLatch(1);
            final java.util.concurrent.atomic.AtomicReference<Throwable> error =
                    new java.util.concurrent.atomic.AtomicReference<>();
            Thread worker =
                    new Thread(
                            new Runnable() {
                                public void run() {
                                    try {
                                        InputStream input =
                                                FontCyrillicReadDiagnostics.open(
                                                        new FontCyrillicReadDiagnostics.Source() {
                                                            public InputStream open()
                                                                    throws IOException {
                                                                if (blocked.equals("open"))
                                                                    waitHere();
                                                                return new ByteArrayInputStream(
                                                                        new byte[] {1}) {
                                                                    public synchronized int read(
                                                                            byte[] bytes,
                                                                            int offset,
                                                                            int length) {
                                                                        if (blocked.equals("read"))
                                                                            waitHere();
                                                                        return super.read(
                                                                                bytes, offset,
                                                                                length);
                                                                    }

                                                                    public void close() {
                                                                        if (blocked.equals("close"))
                                                                            waitHere();
                                                                    }
                                                                };
                                                            }

                                                            private void waitHere() {
                                                                entered.countDown();
                                                                try {
                                                                    assertTrue(
                                                                            release.await(
                                                                                    3,
                                                                                    TimeUnit
                                                                                            .SECONDS));
                                                                } catch (
                                                                        InterruptedException
                                                                                failure) {
                                                                    throw new AssertionError(
                                                                            failure);
                                                                }
                                                            }
                                                        },
                                                        new FontCyrillicReadDiagnostics.Sink() {
                                                            public void emit(
                                                                    String operation,
                                                                    String outcome,
                                                                    int id,
                                                                    String type) {
                                                                events.add(
                                                                        operation + ":" + outcome);
                                                            }
                                                        },
                                                        1);
                                        read(input);
                                    } catch (Throwable failure) {
                                        error.set(failure);
                                    } finally {
                                        done.countDown();
                                    }
                                }
                            });
            worker.start();
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertEquals(blocked + ":enter", events.get(events.size() - 1));
            release.countDown();
            assertTrue(done.await(3, TimeUnit.SECONDS));
            assertNull(error.get());
            assertEquals(
                    java.util.Arrays.asList(
                            "open:enter",
                            "open:returned",
                            "read:enter",
                            "read:returned",
                            "close:enter",
                            "close:returned"),
                    events);
        }
    }

    @Test
    void readAndCloseFailuresKeepOriginalPrimaryAndSuppressedExceptions() throws Exception {
        final IOException primary = new IOException("private source");
        final IOException close = new IOException("private close");
        final List<String> events = new CopyOnWriteArrayList<>();
        InputStream input =
                FontCyrillicReadDiagnostics.open(
                        new FontCyrillicReadDiagnostics.Source() {
                            public InputStream open() {
                                return new InputStream() {
                                    public int read() throws IOException {
                                        throw primary;
                                    }

                                    public void close() throws IOException {
                                        throw close;
                                    }
                                };
                            }
                        },
                        new FontCyrillicReadDiagnostics.Sink() {
                            public void emit(
                                    String operation, String outcome, int id, String error) {
                                events.add(operation + ":" + outcome + ":" + error);
                                assertFalse(error.contains("private"));
                            }
                        },
                        1);
        assertSame(
                primary,
                assertThrows(
                        IOException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            public void execute() throws Throwable {
                                read(input);
                            }
                        }));
        assertArrayEquals(new Throwable[] {close}, primary.getSuppressed());
        assertTrue(events.contains("read:failure:java.io.IOException"));
        assertTrue(events.contains("close:failure:java.io.IOException"));
    }
}
