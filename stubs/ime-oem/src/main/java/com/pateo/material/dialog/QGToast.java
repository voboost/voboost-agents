package com.pateo.material.dialog;

import android.content.Context;
import android.widget.Toast;

/**
 * Stage-063 (059c) DECLARED SHELL for {@code com.pateo.material.dialog.QGToast}
 * — the contract binding requires static
 * makeText(Context, CharSequence, I)DelayDialog (stage-059 decomposition).
 * Declared minimal semantics: no OEM toast view is built; the returned
 * DelayDialog shell fails closed on show().
 */
public class QGToast {
    private QGToast() {}

    public static DelayDialog makeText(Context context, CharSequence text, int duration) {
        Toast.makeText(context, text, duration);
        return new DelayDialog(context);
    }
}
