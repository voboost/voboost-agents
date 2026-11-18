package ru.voboost.agents.vehicle.drive.outing;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Two option rows, with bounded acknowledgement waits and no idle timer. */
final class VehicleDriveOutingMutationTracker implements BiConsumer<String, String>, AutoCloseable {
    interface Host {
        long now();

        long emit(String key, String value);

        String poll(long request);

        boolean confirm(String acknowledgement);

        void schedule(Runnable action);

        void cancel(Runnable action);

        void finished(boolean confirmed);
    }

    private static final long TIMEOUT_MS = 10_000L;
    private final Host host;
    private final Map<String, Pending> pending = new HashMap<>();
    private boolean closed;
    private boolean scheduled;
    private final Runnable tick =
            new Runnable() {
                @Override
                public void run() {
                    poll();
                }
            };

    VehicleDriveOutingMutationTracker(Host host) {
        this.host = host;
    }

    @Override
    public synchronized void accept(String key, String value) {
        if (closed) throw new IllegalStateException("outing-mutations-closed");
        if (!"exit-target".equals(key) && !"above-speed".equals(key)) {
            throw new IllegalArgumentException("outing-option-unknown");
        }
        long request = host.emit(key, value);
        if (request < 0L) throw new IllegalStateException("outing-canonical-submission-rejected");
        pending.put(key, new Pending(request, host.now() + TIMEOUT_MS));
        schedule();
    }

    private void schedule() {
        if (!closed && !scheduled && !pending.isEmpty()) {
            scheduled = true;
            try {
                host.schedule(tick);
            } catch (RuntimeException failure) {
                scheduled = false;
                pending.clear();
                throw failure;
            }
        }
    }

    private void poll() {
        final Map<String, Pending> snapshot;
        synchronized (this) {
            scheduled = false;
            if (closed) return;
            snapshot = new HashMap<>(pending);
        }
        for (Map.Entry<String, Pending> row : snapshot.entrySet()) {
            Pending operation = row.getValue();
            String acknowledgement = host.poll(operation.request);
            if (acknowledgement == null && host.now() < operation.deadline) continue;
            synchronized (this) {
                if (closed) return;
                if (pending.get(row.getKey()) != operation) continue;
                pending.remove(row.getKey());
            }
            // Confirmation takes the runtime controller lock and may stop this tracker.
            // Never hold the tracker monitor while entering the runtime controller.
            boolean confirmed = acknowledgement != null && host.confirm(acknowledgement);
            synchronized (this) {
                if (closed) return;
            }
            host.finished(confirmed);
        }
        synchronized (this) {
            schedule();
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        pending.clear();
        host.cancel(tick);
        scheduled = false;
    }

    private static final class Pending {
        final long request;
        final long deadline;

        Pending(long request, long deadline) {
            this.request = request;
            this.deadline = deadline;
        }
    }
}
