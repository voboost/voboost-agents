package com.pateo.material.dialog;

import android.content.Context;

public final class QGToast {
    public static CharSequence text;
    public static long duration;

    public static DelayDialog makeText(Context context, CharSequence message, long millis) {
        text = message;
        duration = millis;
        return new DelayDialog();
    }

    public static DelayDialog makeText(Context context, CharSequence message, int durationCode) {
        throw new AssertionError("Wrong OEM overload");
    }
}
