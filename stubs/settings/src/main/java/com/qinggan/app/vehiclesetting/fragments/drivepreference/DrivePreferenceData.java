package com.qinggan.app.vehiclesetting.fragments.drivepreference;

/** View-model row the Outing editor capability reads the live drive mode from. */
public class DrivePreferenceData {

    private final int driveMode;

    public DrivePreferenceData(int driveMode) {
        this.driveMode = driveMode;
    }

    /** Real OEM seam: the currently effective drive mode value. */
    public int getDriveMode() {
        System.out.println("[DrivePreferenceData] getDriveMode: " + driveMode);
        return driveMode;
    }
}
