package ru.voboost.agents.media.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MediaAppsHookErrorBreakerTest {
    @Test
    void tripsAtThreeErrorsInsideThirtySeconds() {
        final int[] trips = {0};
        MediaAppsHookErrorBreaker breaker =
                new MediaAppsHookErrorBreaker(
                        new MediaAppsHookErrorBreaker.Listener() {
                            @Override
                            public void tripped(String where, Throwable failure) {
                                trips[0]++;
                            }
                        });

        breaker.record("bind", new RuntimeException(), 1000L);
        breaker.record("click", new RuntimeException(), 2000L);
        assertFalse(breaker.isTripped());
        breaker.record("focus", new RuntimeException(), 3000L);

        assertTrue(breaker.isTripped());
        assertEquals(1, trips[0]);
        breaker.record("late", new RuntimeException(), 4000L);
        assertEquals(1, trips[0]);
    }

    @Test
    void evictsErrorsOutsideWindow() {
        MediaAppsHookErrorBreaker breaker =
                new MediaAppsHookErrorBreaker(
                        new MediaAppsHookErrorBreaker.Listener() {
                            @Override
                            public void tripped(String where, Throwable failure) {}
                        });
        breaker.record("old", new RuntimeException(), 0L);
        breaker.record("new-1", new RuntimeException(), 31_000L);
        breaker.record("new-2", new RuntimeException(), 32_000L);

        assertFalse(breaker.isTripped());
    }
}
