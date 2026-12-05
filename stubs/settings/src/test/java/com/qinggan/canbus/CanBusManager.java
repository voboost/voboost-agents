package com.qinggan.canbus;

import android.os.Bundle;

public final class CanBusManager {
    public interface BundleWriter {
        int write(Bundle climate, Bundle vehicle);
    }

    public Bundle lastVehicleCommand;
    public int mode;

    public int getVehicleState(VehicleState state) {
        return mode;
    }

    public int setVehicleAndAirConditionBundleState(Bundle climate, Bundle vehicle) {
        lastVehicleCommand = vehicle;
        return 0;
    }
}
