package ru.voboost.agents.vehicle.restore.drive;

import ru.voboost.agents.AgentDiagnostics;

/**
 * Observation-only probe of the OEM guest drive restore path. It records the decision each hook
 * reaches before the hook acts on it, and never changes a Bundle or a transition; it asks the
 * OEM nothing itself. The first six records of each kind leave the process; a PEPS record also
 * leaves on every new decision. Only integers and fixed tokens are recorded: no account text,
 * no other Bundle keys.
 */
final class VehicleRestoreDriveProbe {
    static final int FIRST_RECORDS = 6;
    static final int FRAME_BYTES = 8;

    /** Marks an integer the OEM Bundle did not carry. */
    static final int ABSENT = Integer.MIN_VALUE;

    private final String agent;
    private int pepsRecords;
    private int bundleRecords;
    private String lastDecision;

    VehicleRestoreDriveProbe(String agent) {
        this.agent = agent;
    }

    /**
     * One PEPS callback. {@code isGuest} is the OEM account answer and {@code acc} the ACC
     * status; a suppressed guard leaves the OEM unasked, and a refused interface is the same:
     * {@code null} and {@code -1}. {@code frame} is the CAN payload, of which eight bytes are
     * kept.
     */
    void peps(Boolean isGuest, boolean preset, String decision, int acc, int[] frame, long bootMs) {
        if (pepsRecords >= FIRST_RECORDS && decision.equals(lastDecision)) return;
        pepsRecords++;
        lastDecision = decision;
        AgentDiagnostics.debug(
                agent,
                "guest-drive.peps",
                decision,
                "acc",
                acc,
                "isGuest",
                isGuest == null ? "unknown" : isGuest,
                "preset",
                preset,
                "frame",
                frame(frame),
                "observedAtBootMs",
                bootMs);
    }

    /**
     * A Bundle handed to the OEM sender. {@code values} carries {@code DRIVING_MODE_SET},
     * {@code EPS_MODE_SET}, {@code PROP_MODE_SET} and {@code HUM_ENERGY_PTREGEN_LEVL} in that
     * order, {@link #ABSENT} for a key the Bundle did not carry.
     */
    void bundle(boolean inTransition, boolean arg0Null, int[] values, long bootMs) {
        if (bundleRecords >= FIRST_RECORDS) return;
        bundleRecords++;
        AgentDiagnostics.debug(
                agent,
                "guest-drive.bundle",
                "first-bundle",
                "inTransition",
                inTransition,
                "arg0Null",
                arg0Null,
                VehicleRestoreDriveStartup.DRIVE_MODE,
                value(values[0]),
                VehicleRestoreDriveStartup.STEERING,
                value(values[1]),
                VehicleRestoreDriveStartup.PROPULSION,
                value(values[2]),
                VehicleRestoreDriveStartup.REGENERATION,
                value(values[3]),
                "observedAtBootMs",
                bootMs);
    }

    private static Object value(int value) {
        return value == ABSENT ? "absent" : Integer.valueOf(value);
    }

    /** Lower-case hex of the first eight payload bytes; a longer payload names its length. */
    private static String frame(int[] frame) {
        if (frame == null) return "absent";
        StringBuilder out = new StringBuilder();
        int kept = Math.min(frame.length, FRAME_BYTES);
        for (int index = 0; index < kept; index++) {
            int value = frame[index] & 0xff;
            if (value < 0x10) out.append('0');
            out.append(Integer.toHexString(value));
        }
        if (frame.length > FRAME_BYTES) out.append('+').append(frame.length);
        return out.length() == 0 ? "empty" : out.toString();
    }
}
