package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

/**
 * JVM coverage tails for {@link KeyboardRuAgent}: the startup-drain contract
 * in stop() — the interrupt escalation while a worker still holds startup and
 * the bounded wait deadline after the drain window expires.
 */
class KeyboardRuStartupDrainTailsTest {

    @Test
    void anInterruptedStopEscalatesWhileStartupIsStillInFlight() throws Exception {
        final CountDownLatch stopEntered = new CountDownLatch(1);
        final AtomicReference<Throwable> escalation = new AtomicReference<>();
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        set(agent, "startupInFlight", Boolean.TRUE);
        // Prove the drain blocks: without releasing startupInFlight the stop
        // parks in the bounded wait.
        final Object lock = field(agent, "lifecycleLock");
        Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                stopEntered.countDown();
                                try {
                                    agent.stop();
                                } catch (Throwable failure) {
                                    escalation.set(failure);
                                }
                            }
                        });
        stopper.start();
        assertTrue(stopEntered.await(3, TimeUnit.SECONDS));
        // Give the stopper time to enter awaitStartupDrain's wait, then
        // interrupt: the interrupted branch re-interrupts the thread and
        // escalates with keyboard-ru-startup-cleanup-interrupted.
        Thread.sleep(150);
        synchronized (lock) {
            lock.notifyAll();
        }
        stopper.interrupt();
        stopper.join(TimeUnit.SECONDS.toMillis(5));
        assertTrue(
                escalation.get() instanceof IllegalStateException,
                "the interrupted drain escalates, got " + escalation.get());
        assertTrue(
                escalation.get().getMessage().contains("keyboard-ru-startup-cleanup-interrupted"),
                escalation.get().getMessage());
        assertTrue(stopper.isInterrupted(), "the thread keeps its interrupt flag restored");
        cleanup(agent);
    }

    @Test
    void anUnreleasedStartupSurfacesTheBoundedCleanupDeadline() throws Exception {
        final AtomicReference<Throwable> escalation = new AtomicReference<>();
        final KeyboardRuAgent agent = new KeyboardRuAgent();
        set(agent, "startupInFlight", Boolean.TRUE);
        // No interrupt, no release: the drain must hit its 5s deadline and
        // escalate with keyboard-ru-startup-cleanup-pending.
        Thread stopper =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    agent.stop();
                                } catch (Throwable failure) {
                                    escalation.set(failure);
                                }
                            }
                        });
        long startedAt = System.currentTimeMillis();
        stopper.start();
        stopper.join(TimeUnit.SECONDS.toMillis(10));
        long waited = System.currentTimeMillis() - startedAt;
        assertTrue(waited >= 4500, "the deadline escalation is not premature: " + waited + "ms");
        assertTrue(
                escalation.get() instanceof IllegalStateException,
                "the bounded drain escalates, got " + escalation.get());
        assertTrue(
                escalation.get().getMessage().contains("keyboard-ru-startup-cleanup-pending"),
                escalation.get().getMessage());
        cleanup(agent);
    }

    private static void set(Object owner, String name, Object value) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void cleanup(KeyboardRuAgent agent) throws Exception {
        // Restore the fixture so other suites see a pristine agent.
        set(agent, "startupInFlight", Boolean.FALSE);
        synchronized (field(agent, "lifecycleLock")) {
            field(agent, "lifecycleLock").notifyAll();
        }
    }
}
