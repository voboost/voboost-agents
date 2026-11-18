package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsReconcileTransactionTest {
    @Test
    void baseLaterScreenFailureRestoresEarlierScreenInReverse() {
        assertLaterScreenFailureCompensates("base");
    }

    @Test
    void nxpLaterScreenFailureRestoresEarlierScreenInReverse() {
        assertLaterScreenFailureCompensates("nxp");
    }

    @Test
    void reloadFailureRestoresEveryCommittedScreenAndOldProjection() {
        final List<String> events = new ArrayList<>();
        List<LauncherAppsReconcileTransaction.ScreenMutation> screens =
                Arrays.<LauncherAppsReconcileTransaction.ScreenMutation>asList(
                        mutation(events, "screen-0", false), mutation(events, "screen-1", false));

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherAppsReconcileTransaction.execute(
                                screens,
                                new LauncherAppsReconcileTransaction.Projection() {
                                    @Override
                                    public void publish() {
                                        events.add("reload-new");
                                        throw new IllegalStateException("reload-failed");
                                    }

                                    @Override
                                    public void restore() {
                                        events.add("reload-old");
                                    }
                                });
                    }
                });

        assertEquals(
                Arrays.asList(
                        "commit-screen-0",
                        "commit-screen-1",
                        "reload-new",
                        "restore-screen-1",
                        "restore-screen-0",
                        "reload-old"),
                events);
    }

    private static void assertLaterScreenFailureCompensates(String family) {
        final List<String> events = new ArrayList<>();
        List<LauncherAppsReconcileTransaction.ScreenMutation> screens =
                Arrays.<LauncherAppsReconcileTransaction.ScreenMutation>asList(
                        mutation(events, family + "-screen-0", false),
                        mutation(events, family + "-screen-1", true));

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherAppsReconcileTransaction.execute(
                                screens,
                                new LauncherAppsReconcileTransaction.Projection() {
                                    @Override
                                    public void publish() {
                                        events.add("unexpected-publish");
                                    }

                                    @Override
                                    public void restore() {
                                        events.add("restore-projection");
                                    }
                                });
                    }
                });

        assertEquals(
                Arrays.asList(
                        "commit-" + family + "-screen-0",
                        "commit-" + family + "-screen-1",
                        "restore-" + family + "-screen-1",
                        "restore-" + family + "-screen-0",
                        "restore-projection"),
                events);
    }

    private static LauncherAppsReconcileTransaction.ScreenMutation mutation(
            final List<String> events, final String name, final boolean fail) {
        return new LauncherAppsReconcileTransaction.ScreenMutation() {
            @Override
            public void commit() {
                events.add("commit-" + name);
                if (fail) throw new IllegalStateException("commit-failed");
            }

            @Override
            public void restore() {
                events.add("restore-" + name);
            }
        };
    }
}
