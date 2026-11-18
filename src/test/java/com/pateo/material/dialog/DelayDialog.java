package com.pateo.material.dialog;

/** Test-only mirror of the OEM toast dialog shown by the keyboard agents. */
public class DelayDialog {
    public static int lastScreen;

    public void show(int screen) {
        lastScreen = screen;
    }

    public void show() {}
}
