package ru.voboost.ui.qinggan;

import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;

import ru.voboost.ui.Events;
import ru.voboost.ui.SystemLanguage;

/** One process-local, coalesced observation of real Android locale changes. */
final class SystemLanguageObserver implements ComponentCallbacks, AutoCloseable {
    static final String EVENT = "locale-changed";
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh;
    private final BroadcastReceiver receiver;
    private boolean active;
    private String language;

    SystemLanguageObserver(Context context, final Runnable changed) {
        if (context == null || changed == null) {
            throw new IllegalArgumentException("system-language-observer-context-required");
        }
        Context application = context.getApplicationContext();
        this.context = application == null ? context : application;
        refresh =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (SystemLanguageObserver.this) {
                            if (!active) return;
                            String observed = SystemLanguage.current();
                            if (observed.equals(language)) return;
                            language = observed;
                            Events.get().emit("ui-qinggan", EVENT, observed);
                            changed.run();
                        }
                    }
                };
        receiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context owner, Intent intent) {
                        if (Intent.ACTION_LOCALE_CHANGED.equals(intent.getAction())) schedule();
                    }
                };
    }

    synchronized void start() {
        if (active) return;
        language = SystemLanguage.current();
        context.registerComponentCallbacks(this);
        try {
            context.registerReceiver(receiver, new IntentFilter(Intent.ACTION_LOCALE_CHANGED));
        } catch (RuntimeException failure) {
            context.unregisterComponentCallbacks(this);
            throw failure;
        }
        active = true;
    }

    private synchronized void schedule() {
        if (!active) return;
        main.removeCallbacks(refresh);
        main.post(refresh);
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        schedule();
    }

    @Override
    public void onLowMemory() {}

    @Override
    public synchronized void close() {
        if (!active) return;
        active = false;
        main.removeCallbacks(refresh);
        context.unregisterReceiver(receiver);
        context.unregisterComponentCallbacks(this);
    }
}
