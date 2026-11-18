package com.qinggan.canbus;

import android.os.Parcel;
import android.os.Parcelable;

/**
 * Compile-only API surface resolved from the host VehicleSetting process at runtime.
 *
 * Confirmed OEM ABI (VehicleSetting-61ad44db4672, 6.0.3):
 *   public enum VehicleState implements Parcelable
 *
 * Only the type identity matters for our call sites (CommonSwitch/HintSwitch are
 * control-bound: setControlVehicle(VehicleState) plus on/off values); enum
 * constants live in the host process.
 */
public enum VehicleState implements Parcelable {
    STUB;

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel parcel, int i) {}
}
