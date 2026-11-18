package ru.voboost.ui.qinggan;

import android.app.Activity;
import android.content.Context;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.ui.Events;
import ru.voboost.ui.Registration;

/** Stock top-screen notification; no replacement UI when the OEM contract is absent. */
final class SettingsToast {
    private SettingsToast() {}

    static Registration subscribe(final AgentContext context) {
        return Events.get()
                .on(
                        "ui-qinggan",
                        "toast",
                        new java.util.function.Consumer<String>() {
                            @Override
                            public void accept(final String text) {
                                context.scheduler()
                                        .runOnMainThread(
                                                new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        Activity activity =
                                                                CurrentActivity.resolve();
                                                        if (activity == null) return;
                                                        try {
                                                            show(
                                                                    activity,
                                                                    context.targetClassLoader(),
                                                                    text,
                                                                    activity.getWindowManager()
                                                                                    .getDefaultDisplay()
                                                                                    .getDisplayId()
                                                                            + 1);
                                                        } catch (Throwable failure) {
                                                            AgentDiagnostics.error(
                                                                    "ui-qinggan",
                                                                    "toast",
                                                                    "unavailable",
                                                                    "exception",
                                                                    AgentDiagnostics.failureClass(
                                                                            failure));
                                                        }
                                                    }
                                                });
                            }
                        });
    }

    static void show(Context context, ClassLoader loader, String text, int screen)
            throws Exception {
        Class<?> factory = Class.forName("com.pateo.material.dialog.QGToast", true, loader);
        Object toast =
                factory.getMethod("makeText", Context.class, CharSequence.class, long.class)
                        .invoke(null, context, text, 3000L);
        toast.getClass().getMethod("show", int.class).invoke(toast, screen);
    }
}
