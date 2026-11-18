package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;

import org.junit.jupiter.api.Test;

/**
 * JVM tails for {@link StartupTapCounter}: the burst fires exactly on the
 * fifth tap inside the 500 ms window, a slower tap resets the burst, and the
 * counter re-arms for the next gesture.
 */
class StartupTapCounterTest {

    private static final class ScriptedClock implements StartupTapCounter.Clock {
        private final Deque<Long> ticks = new ArrayDeque<>();
        private long now;

        @Override
        public long now() {
            if (!ticks.isEmpty()) {
                return ticks.poll();
            }
            return now;
        }

        void advanceTo(long value) {
            now = value;
        }

        void enqueue(long... values) {
            for (long value : values) {
                ticks.add(value);
            }
        }
    }

    @Test
    void firesExactlyOnTheFifthTapInsideTheWindow() {
        ScriptedClock clock = new ScriptedClock();
        StartupTapCounter counter = new StartupTapCounter(5, 500L, clock);
        clock.enqueue(0L, 400L, 800L, 1200L, 1600L);
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertTrue(counter.tap(), "the fifth in-window tap completes the gesture");
    }

    @Test
    void aTapAfterTheWindowResetsTheBurst() {
        ScriptedClock clock = new ScriptedClock();
        StartupTapCounter counter = new StartupTapCounter(5, 500L, clock);
        // Four quick taps, a 3-second pause, then one more: the fifth tap
        // must NOT fire — the burst restarted at the slow tap.
        clock.enqueue(0L, 100L, 200L, 300L, 3_000L, 3_100L);
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertFalse(counter.tap(), "a tap after the window resets the burst");
        assertEquals(1, counter.pendingCount());
    }

    @Test
    void theBoundaryGapStillCountsAsOneBurst() {
        ScriptedClock clock = new ScriptedClock();
        StartupTapCounter counter = new StartupTapCounter(3, 500L, clock);
        // Gap exactly == window is still within the burst (reset is strict
        // greater-than), mirroring the stock sendEmptyMessageDelayed(500).
        clock.enqueue(0L, 500L, 1_000L);
        assertFalse(counter.tap());
        assertFalse(counter.tap());
        assertTrue(counter.tap());
    }

    @Test
    void reArmsImmediatelyForTheNextGesture() {
        ScriptedClock clock = new ScriptedClock();
        StartupTapCounter counter = new StartupTapCounter(2, 500L, clock);
        clock.enqueue(0L, 100L, 200L, 300L);
        assertFalse(counter.tap());
        assertTrue(counter.tap());
        assertFalse(counter.tap(), "a fresh burst starts at one after firing");
        assertTrue(counter.tap(), "the next in-window pair fires again");
    }

    @Test
    void constructorRejectsInvalidArguments() {
        final ScriptedClock clock = new ScriptedClock();
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new StartupTapCounter(0, 500L, clock);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new StartupTapCounter(5, 0L, clock);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        new StartupTapCounter(5, 500L, null);
                    }
                });
    }
}
