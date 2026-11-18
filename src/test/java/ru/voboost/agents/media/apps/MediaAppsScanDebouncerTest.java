package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class MediaAppsScanDebouncerTest {
    @Test
    void repeatedRequestsRetainOneCallbackAndUseLatestGeneration() {
        FakeQueue queue = new FakeQueue();
        final List<Long> scans = new ArrayList<>();
        MediaAppsScanDebouncer debouncer =
                new MediaAppsScanDebouncer(
                        queue,
                        new MediaAppsScanDebouncer.Listener() {
                            @Override
                            public void start(long generation) {
                                scans.add(generation);
                            }
                        });

        debouncer.request(250L);
        Runnable first = queue.pending;
        debouncer.request(250L);
        debouncer.request(250L);

        assertSame(first, queue.pending);
        assertEquals(1, queue.pendingCount());
        queue.runPending();
        assertEquals(java.util.Collections.singletonList(3L), scans);
    }

    @Test
    void stopRemovesPendingCallbackAndRejectsLateDispatch() {
        FakeQueue queue = new FakeQueue();
        final List<Long> scans = new ArrayList<>();
        MediaAppsScanDebouncer debouncer =
                new MediaAppsScanDebouncer(
                        queue,
                        new MediaAppsScanDebouncer.Listener() {
                            @Override
                            public void start(long generation) {
                                scans.add(generation);
                            }
                        });
        debouncer.request(250L);
        Runnable stale = queue.pending;

        debouncer.stop();
        stale.run();

        assertTrue(scans.isEmpty());
        assertEquals(0, queue.pendingCount());
    }

    private static final class FakeQueue implements MediaAppsScanDebouncer.CallbackQueue {
        Runnable pending;

        @Override
        public void remove(Runnable callback) {
            if (pending == callback) pending = null;
        }

        @Override
        public void post(Runnable callback, long delayMs) {
            pending = callback;
        }

        int pendingCount() {
            return pending == null ? 0 : 1;
        }

        void runPending() {
            Runnable callback = pending;
            pending = null;
            callback.run();
        }
    }
}
