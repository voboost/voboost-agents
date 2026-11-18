package com.pateo.material.dialog;

/** Test-only mirror of the OEM toast factory pinned by the keyboard contracts. */
public class QGToast {
    public static CharSequence lastText;
    public static long lastDuration;

    public static DelayDialog makeText(
            android.content.Context context, CharSequence text, long duration) {
        lastText = text;
        lastDuration = duration;
        return new DelayDialog();
    }

    public static DelayDialog makeText(
            android.content.Context context, CharSequence text, int duration) {
        return new DelayDialog();
    }
}
