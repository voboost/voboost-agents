package com.qinggan.mainlauncher.hiboard.vehiclehiboard.widget;

/** Compile-only hook boundary, with no invented vehicle feedback or UI. */
public final class ComponentMiddleView extends BaseComponentView {
    public int originalCalls;
    private boolean setVehicleState(com.qinggan.canbus.VehicleState state, int value) { return true; }
    private void handlePowerHold(boolean showDialog) { originalCalls++; }
}
