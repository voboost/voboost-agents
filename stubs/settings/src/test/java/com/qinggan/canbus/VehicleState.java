package com.qinggan.canbus;

import android.os.Parcel;
import android.os.Parcelable;

public enum VehicleState implements Parcelable {
    STUB,
    IVI_SOC_MODESET;

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel parcel, int flags) {}
}
