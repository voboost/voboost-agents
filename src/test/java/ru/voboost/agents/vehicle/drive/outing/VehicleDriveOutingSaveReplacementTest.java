package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.*;

final class VehicleDriveOutingSaveReplacementTest {
    @Test
    void firstConfirmationReplacementDoesNotDropSecondAxis() {
        save(false);
    }

    @Test
    void trueStopAfterFirstSubmissionFencesSecondAxis() {
        save(true);
    }

    @Test
    void failedSecondSubmissionReportsFailureWithoutPretendingConfirmation() {
        AgentUi ui = AgentUi.forOwner("vehicle-drive-outing");
        List<String> submitted = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        Registration toast =
                Events.get()
                        .on(
                                "ui-qinggan",
                                "toast",
                                new java.util.function.Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        failures.add(value);
                                    }
                                });
        Registration publication =
                VehicleDriveOutingUiPublication.publish(
                        ui,
                        VehicleDriveOutingPolicyConfig.original(),
                        new java.util.function.BiConsumer<String, String>() {
                            @Override
                            public void accept(String key, String value) {
                                submitted.add(key);
                                if ("above-speed".equals(key))
                                    throw new IllegalStateException("transport-failed");
                            }
                        });
        try {
            Events.get().emit("vehicle-drive-outing", "exit-target", "previous");
            Events.get().emit("vehicle-drive-outing", "above-speed", "keep");
            Events.get().emit("vehicle-drive-outing", "outing-save", "click");
            assertEquals(2, submitted.size());
            assertEquals(1, failures.size());
            assertEquals(
                    "comfort",
                    ((RadioSpec)
                                    State.get()
                                            .latest()
                                            .get(0)
                                            .panel()
                                            .sections()
                                            .get(0)
                                            .fields()
                                            .get(0))
                            .selected());
            assertEquals(
                    "exit",
                    ((RadioSpec)
                                    State.get()
                                            .latest()
                                            .get(0)
                                            .panel()
                                            .sections()
                                            .get(0)
                                            .fields()
                                            .get(1))
                            .selected());
        } finally {
            publication.close();
            toast.close();
        }
    }

    private void save(boolean stop) {
        AgentUi ui = AgentUi.forOwner("vehicle-drive-outing");
        Registration[] publication = new Registration[2];
        AtomicBoolean active = new AtomicBoolean(true);
        List<String> submitted = new ArrayList<>();
        publication[0] =
                VehicleDriveOutingUiPublication.publish(
                        ui,
                        VehicleDriveOutingPolicyConfig.original(),
                        new java.util.function.BiConsumer<String, String>() {
                            @Override
                            public void accept(String key, String value) {
                                submitted.add(key + "=" + value);
                                if (submitted.size() == 1) {
                                    if (stop) active.set(false);
                                    publication[1] =
                                            VehicleDriveOutingUiPublication.publish(
                                                    ui,
                                                    VehicleDriveOutingPolicyConfig.original()
                                                            .withExitTarget("previous"),
                                                    new java.util.function.BiConsumer<
                                                            String, String>() {
                                                        @Override
                                                        public void accept(String k, String v) {}
                                                    });
                                    publication[0].close();
                                }
                            }
                        },
                        new java.util.function.BooleanSupplier() {
                            @Override
                            public boolean getAsBoolean() {
                                return active.get();
                            }
                        });
        try {
            Events.get().emit("vehicle-drive-outing", "exit-target", "previous");
            Events.get().emit("vehicle-drive-outing", "above-speed", "keep");
            Events.get().emit("vehicle-drive-outing", "outing-save", "click");
            assertEquals(
                    stop
                            ? java.util.Arrays.asList("exit-target=previous")
                            : java.util.Arrays.asList("exit-target=previous", "above-speed=keep"),
                    submitted);
        } finally {
            publication[0].close();
            if (publication[1] != null) publication[1].close();
        }
    }
}
