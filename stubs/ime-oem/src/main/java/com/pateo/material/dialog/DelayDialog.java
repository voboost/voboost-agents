package com.pateo.material.dialog;

import android.content.Context;

/**
 * Stage-063 (059c) DECLARED SHELL for {@code com.pateo.material.dialog.DelayDialog}
 * — the keyboard-ru contract binding requires the class + show() only (the
 * stage-059 match/bindings decomposition). The OEM dialog pipeline is NOT
 * carried; the shell exists so the production binding resolves on the slice
 * classloader.
 */
public class DelayDialog {
    private final Context context;

    DelayDialog(Context context) {
        this.context = context;
    }

    public void show() {
        throw new UnsupportedOperationException(
                "oem-pateo-dialog-unsupported: DelayDialog.show pipeline not "
                        + "carried by the 059c shell");
    }
}
