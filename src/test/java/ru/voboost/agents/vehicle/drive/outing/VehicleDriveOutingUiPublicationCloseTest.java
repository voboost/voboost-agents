package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Events;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * Regression for the outing publication lifecycle: a captured editor
 * callback must not resurrect a closed publication nor replace a newer
 * replacement mount. Reconstructed from the 2026-09-22 ui-registry research
 * probe (plans/2026-09-22-17-49-research-ui-registry.md): the editor
 * consumer kept republishing through its own handle after the registration
 * was closed, and the old handle was able to remove the replacement's
 * mount. Anonymous classes only (test-source dex convention).
 */
class VehicleDriveOutingUiPublicationCloseTest {

    private static final String OWNER = VehicleDriveOutingAgent.AGENT_ID;

    /** Recording submitter counting accepted editor submissions. */
    private static final class CountingSubmitter
            implements java.util.function.BiConsumer<String, String> {
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public void accept(String key, String value) {
            calls.incrementAndGet();
        }
    }

    @Test
    void capturedCallbackDoesNotResurrectClosedPublication() throws Exception {
        final AgentUi ui = AgentUi.forOwner(OWNER);
        final CountingSubmitter applier = new CountingSubmitter();

        // The barrier listener is parked IN FRONT of the old publication and
        // armed only around the racing emit: the sequential control emit
        // passes straight through, the racing emit freezes mid-delivery
        // before the old editor consumer runs.
        final CountDownLatch captured = new CountDownLatch(1);
        final CountDownLatch resume = new CountDownLatch(1);
        final AtomicBoolean armed = new AtomicBoolean(false);
        final Registration barrier =
                Events.get()
                        .on(
                                OWNER,
                                VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY,
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        if (!armed.get()) {
                                            return;
                                        }
                                        captured.countDown();
                                        try {
                                            if (!resume.await(5, TimeUnit.SECONDS)) {
                                                throw new AssertionError("resume timeout");
                                            }
                                        } catch (InterruptedException e) {
                                            throw new RuntimeException(e);
                                        }
                                    }
                                });

        final Registration old;
        try {
            old =
                    VehicleDriveOutingUiPublication.publish(
                            ui, VehicleDriveOutingPolicyConfig.original(), applier);

            // Sequential control: a regular edit applies and keeps one mount.
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "previous");
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.SAVE_KEY, "click");
            assertEquals(1, applier.calls.get());
            assertEquals(1, State.get().latest().size());

            final AtomicReference<Throwable> emitFailure = new AtomicReference<>();
            final Thread emitter =
                    new Thread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        Events.get()
                                                .emit(
                                                        OWNER,
                                                        VehicleDriveOutingEditorPanel
                                                                .EXIT_TARGET_KEY,
                                                        "previous");
                                    } catch (Throwable t) {
                                        emitFailure.set(t);
                                    }
                                }
                            });
            try {
                armed.set(true);
                emitter.start();
                if (!captured.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("emit did not reach the barrier");
                }

                // While the old callback is in flight: close, publish a
                // replacement. The captured old callback must stay inert.
                old.close();
                assertTrue(State.get().latest().isEmpty(), "close_removed_mount");
                final Registration replacement =
                        VehicleDriveOutingUiPublication.publish(
                                ui, VehicleDriveOutingPolicyConfig.original(), applier);
                try {
                    final List<Mount> mounts = State.get().latest();
                    assertEquals(1, mounts.size());
                    final Mount replacementMount = mounts.get(0);

                    resume.countDown();
                    emitter.join(5000);
                    assertFalse(emitter.isAlive(), "emit thread must finish");
                    if (emitFailure.get() != null) {
                        throw new AssertionError(emitFailure.get());
                    }

                    // The captured callback of the CLOSED publication must be inert.
                    final List<Mount> after = State.get().latest();
                    assertEquals(1, applier.calls.get(), "old applier must not run after close");
                    assertEquals(1, after.size(), "replacement mount must survive");
                    assertSame(
                            replacementMount,
                            after.get(0),
                            "replacement identity must be preserved");

                    // The live replacement still edits normally.
                    Events.get()
                            .emit(
                                    OWNER,
                                    VehicleDriveOutingEditorPanel.ABOVE_SPEED_KEY,
                                    VehicleDriveOutingPolicyConfig.ABOVE_SPEED_KEEP);
                    Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.SAVE_KEY, "click");
                    // Initial sequential edit (1) + this replacement edit (2);
                    // the captured old-callback emit in between stayed inert.
                    assertEquals(2, applier.calls.get());
                    assertNotSame(
                            replacementMount,
                            State.get().latest().get(0),
                            "replacement edits must republish a new mount");
                } finally {
                    replacement.close();
                    old.close();
                }
                assertTrue(State.get().latest().isEmpty(), "final_close_removes_mount");
            } finally {
                emitter.join(5000);
            }
        } finally {
            barrier.close();
        }
    }

    @Test
    void synchronousStopDuringSubmissionDoesNotRepublish() {
        final Registration[] active = new Registration[1];
        active[0] =
                VehicleDriveOutingUiPublication.publish(
                        AgentUi.forOwner(OWNER),
                        VehicleDriveOutingPolicyConfig.original(),
                        new java.util.function.BiConsumer<String, String>() {
                            @Override
                            public void accept(String key, String value) {
                                active[0].close();
                            }
                        });
        try {
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "previous");
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.SAVE_KEY, "click");
            assertTrue(State.get().latest().isEmpty(), "stopped owner must stay unpublished");
        } finally {
            active[0].close();
        }
    }

    @Test
    void sequentialCloseBlocksLaterEmit() {
        final AgentUi ui = AgentUi.forOwner(OWNER);
        final CountingSubmitter applier = new CountingSubmitter();
        final Registration registration =
                VehicleDriveOutingUiPublication.publish(
                        ui, VehicleDriveOutingPolicyConfig.original(), applier);
        try {
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "previous");
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.SAVE_KEY, "click");
            assertEquals(1, applier.calls.get());

            registration.close();
            assertTrue(State.get().latest().isEmpty(), "close_removed_mount");
            Events.get().emit(OWNER, VehicleDriveOutingEditorPanel.EXIT_TARGET_KEY, "comfort");
            assertEquals(1, applier.calls.get(), "emit after close must not apply");
            assertTrue(State.get().latest().isEmpty(), "no mount after close");
        } finally {
            registration.close();
        }
    }
}
