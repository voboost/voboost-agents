package ru.voboost.agents.media.apps;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import ru.voboost.agents.*;

/** Three hook callback errors within 30 seconds trip one local agent side. */
final class MediaAppsHookErrorBreaker {
    interface Listener {
        void tripped(String where, Throwable failure);
    }

    private static final int ERROR_LIMIT = 3;
    private static final long ERROR_WINDOW_MS = 30_000L;

    private final List<Long> errors = new ArrayList<>();
    private final Listener listener;
    private boolean tripped;

    MediaAppsHookErrorBreaker(Listener listener) {
        if (listener == null) throw new IllegalArgumentException("breaker-listener-required");
        this.listener = listener;
    }

    synchronized void record(String where, Throwable failure, long nowMs) {
        if (tripped) return;
        errors.add(nowMs);
        Iterator<Long> iterator = errors.iterator();
        while (iterator.hasNext()) {
            if (iterator.next() < nowMs - ERROR_WINDOW_MS) iterator.remove();
        }
        if (errors.size() < ERROR_LIMIT) return;
        tripped = true;
        listener.tripped(where, failure);
    }

    synchronized boolean isTripped() {
        return tripped;
    }
}
