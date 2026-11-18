package ru.voboost.ui.qinggan;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import android.content.Context;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.pateo.material.dialog.QGVoyahDialog;

/**
 * Dialog role: the OEM standard confirm dialog (QGVoyahDialog with dock
 * buttons), built exactly the way the OEM BaseDialogUtils factory builds the
 * factory-reset confirmation — same widget, same builder options, so the
 * result is indistinguishable from a stock machine dialog. Labels are plain
 * strings; the caller resolves localization.
 *
 * <p>Remediation 2026-10-04 (R2): the caller passes the live Activity
 * context, and the window attach runs on that context's UI thread — the
 * OEM Settings process receives the dialog call from the event-bus thread,
 * while the OEM dialog window must attach on the owner's looper. Show
 * failures propagate to the caller so the flow can publish its retryable
 * terminal outcome.</p>
 *
 * <p>Remediation 2026-10-04 (R6): exactly-once terminal delivery. The OEM
 * dialog closes passively (Back, outside touch per the retained factory
 * {@code setCanceledOnTouchOutside(true)}, focus change) without touching
 * the buttons; every close funnels through the OEM dismiss callback, which
 * delivers the cancellation only when no button outcome already fired, and
 * a button outcome silences the dismiss delivery.</p>
 */
public final class Dialog {

    /** Bounds how long the caller waits for the owner's UI thread. */
    private static final long ATTACH_TIMEOUT_MILLIS = 5000L;

    private Dialog() {}

    public interface Listener {

        void onConfirmed();

        /** The user explicitly cancelled; the caller may reopen its gate. */
        void onCancelled();
    }

    public static void show(
            Context context,
            String message,
            String okLabel,
            String cancelLabel,
            final Listener listener) {
        show(context, message, okLabel, cancelLabel, listener, ATTACH_TIMEOUT_MILLIS);
    }

    static void show(
            Context context,
            String message,
            String okLabel,
            String cancelLabel,
            final Listener listener,
            long attachTimeoutMillis) {
        final DialogRequest request = new DialogRequest();
        final AtomicReference<QGVoyahDialog> window = new AtomicReference<>();
        if (Looper.myLooper() == context.getMainLooper()) {
            showOnThisThread(context, message, okLabel, cancelLabel, listener, request, window);
            return;
        }
        final CountDownLatch attached = new CountDownLatch(1);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        // Reusing this task for UI cleanup also covers expiry after show has
        // returned but before the waiting caller observes the attach latch.
        final Runnable attachTask =
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (request.isExpired()) {
                                dismissExpired(request, window);
                                return;
                            }
                            showOnThisThread(
                                    context,
                                    message,
                                    okLabel,
                                    cancelLabel,
                                    listener,
                                    request,
                                    window);
                        } catch (Throwable caught) {
                            failure.set(caught);
                        } finally {
                            attached.countDown();
                        }
                    }
                };
        context.getMainExecutor().execute(attachTask);
        boolean attachedInTime;
        try {
            attachedInTime = attached.await(attachTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            request.expire();
            if (request.isTerminal()) return;
            new Handler(context.getMainLooper()).post(attachTask);
            throw new IllegalStateException("dialog-show-attach-interrupted", interrupted);
        }
        if (!attachedInTime) {
            request.expire();
            if (request.isTerminal()) return;
            new Handler(context.getMainLooper()).post(attachTask);
            throw new IllegalStateException("dialog-show-attach-timeout");
        }
        Throwable shown = failure.get();
        if (shown instanceof RuntimeException) throw (RuntimeException) shown;
        if (shown instanceof Error) throw (Error) shown;
        if (shown != null) throw new IllegalStateException("dialog-show-failed", shown);
    }

    private static void showOnThisThread(
            Context context,
            String message,
            String okLabel,
            String cancelLabel,
            final Listener listener,
            final DialogRequest request,
            AtomicReference<QGVoyahDialog> window) {
        if (request.isExpired()) return;
        try {
            QGVoyahDialog dialog =
                    new QGVoyahDialog.QGVoyahDialogBuilder(context)
                            .setHasDock(true)
                            .setCancelable(true)
                            .setDismissByFocusChange(Boolean.TRUE)
                            .setOnDismissListener(
                                    new DialogInterface.OnDismissListener() {
                                        @Override
                                        public void onDismiss(DialogInterface closed) {
                                            // The passive close (Back, outside
                                            // touch, focus change) is the cancel
                                            // terminal unless a button outcome
                                            // already fired.
                                            if (request.claimTerminal()) {
                                                listener.onCancelled();
                                            }
                                        }
                                    })
                            .create();
            window.set(dialog);
            // Retained OEM factory-create fact (review 2026-10-04): the stock
            // confirmation dismisses on an outside touch.
            dialog.setCanceledOnTouchOutside(true);
            dialog.setContent(message);
            dialog.setButton1(
                    okLabel,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            if (!request.claimTerminal()) return;
                            dialog.dismiss();
                            listener.onConfirmed();
                        }
                    });
            dialog.setButton2(
                    cancelLabel,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            if (!request.claimTerminal()) return;
                            dialog.dismiss();
                            listener.onCancelled();
                        }
                    });
            if (request.isExpired()) return;
            dialog.show();
            SettingsLayoutEvidence.observeDialog(dialog);
        } catch (RuntimeException | Error failure) {
            request.expire();
            throw failure;
        } finally {
            // show() can attach after the caller expires inside the OEM call.
            // Cleanup is on the owner thread and dismiss cannot claim terminal.
            dismissExpired(request, window);
        }
    }

    private static void dismissExpired(
            DialogRequest request, AtomicReference<QGVoyahDialog> window) {
        QGVoyahDialog dialog = window.get();
        if (request.isExpired() && dialog != null) dialog.dismiss();
    }
}
