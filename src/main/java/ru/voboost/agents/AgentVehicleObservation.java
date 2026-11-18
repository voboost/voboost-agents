package ru.voboost.agents;

/** Live readback, distinct from one-time startup acknowledgement and desired config. */
public final class AgentVehicleObservation {
    public enum Actual {
        UNKNOWN,
        ENABLED,
        DISABLED
    }

    public static final String PEDESTRIAN_WARNING = "pedestrianWarning";
    public final String contract;
    public final String semantic;
    public final boolean desiredDisabled;
    public final Actual actual;
    public final long sequence;
    public final long observedAtBootMs;

    public AgentVehicleObservation(
            String contract,
            String semantic,
            boolean desiredDisabled,
            Actual actual,
            long sequence,
            long observedAtBootMs) {
        if (contract == null
                || contract.isEmpty()
                || contract.length() > 96
                || !PEDESTRIAN_WARNING.equals(semantic)
                || actual == null
                || sequence <= 0
                || sequence > 9007199254740991L
                || observedAtBootMs < 0
                || observedAtBootMs > 9007199254740991L) {
            throw new IllegalArgumentException("invalid-live-vehicle-observation");
        }
        this.contract = contract;
        this.semantic = semantic;
        this.desiredDisabled = desiredDisabled;
        this.actual = actual;
        this.sequence = sequence;
        this.observedAtBootMs = observedAtBootMs;
    }
}
