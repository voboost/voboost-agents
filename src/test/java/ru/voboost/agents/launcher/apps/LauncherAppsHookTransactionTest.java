package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Member;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;

class LauncherAppsHookTransactionTest {
    @Test
    void malformedRequestsAndInstallTransactionsAreRejectedBeforeOwnership() throws Exception {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsHookTransaction.Request(null, new HookMethod() {});
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        new LauncherAppsHookTransaction.Request(
                                LauncherAppsHookTransactionTest.class.getDeclaredMethod("first"),
                                null);
                    }
                });
        assertInstallRejected(null, Arrays.asList(request("first")));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherAppsHookTransaction.install(
                                new LauncherAppsHookTransaction.Installer() {
                                    @Override
                                    public HookHandle install(Member member, HookMethod callback) {
                                        return null;
                                    }
                                },
                                Arrays.asList(request("first")));
                    }
                });
        assertInstallRejected(
                new LauncherAppsHookTransaction.Installer() {
                    @Override
                    public HookHandle install(Member member, HookMethod callback) {
                        return handle(member.getName(), new ArrayList<String>(), true);
                    }
                },
                new ArrayList<LauncherAppsHookTransaction.Request>());
    }

    private static void assertInstallRejected(
            final LauncherAppsHookTransaction.Installer installer,
            final List<LauncherAppsHookTransaction.Request> requests) {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsHookTransaction.install(installer, requests);
                    }
                });
    }

    @Test
    void fatalInstallEscapesAfterReverseCleanupWithCleanupFailureSuppressed() throws Exception {
        final List<String> events = new ArrayList<>();
        final ThreadDeath fatal = new ThreadDeath();
        final RetryableHandle first = new RetryableHandle("first", events);
        first.failuresRemaining = 1;

        ThreadDeath escaped =
                assertThrows(
                        ThreadDeath.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                LauncherAppsHookTransaction.install(
                                        new LauncherAppsHookTransaction.Installer() {
                                            @Override
                                            public HookHandle install(
                                                    Member member, HookMethod callback) {
                                                if ("first".equals(member.getName())) return first;
                                                throw fatal;
                                            }
                                        },
                                        Arrays.asList(request("first"), request("second")));
                            }
                        });

        assertSame(fatal, escaped);
        assertEquals(Arrays.asList("unhook:first"), events);
        assertEquals(1, escaped.getSuppressed().length);
    }

    @Test
    void fatalUnhookRemainsPrimaryAfterAllHandlesAreAttempted() throws Exception {
        final List<String> events = new ArrayList<>();
        final ThreadDeath fatal = new ThreadDeath();
        LauncherAppsHookTransaction transaction =
                LauncherAppsHookTransaction.install(
                        new LauncherAppsHookTransaction.Installer() {
                            @Override
                            public HookHandle install(Member member, HookMethod callback) {
                                return "second".equals(member.getName())
                                        ? new FatalHandle("second", events, fatal)
                                        : handle(member.getName(), events, true);
                            }
                        },
                        Arrays.asList(request("first"), request("second")));

        ThreadDeath escaped =
                assertThrows(
                        ThreadDeath.class,
                        new Executable() {
                            @Override
                            public void execute() {
                                transaction.close();
                            }
                        });

        assertSame(fatal, escaped);
        assertEquals(Arrays.asList("unhook:second", "unhook:first"), events);
    }

    @Test
    void partialInstallUnwindsInReverseOrder() throws Exception {
        final List<String> events = new ArrayList<>();
        List<LauncherAppsHookTransaction.Request> requests =
                Arrays.asList(request("first"), request("second"), request("third"));

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsHookTransaction.install(
                                new LauncherAppsHookTransaction.Installer() {
                                    @Override
                                    public HookHandle install(Member member, HookMethod callback) {
                                        String name = member.getName();
                                        events.add("install:" + name);
                                        return handle(name, events, !"third".equals(name));
                                    }
                                },
                                requests);
                    }
                });

        assertEquals(
                Arrays.asList(
                        "install:first",
                        "install:second",
                        "install:third",
                        "unhook:second",
                        "unhook:first"),
                events);
    }

    @Test
    void closeIsIdempotentAndUnhooksInReverseOrder() throws Exception {
        final List<String> events = new ArrayList<>();
        LauncherAppsHookTransaction transaction =
                LauncherAppsHookTransaction.install(
                        new LauncherAppsHookTransaction.Installer() {
                            @Override
                            public HookHandle install(Member member, HookMethod callback) {
                                String name = member.getName();
                                events.add("install:" + name);
                                return handle(name, events, true);
                            }
                        },
                        Arrays.asList(request("first"), request("second")));

        transaction.close();
        transaction.close();

        assertEquals(
                Arrays.asList("install:first", "install:second", "unhook:second", "unhook:first"),
                events);
    }

    @Test
    void failedUnhookRemainsRetryableUntilConfirmedRemoved() throws Exception {
        final List<String> events = new ArrayList<>();
        final RetryableHandle first = new RetryableHandle("first", events);
        final RetryableHandle second = new RetryableHandle("second", events);
        second.failuresRemaining = 1;
        LauncherAppsHookTransaction transaction =
                LauncherAppsHookTransaction.install(
                        new LauncherAppsHookTransaction.Installer() {
                            @Override
                            public HookHandle install(Member member, HookMethod callback) {
                                return "first".equals(member.getName()) ? first : second;
                            }
                        },
                        Arrays.asList(request("first"), request("second")));

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        transaction.close();
                    }
                });
        assertTrue(second.installed());
        assertEquals(1, transaction.handles().size());

        transaction.close();
        transaction.close();
        assertEquals(Arrays.asList("unhook:second", "unhook:first", "unhook:second"), events);
        assertEquals(0, transaction.handles().size());
    }

    @Test
    void partialInstallRetainsFailedCleanupHandleForLifecycleStop() throws Exception {
        final List<String> events = new ArrayList<>();
        final RetryableHandle first = new RetryableHandle("first", events);
        first.failuresRemaining = 1;

        LauncherAppsHookTransaction.InstallCleanupPending failure =
                assertThrows(
                        LauncherAppsHookTransaction.InstallCleanupPending.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                LauncherAppsHookTransaction.install(
                                        new LauncherAppsHookTransaction.Installer() {
                                            @Override
                                            public HookHandle install(
                                                    Member member, HookMethod callback) {
                                                if ("first".equals(member.getName())) return first;
                                                return handle(member.getName(), events, false);
                                            }
                                        },
                                        Arrays.asList(request("first"), request("second")));
                            }
                        });

        assertTrue(first.installed());
        assertEquals(1, failure.transaction().handles().size());
        failure.transaction().close();
        assertEquals(0, failure.transaction().handles().size());
    }

    private static LauncherAppsHookTransaction.Request request(String method) throws Exception {
        return new LauncherAppsHookTransaction.Request(
                LauncherAppsHookTransactionTest.class.getDeclaredMethod(method),
                new HookMethod() {});
    }

    private static HookHandle handle(
            final String name, final List<String> events, final boolean installed) {
        return new HookHandle() {
            private boolean live = installed;

            @Override
            public boolean installed() {
                return live;
            }

            @Override
            public void unhook() {
                if (!live) return;
                live = false;
                events.add("unhook:" + name);
            }
        };
    }

    private static final class RetryableHandle implements HookHandle {
        final String name;
        final List<String> events;
        boolean live = true;
        int failuresRemaining;

        RetryableHandle(String name, List<String> events) {
            this.name = name;
            this.events = events;
        }

        @Override
        public boolean installed() {
            return live;
        }

        @Override
        public void unhook() {
            if (!live) return;
            events.add("unhook:" + name);
            if (failuresRemaining > 0) {
                failuresRemaining--;
                throw new IllegalStateException("synthetic-unhook-failure");
            }
            live = false;
        }
    }

    private static final class FatalHandle implements HookHandle {
        final String name;
        final List<String> events;
        final ThreadDeath fatal;

        FatalHandle(String name, List<String> events, ThreadDeath fatal) {
            this.name = name;
            this.events = events;
            this.fatal = fatal;
        }

        @Override
        public boolean installed() {
            return true;
        }

        @Override
        public void unhook() {
            events.add("unhook:" + name);
            throw fatal;
        }
    }

    private static void first() {}

    private static void second() {}

    private static void third() {}
}
