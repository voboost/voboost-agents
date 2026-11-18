package com.qinggan.canbus;

/**
 * Test-owned exact A09 OEM shape: the gear enum of the settings app's own
 * com.qinggan.canbus corpus classes (source pin tbox resolves
 * getGearStatus() through this enum; Parking is the stationary gate of
 * the reboot safety policy). The Parcelable body of the decompiled source
 * is kept verbatim.
 */
public enum GearState implements android.os.Parcelable {
    Parking(0),
    Reverse(1),
    Neutral(2),
    Drive(3),
    Battery(4),
    Unknown(-1);

    public static final Creator<GearState> CREATOR =
            new Creator<GearState>() {
                @Override
                public GearState createFromParcel(android.os.Parcel parcel) {
                    GearState gearState = GearState.values()[parcel.readInt()];
                    gearState.value = parcel.readInt();
                    return gearState;
                }

                @Override
                public GearState[] newArray(int i) {
                    return new GearState[i];
                }
            };
    int value;

    GearState(int i) {
        this.value = i;
    }

    public int getValue() {
        return this.value;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(android.os.Parcel parcel, int i) {
        parcel.writeInt(ordinal());
        parcel.writeInt(this.value);
    }
}
