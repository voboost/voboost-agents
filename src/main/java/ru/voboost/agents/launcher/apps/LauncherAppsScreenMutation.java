package ru.voboost.agents.launcher.apps;

import java.util.Set;

/** Atomic screen-order and ownership mutation with compensating rollback. */
final class LauncherAppsScreenMutation implements LauncherAppsReconcileTransaction.ScreenMutation {
    interface ActiveGuard {
        void ensureActive();
    }

    interface OrderWriter {
        boolean write(String value);
    }

    interface OwnershipWriter {
        void replace(Set<String> value) throws Throwable;
    }

    /** Durable two-phase journaling for a screen mutation; null disables it. */
    interface PendingTransactionWriter {
        void begin(String previousOrder, Set<String> previousOwned, String nextOrder)
                throws Throwable;

        void ownershipCommitted() throws Throwable;

        void clear() throws Throwable;
    }

    private final ActiveGuard activeGuard;
    private final OrderWriter orderWriter;
    private final OwnershipWriter ownershipWriter;
    private final PendingTransactionWriter pendingWriter;
    private final String previousOrder;
    private final String nextOrder;
    private final Set<String> previousOwned;
    private final Set<String> nextOwned;

    LauncherAppsScreenMutation(
            ActiveGuard activeGuard,
            OrderWriter orderWriter,
            OwnershipWriter ownershipWriter,
            String previousOrder,
            String nextOrder,
            Set<String> previousOwned,
            Set<String> nextOwned) {
        this(
                activeGuard,
                orderWriter,
                ownershipWriter,
                null,
                previousOrder,
                nextOrder,
                previousOwned,
                nextOwned);
    }

    LauncherAppsScreenMutation(
            ActiveGuard activeGuard,
            OrderWriter orderWriter,
            OwnershipWriter ownershipWriter,
            PendingTransactionWriter pendingWriter,
            String previousOrder,
            String nextOrder,
            Set<String> previousOwned,
            Set<String> nextOwned) {
        if (activeGuard == null
                || orderWriter == null
                || ownershipWriter == null
                || previousOwned == null
                || nextOwned == null) {
            throw new IllegalArgumentException("launcher-screen-mutation-input-required");
        }
        this.activeGuard = activeGuard;
        this.orderWriter = orderWriter;
        this.ownershipWriter = ownershipWriter;
        this.pendingWriter = pendingWriter;
        this.previousOrder = previousOrder;
        this.nextOrder = nextOrder;
        this.previousOwned = previousOwned;
        this.nextOwned = nextOwned;
    }

    @Override
    public void commit() throws Throwable {
        activeGuard.ensureActive();
        if (pendingWriter != null && !same(previousOrder, nextOrder)) {
            // Record the intent before touching the OEM order so a process
            // death between the two commits is recoverable on the next start.
            pendingWriter.begin(previousOrder, previousOwned, nextOrder);
        }
        if (!same(previousOrder, nextOrder) && !orderWriter.write(nextOrder)) {
            throw new IllegalStateException("launcher-order-commit-failed");
        }
        try {
            ownershipWriter.replace(nextOwned);
        } catch (Throwable failure) {
            if (!same(previousOrder, nextOrder) && !orderWriter.write(previousOrder)) {
                failure.addSuppressed(
                        new IllegalStateException("launcher-order-compensation-failed"));
            }
            throw failure;
        }
        if (pendingWriter != null && !same(previousOrder, nextOrder)) {
            pendingWriter.ownershipCommitted();
            pendingWriter.clear();
        }
    }

    @Override
    public void restore() throws Throwable {
        Throwable failure = null;
        try {
            ownershipWriter.replace(previousOwned);
        } catch (Throwable ownershipFailure) {
            failure = ownershipFailure;
        }
        if (!same(previousOrder, nextOrder) && !orderWriter.write(previousOrder)) {
            Throwable preferenceFailure =
                    new IllegalStateException("launcher-order-compensation-failed");
            if (failure == null) failure = preferenceFailure;
            else failure.addSuppressed(preferenceFailure);
        }
        if (failure != null) throw failure;
    }

    private static boolean same(Object left, Object right) {
        return left == right || (left != null && left.equals(right));
    }
}
