package com.qinggan.utils;

/** Exact static lift-state seam shared by the observed launcher and VehicleAir APKs. */
public final class ScreenLiftUtils {
    private static int state = 2;

    private ScreenLiftUtils() {}

    public static int getScreenLiftState() {
        return state;
    }

    public static void setScreenLiftStateForFixture(int value) {
        state = value;
    }
}
