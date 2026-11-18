package com.qinggan.canbus;

/** Test-owned exact A09 OEM shape (profile requires public static
 * DRIVING_MODE_SET / BCM_DRIVEMODE_CHANGE typed VehicleState). */
public class DFVehicleState {

    public static final VehicleState DRIVING_MODE_SET = VehicleState.DRIVING_MODE_SET;
    public static final VehicleState BCM_DRIVEMODE_CHANGE = VehicleState.BCM_DRIVEMODE_CHANGE;

    private DFVehicleState() {}
}
