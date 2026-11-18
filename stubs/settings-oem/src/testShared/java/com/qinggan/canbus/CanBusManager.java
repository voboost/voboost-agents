package com.qinggan.canbus;

/**
 * Test-owned exact A09 OEM shape: singleton CAN facade. The offline double
 * scripts the two reads the outing policy makes (acc status, drive mode)
 * plus the gear/speed reads the tbox reboot safety policy makes
 * (source pin tbox: the settings app's own com.qinggan.canbus
 * CanBusManager.getGearStatus()/getVehicleSpeed()); everything else fails
 * explicitly.
 */
public final class CanBusManager {

    private static final CanBusManager INSTANCE = new CanBusManager();

    public static CanBusManager getInstance() {
        return INSTANCE;
    }

    private CanBusManager() {}

    private volatile int accStatus;
    private volatile int drivingModeSet;
    private volatile GearState gearStatus = GearState.Unknown;
    private volatile int vehicleSpeed;

    public void scriptSetAccStatus(int value) {
        accStatus = value;
    }

    public void scriptSetDrivingModeSet(int value) {
        drivingModeSet = value;
    }

    public void scriptSetGearStatus(GearState value) {
        gearStatus = value;
    }

    public void scriptSetVehicleSpeed(int value) {
        vehicleSpeed = value;
    }

    public int getAccStatus() {
        return accStatus;
    }

    public GearState getGearStatus() {
        return gearStatus;
    }

    public int getVehicleSpeed() {
        return vehicleSpeed;
    }

    public int getVehicleState(VehicleState state) {
        if (state == VehicleState.DRIVING_MODE_SET) return drivingModeSet;
        throw new UnsupportedOperationException("canbus-state-not-scripted: " + state);
    }

    public void setDriveMode(int mode) {
        throw new UnsupportedOperationException(
                "setDriveMode lives on DriveModeViewManager, not CanBusManager");
    }
}
