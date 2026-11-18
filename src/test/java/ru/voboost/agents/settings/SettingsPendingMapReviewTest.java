package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;

class SettingsPendingMapReviewTest {
    @Test
    void newSubmissionDuringAnAckCannotStrandEitherPendingRow() throws Exception {
        CountDownLatch polling = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long id, String source, String type, String payload) {}

                    @Override
                    public String takeMutationAck(long id) {
                        return null;
                    }
                });
        SettingsMutations.clearForTest();
        SettingsMutations.installSeams(
                new SettingsMutations.Clock() {
                    @Override
                    public long now() {
                        return System.currentTimeMillis();
                    }
                },
                new SettingsMutations.AckTransport() {
                    @Override
                    public String poll(long id) {
                        if (first.compareAndSet(true, false)) {
                            polling.countDown();
                            try {
                                assertTrue(resume.await(5, TimeUnit.SECONDS));
                            } catch (InterruptedException failure) {
                                throw new IllegalStateException(failure);
                            }
                        }
                        return "{}";
                    }
                });
        try {
            assertTrue(SettingsMutations.submit("checkbox", "review-a:true"));
            assertTrue(polling.await(5, TimeUnit.SECONDS));
            assertTrue(SettingsMutations.submit("checkbox", "review-b:true"));
            resume.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (SettingsMutations.inFlight("checkbox", "review-b:true")
                    && System.nanoTime() < deadline) {
                Thread.sleep(10L);
            }
            assertFalse(
                    SettingsMutations.inFlight("checkbox", "review-b:true"),
                    "ready ACK must clear the new row after the held earlier ACK");
            assertFalse(SettingsMutations.inFlight("checkbox", "review-a:true"));
        } finally {
            resume.countDown();
            SettingsMutations.clearForTest();
            AgentEvents.installNativeBridge(null);
        }
    }
}
