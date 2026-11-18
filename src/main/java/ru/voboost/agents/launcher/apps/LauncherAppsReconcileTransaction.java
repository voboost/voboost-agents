package ru.voboost.agents.launcher.apps;

import java.util.ArrayList;
import java.util.List;

/** Bounded all-or-nothing commit for account/screen launcher state and its visible projection. */
final class LauncherAppsReconcileTransaction {
    interface ScreenMutation {
        void commit() throws Throwable;

        void restore() throws Throwable;
    }

    interface Projection {
        void publish() throws Throwable;

        void restore() throws Throwable;
    }

    static void execute(List<ScreenMutation> mutations, Projection projection) throws Throwable {
        if (mutations == null || projection == null) {
            throw new IllegalArgumentException("launcher-transaction-input-required");
        }
        List<ScreenMutation> committed = new ArrayList<>();
        try {
            for (ScreenMutation mutation : mutations) {
                if (mutation == null) throw new IllegalArgumentException("null-screen-mutation");
                try {
                    mutation.commit();
                } catch (Throwable failure) {
                    try {
                        mutation.restore();
                    } catch (Throwable compensationFailure) {
                        failure.addSuppressed(compensationFailure);
                    }
                    throw failure;
                }
                committed.add(mutation);
            }
            projection.publish();
        } catch (Throwable failure) {
            for (int index = committed.size() - 1; index >= 0; index--) {
                try {
                    committed.get(index).restore();
                } catch (Throwable compensationFailure) {
                    failure.addSuppressed(compensationFailure);
                }
            }
            try {
                projection.restore();
            } catch (Throwable compensationFailure) {
                failure.addSuppressed(compensationFailure);
            }
            throw failure;
        }
    }

    private LauncherAppsReconcileTransaction() {}
}
