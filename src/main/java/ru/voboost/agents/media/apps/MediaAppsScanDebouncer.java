package ru.voboost.agents.media.apps;

/** Coalesces package-change scan callbacks while retaining a monotonic scan generation. */
final class MediaAppsScanDebouncer {
    interface CallbackQueue {
        void remove(Runnable callback);

        void post(Runnable callback, long delayMs);
    }

    interface Listener {
        void start(long generation);
    }

    private final CallbackQueue queue;
    private final Listener listener;
    private final Runnable callback;

    private long generation;
    private boolean stopped;

    MediaAppsScanDebouncer(CallbackQueue queue, Listener listener) {
        if (queue == null || listener == null) {
            throw new IllegalArgumentException("media-scan-debouncer-input-required");
        }
        this.queue = queue;
        this.listener = listener;
        this.callback =
                new Runnable() {
                    @Override
                    public void run() {
                        dispatch();
                    }
                };
    }

    synchronized long request(long delayMs) {
        if (stopped) return generation;
        generation++;
        queue.remove(callback);
        queue.post(callback, Math.max(0L, delayMs));
        return generation;
    }

    synchronized long generation() {
        return generation;
    }

    synchronized void stop() {
        if (stopped) return;
        stopped = true;
        queue.remove(callback);
    }

    private void dispatch() {
        long current;
        synchronized (this) {
            if (stopped) return;
            current = generation;
        }
        listener.start(current);
    }
}
