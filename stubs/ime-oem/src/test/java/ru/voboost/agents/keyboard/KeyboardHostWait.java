package ru.voboost.agents.keyboard;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.robolectric.Robolectric;

/** Bounded host driver that lets queued main-thread readiness work run while waiting. */
public final class KeyboardHostWait {
    private KeyboardHostWait() {}

    public static boolean await(CountDownLatch terminal, long timeout, TimeUnit unit)
            throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        while (terminal.getCount() != 0) {
            Robolectric.flushForegroundThreadScheduler();
            long remaining = deadline - System.nanoTime();
            if (terminal.getCount() == 0) return true;
            if (remaining <= 0) return false;
            terminal.await(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(10)),
                    TimeUnit.NANOSECONDS);
        }
        return true;
    }
}
