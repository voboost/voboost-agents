package com.qinggan.app.vehiclesetting.accountdata;

import java.util.HashMap;
import java.util.Map;

import android.os.Bundle;

import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.VehicleState;

public final class VehicleMemoryManager {
    public static final Map<VehicleState, Integer> mVehicleStateMap = new HashMap<>();
    private final CanBusManager mCanBusManager;
    private final CanBusManager.BundleWriter write;
    public Bundle encoded;

    public VehicleMemoryManager(CanBusManager manager, CanBusManager.BundleWriter write) {
        this.mCanBusManager = manager;
        this.write = write;
    }

    public VehicleSettingBean parseVehicleData(boolean full) {
        return new VehicleSettingBean();
    }

    public boolean shouldRejectForNotSupport(VehicleState state) {
        return false;
    }

    public void syncCacheToCan(VehicleSettingBean profile, boolean full) {
        encoded = new Bundle();
        encoded.putInt(VehicleState.IVI_SOC_MODESET.toString(), profile.socMode);
        encoded.putInt("neighbor", 41);
        write.write(null, encoded);
    }
}
