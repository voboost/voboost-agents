package com.qinggan.canbus;

/** Exact Forced EV state handles exposed by the supported OEM CAN contract. */
public final class DFVehicleState {
    public static final VehicleState HUM_VSP_FUNCTION_SW = new VehicleState(665);
    public static final VehicleState IVI_SOC_MODESET = new VehicleState(957);
    public static final VehicleState FORCE_EV_MODE_SET = new VehicleState(1198);

    // Outing capability handles: the live drive-mode slot and the
    // BCM change-marker the ui97 feedback listener reports. Opaque integers
    // from the OEM CAN matrix; the agent only passes them through.
    public static final VehicleState DRIVING_MODE_SET = new VehicleState(935);
    public static final VehicleState BCM_DRIVEMODE_CHANGE = new VehicleState(936);

    public static final int IVI_SOC_EVMODE = 2;
    public static final int IVI_SOC_REVMODE = 3;
    public static final int IVI_SOC_SREVMODE = 4;
    public static final int IVI_SOC_FORCEEVMODE = 5;

    private DFVehicleState() {}
}
