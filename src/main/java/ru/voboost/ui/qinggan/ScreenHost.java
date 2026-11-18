package ru.voboost.ui.qinggan;

import java.util.ArrayList;
import java.util.List;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.ui.Events;
import ru.voboost.ui.Panel;
import ru.voboost.ui.Registration;

/**
 * Generic OEM fullscreen editor host for the ui-qinggan executor: an opaque
 * fullscreen {@code full_screen_activity_bg} dialog with the
 * native {@code close_edit} action and the customer PANEL
 * rendered by the family materializer ({@link Screen} — the
 * activity_individal_edit convention). The executor owns only the shell;
 * the agent owns the data and events. Window animation follows the OEM
 * dialog pattern ({@code QGDialogAnimationStyle}, no dim). Any panel button
 * emission ({@code Events} value "click") closes the dialog; the close icon
 * just dismisses.
 */
public final class ScreenHost {

    private static final String TAG = "ui-qinggan-editor-host";

    private ScreenHost() {}

    static void show(Context hostContext, String owner, Panel panel) {
        open(hostContext, owner, panel);
    }

    /** Owns the dialog and releases its event subscriptions on close. */
    interface Session extends Registration {
        void update(Panel panel);
    }

    static Session open(Context hostContext, String owner, Panel panel) {
        return open(hostContext, owner, panel, null);
    }

    static Session open(Context hostContext, String owner, Panel panel, final Runnable dismissed) {
        if (hostContext == null || owner == null || panel == null) {
            AgentDiagnostics.error(TAG, "host.show", "rejected", "owner", String.valueOf(owner));
            return null;
        }
        final Dialog dialog = new Dialog(hostContext);
        dialog.setCancelable(true);
        // Content dismiss keys close the editor; subscriptions die with it.
        final List<Registration> wiring = new ArrayList<>();

        FrameLayout root = new FrameLayout(hostContext);
        Theme.skinBackground(root, "full_screen_activity_bg");

        final Panel[] currentPanel = {panel};
        final View[] content = new View[1];
        View editorView =
                Screen.compose(hostContext, QingganExecutor.effectiveLanguage(), owner, panel);
        if (editorView == null) {
            AgentDiagnostics.error(TAG, "host.show", "null-content", "owner", owner);
            return null;
        }
        content[0] = editorView;
        // Preserve the inflated editor's root layout parameters.
        if (editorView.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            root.addView(editorView);
        } else {
            root.addView(
                    editorView,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }

        // Every dismissal path (action click, close icon, Back/cancel) must
        // release the dismiss-key listeners: a leaked wiring keeps the closed
        // Dialog reachable and a later matching emission would touch it.
        final boolean[] released = {false};
        final Runnable releaseWiring =
                new Runnable() {
                    @Override
                    public void run() {
                        if (released[0]) return;
                        released[0] = true;
                        if (dismissed != null) dismissed.run();
                        for (Registration handle : wiring) {
                            try {
                                handle.close();
                            } catch (Throwable ignored) {
                                // closing our own set
                            }
                        }
                    }
                };

        final Runnable cancelEditor =
                new Runnable() {
                    @Override
                    public void run() {
                        if (released[0]) return;
                        // Capture this session's cancellation before releasing it. A queued
                        // onDismiss from this dialog must never cancel a later session.
                        Panel cancelled = currentPanel[0];
                        releaseWiring.run();
                        for (ru.voboost.ui.SectionSpec section : cancelled.sections()) {
                            for (ru.voboost.ui.Field field : section.fields()) {
                                if (field instanceof ru.voboost.ui.ButtonSpec
                                        && ((ru.voboost.ui.ButtonSpec) field).secondary()) {
                                    Events.get()
                                            .emit(
                                                    owner,
                                                    ((ru.voboost.ui.ButtonSpec) field).key(),
                                                    "click");
                                }
                            }
                        }
                    }
                };

        bindClose(editorView, cancelEditor, dialog);

        dialog.setContentView(
                root,
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setDimAmount(0f);
        int animation =
                hostContext
                        .getResources()
                        .getIdentifier(
                                "QGDialogAnimationStyle", "style", hostContext.getPackageName());
        if (animation != 0) {
            window.setWindowAnimations(animation);
        }
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.width = WindowManager.LayoutParams.MATCH_PARENT;
        attributes.height = WindowManager.LayoutParams.MATCH_PARENT;
        window.setAttributes(attributes);
        dialog.show();
        Theme.apply(root);

        dialog.setOnDismissListener(
                new android.content.DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(android.content.DialogInterface which) {
                        releaseWiring.run();
                    }
                });
        dialog.setOnCancelListener(
                new android.content.DialogInterface.OnCancelListener() {
                    @Override
                    public void onCancel(android.content.DialogInterface which) {
                        cancelEditor.run();
                    }
                });
        for (final String key : Screen.dismissKeys(panel)) {
            wiring.add(
                    Events.get()
                            .on(
                                    owner,
                                    key,
                                    new java.util.function.Consumer<String>() {
                                        @Override
                                        public void accept(String value) {
                                            if (!"click".equals(value)) return;
                                            releaseWiring.run();
                                            dialog.dismiss();
                                        }
                                    }));
        }
        return new Session() {
            @Override
            public void update(Panel next) {
                if (released[0]) return;
                View replacement =
                        Screen.compose(
                                hostContext, QingganExecutor.effectiveLanguage(), owner, next);
                if (replacement == null) return;
                bindClose(replacement, cancelEditor, dialog);
                for (Registration handle : wiring) handle.close();
                wiring.clear();
                root.removeView(content[0]);
                root.addView(replacement, 0);
                content[0] = replacement;
                currentPanel[0] = next;
                Theme.apply(root);
                for (final String key : Screen.dismissKeys(next)) {
                    wiring.add(
                            Events.get()
                                    .on(
                                            owner,
                                            key,
                                            new java.util.function.Consumer<String>() {
                                                @Override
                                                public void accept(String value) {
                                                    if (!"click".equals(value)) return;
                                                    releaseWiring.run();
                                                    dialog.dismiss();
                                                }
                                            }));
                }
            }

            @Override
            public void close() {
                releaseWiring.run();
                dialog.dismiss();
            }
        };
    }

    private static void bindClose(View content, final Runnable cancel, final Dialog dialog) {
        View close = content.findViewById(Resource.id(content.getContext(), "id", "close_edit"));
        close.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        cancel.run();
                        dialog.dismiss();
                    }
                });
    }
}
