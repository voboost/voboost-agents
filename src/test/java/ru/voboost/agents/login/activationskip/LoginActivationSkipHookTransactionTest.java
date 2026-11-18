package ru.voboost.agents.login.activationskip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

class LoginActivationSkipHookTransactionTest {
    @Test
    void partialInstallRollsBackCleanupHooksInReverse() throws Exception {
        final List<String> events = new ArrayList<>();
        LoginActivationSkipHookTransaction.InstallFailure failure =
                assertThrows(
                        LoginActivationSkipHookTransaction.InstallFailure.class,
                        new Executable() {
                            @Override
                            public void execute() throws Throwable {
                                LoginActivationSkipHookTransaction.install(
                                        installer(events, "checkActive"), requests());
                            }
                        });

        assertEquals(
                Arrays.asList(
                        "install:onStop",
                        "install:onDestroy",
                        "install:checkActive",
                        "unhook:onDestroy",
                        "unhook:onStop"),
                events);
        assertEquals(2, failure.installedBeforeFailure());
        assertNull(failure.pendingCleanup());
    }

    @Test
    void successfulCloseUnhooksDecisionFirstAndIsIdempotent() throws Exception {
        final List<String> events = new ArrayList<>();
        LoginActivationSkipHookTransaction transaction =
                LoginActivationSkipHookTransaction.install(installer(events, null), requests());

        transaction.close();
        transaction.close();

        assertEquals(
                Arrays.asList(
                        "install:onStop",
                        "install:onDestroy",
                        "install:checkActive",
                        "unhook:checkActive",
                        "unhook:onDestroy",
                        "unhook:onStop"),
                events);
        assertTrue(transaction.isClosed());
    }

    @Test
    void failedCleanupRemainsOwnedAndCanBeRetried() throws Exception {
        final List<String> events = new ArrayList<>();
        final RetryHandle stop = new RetryHandle("onStop", events, false);
        final RetryHandle destroy = new RetryHandle("onDestroy", events, true);
        final RetryHandle decision = new RetryHandle("checkActive", events, false);
        LoginActivationSkipHookTransaction transaction =
                LoginActivationSkipHookTransaction.install(
                        new LoginActivationSkipHookTransaction.Installer() {
                            @Override
                            public HookHandle install(Member member, HookMethod callback) {
                                events.add("install:" + member.getName());
                                if ("onStop".equals(member.getName())) return stop;
                                if ("onDestroy".equals(member.getName())) return destroy;
                                return decision;
                            }
                        },
                        requests());

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        transaction.close();
                    }
                });
        assertFalse(transaction.isClosed());
        transaction.close();

        assertTrue(transaction.isClosed());
        assertEquals(2, destroy.unhookAttempts);
        assertEquals(1, decision.unhookAttempts);
        assertEquals(1, stop.unhookAttempts);
    }

    private static LoginActivationSkipHookTransaction.Installer installer(
            final List<String> events, final String failedName) {
        return new LoginActivationSkipHookTransaction.Installer() {
            @Override
            public HookHandle install(Member member, HookMethod callback) {
                String name = member.getName();
                events.add("install:" + name);
                return new RetryHandle(
                        name, events, name.equals(failedName), name.equals(failedName));
            }
        };
    }

    private static List<LoginActivationSkipHookTransaction.Request> requests() throws Exception {
        return Arrays.asList(request("onStop"), request("onDestroy"), request("checkActive"));
    }

    private static LoginActivationSkipHookTransaction.Request request(String name)
            throws Exception {
        return new LoginActivationSkipHookTransaction.Request(
                LoginActivationSkipHookTransactionTest.class.getDeclaredMethod(name),
                new HookMethod() {});
    }

    private static void onStop() {}

    private static void onDestroy() {}

    private static void checkActive() {}

    private static final class RetryHandle implements HookHandle {
        final String name;
        final List<String> events;
        final boolean failFirstUnhook;
        int unhookAttempts;
        boolean live;

        RetryHandle(String name, List<String> events, boolean failFirstUnhook) {
            this(name, events, failFirstUnhook, false);
        }

        RetryHandle(
                String name,
                List<String> events,
                boolean failFirstUnhook,
                boolean initiallyNotInstalled) {
            this.name = name;
            this.events = events;
            this.failFirstUnhook = failFirstUnhook;
            this.live = !initiallyNotInstalled;
        }

        @Override
        public boolean installed() {
            return live;
        }

        @Override
        public void unhook() {
            unhookAttempts++;
            events.add("unhook:" + name);
            if (failFirstUnhook && unhookAttempts == 1) {
                throw new IllegalStateException("synthetic cleanup failure");
            }
            live = false;
        }
    }
}
