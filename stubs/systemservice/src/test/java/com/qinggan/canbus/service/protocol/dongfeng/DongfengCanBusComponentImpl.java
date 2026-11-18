package com.qinggan.canbus.service.protocol.dongfeng;

import com.qinggan.canbus.VehicleState;

public class DongfengCanBusComponentImpl extends com.qinggan.canbus.service.BaseCanBusComponent {
    public static int writes;

    public int getAccStatus() { return 2; }

    public int getVehicleState(VehicleState state) {
        return 0;
    }

    public void setVehicleState(VehicleState state, int value) {
        writes++;
    }
}
