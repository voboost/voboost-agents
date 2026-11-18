package com.pateo.material.dialog;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI: the public contract is identical across the retained
 * corpus firmwares — free-09-chinese-20260106-6.0.3 (primary,
 * decompiled/Setting-93ecb87389b6, line-identical builder), free-11 russian
 * rc7.1/rc1 and free-11 chinese 6.11.1/7.2.0/7.3.1 (signature-diff verified;
 * 7.2.0 only adds setContentScrollable, which is not used here). This is the
 * dialog widget the OEM BaseDialogUtils factory builds for the factory-reset
 * confirmation.
 */
public class QGVoyahDialog extends android.app.Dialog {

    // Stored button listeners: the slice keeps them only so the committed
    // dialog tests can drive the OEM button tap path (performButton1Click);
    // the real widget wires the listeners into its own view tree.
    private View.OnClickListener button1Listener;
    private View.OnClickListener button2Listener;
    private View.OnClickListener button3Listener;

    // The builder-stored dismiss/cancel listeners. The slice carries the
    // framework dismiss dispatch itself in dismiss(): the host JVM shadow
    // swallows the native OnDismissListener delivery.
    private DialogInterface.OnCancelListener cancelListener;
    private DialogInterface.OnDismissListener dismissListener;

    public QGVoyahDialog(Context context) {
        super(context);
    }

    @Override
    public void dismiss() {
        boolean wasShowing = isShowing();
        DialogInterface.OnDismissListener listener = this.dismissListener;
        super.dismiss();
        if (wasShowing && listener != null) {
            listener.onDismiss(this);
        }
    }

    /** Declared test seam: the OEM tap on the dock button 1. */
    public void performButton1Click() {
        if (button1Listener != null) {
            button1Listener.onClick(this.getWindow() == null ? null : this.getWindow().getDecorView());
        }
    }

    /** Declared test seam: the OEM tap on the dock button 2. */
    public void performButton2Click() {
        if (button2Listener != null) {
            button2Listener.onClick(this.getWindow() == null ? null : this.getWindow().getDecorView());
        }
    }

    /** Declared test seam: the OEM tap on the dock button 3. */
    public void performButton3Click() {
        if (button3Listener != null) {
            button3Listener.onClick(this.getWindow() == null ? null : this.getWindow().getDecorView());
        }
    }

    public void setContent(String content) {}

    public void setButton1Text(String text) {}

    public void setButton2Text(String text) {}

    public void setButton3Text(String text) {}

    public void setButton1(String text, View.OnClickListener listener) {
        this.button1Listener = listener;
    }

    public void setButton2(String text, View.OnClickListener listener) {
        this.button2Listener = listener;
    }

    public void setButton3(String text, View.OnClickListener listener) {
        this.button3Listener = listener;
    }

    public static abstract class QGVoyahDialogLifecycle {
        public void onAttachedToWindow() {}

        public void onDetachedFromWindow() {}

        public void updateTheme() {}

        public void onCreate(View view) {}
    }

    public static class QGVoyahDialogBuilder {
        // The OEM builder forwards the cancel/dismiss listeners onto the
        // created Dialog (the widget extends android.app.Dialog, so the native
        // plumbing applies on the device); the slice carries that forwarding
        // so the passive-dismiss terminal delivery is testable on the host.
        private final Context context;
        private boolean cancelable;
        private DialogInterface.OnCancelListener cancelListener;
        private DialogInterface.OnDismissListener dismissListener;

        public QGVoyahDialogBuilder(Context context) {
            this.context = context;
        }

        public QGVoyahDialogBuilder setHasDock(boolean hasDock) {
            return this;
        }

        public QGVoyahDialogBuilder setWindowStyle(int style) {
            return this;
        }

        public QGVoyahDialogBuilder setContentView(int layoutResId) {
            return this;
        }

        public QGVoyahDialogBuilder setContentViewWidth(int width) {
            return this;
        }

        public QGVoyahDialogBuilder setContentViewHeight(int height) {
            return this;
        }

        public QGVoyahDialogBuilder setCancelable(boolean cancelable) {
            this.cancelable = cancelable;
            return this;
        }

        public QGVoyahDialogBuilder setOnCancelListener(
                DialogInterface.OnCancelListener listener) {
            this.cancelListener = listener;
            return this;
        }

        public QGVoyahDialogBuilder setOnDismissListener(
                DialogInterface.OnDismissListener listener) {
            this.dismissListener = listener;
            return this;
        }

        public QGVoyahDialogBuilder setDismissByFocusChange(Boolean dismissByFocusChange) {
            return this;
        }

        public QGVoyahDialogBuilder setQGVoyahDialogLifecycle(
                QGVoyahDialogLifecycle lifecycle) {
            return this;
        }

        public QGVoyahDialog create() {
            QGVoyahDialog dialog = new QGVoyahDialog(context);
            dialog.setCancelable(cancelable);
            dialog.cancelListener = cancelListener;
            dialog.dismissListener = dismissListener;
            return dialog;
        }
    }
}
