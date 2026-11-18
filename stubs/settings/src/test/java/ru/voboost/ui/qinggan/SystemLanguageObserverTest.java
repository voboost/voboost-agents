package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.LooperMode;

import ru.voboost.ui.Events;
import ru.voboost.ui.Registration;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SystemLanguageObserverTest {
    @Test
    public void realLocaleSignalsCoalesceAndStopFencesQueuedWork() {
        Locale previous = Locale.getDefault();
        RecordingContext context = new RecordingContext(RuntimeEnvironment.getApplication());
        AtomicInteger refreshes = new AtomicInteger();
        AtomicInteger events = new AtomicInteger();
        Locale.setDefault(Locale.ENGLISH);
        SystemLanguageObserver observer = new SystemLanguageObserver(context, refreshes::incrementAndGet);
        Registration listener = Events.get().on("ui-qinggan", SystemLanguageObserver.EVENT,
                value -> events.incrementAndGet());
        try {
            observer.start();
            observer.start();
            assertEquals(1, context.components);
            assertEquals(1, context.receivers);
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
            observer.onConfigurationChanged(new Configuration());
            observer.onConfigurationChanged(new Configuration());
            context.sendBroadcast(new Intent(Intent.ACTION_LOCALE_CHANGED));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, refreshes.get());
            assertEquals(1, events.get());
            assertEquals(Locale.SIMPLIFIED_CHINESE, Locale.getDefault());
            observer.onConfigurationChanged(new Configuration());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, refreshes.get());
            Locale.setDefault(new Locale("ru", "RU"));
            observer.onConfigurationChanged(new Configuration());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(2, refreshes.get());
            Locale.setDefault(Locale.GERMAN);
            observer.onConfigurationChanged(new Configuration());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(2, refreshes.get());
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
            observer.onConfigurationChanged(new Configuration());
            observer.close();
            observer.close();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(2, refreshes.get());
            assertEquals(0, context.components);
            assertEquals(0, context.receivers);
            observer.start();
            Locale.setDefault(Locale.ENGLISH);
            observer.onConfigurationChanged(new Configuration());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(3, refreshes.get());
            assertEquals(3, events.get());
        } finally {
            observer.close();
            listener.close();
            Locale.setDefault(previous);
        }
    }

    private static final class RecordingContext extends ContextWrapper {
        int components, receivers;
        RecordingContext(Context context) { super(context); }
        @Override public Context getApplicationContext() { return this; }
        @Override public void registerComponentCallbacks(ComponentCallbacks callback) {
            components++;
            super.registerComponentCallbacks(callback);
        }
        @Override public void unregisterComponentCallbacks(ComponentCallbacks callback) {
            components--;
            super.unregisterComponentCallbacks(callback);
        }
        @Override public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
            receivers++;
            return super.registerReceiver(receiver, filter);
        }
        @Override public void unregisterReceiver(BroadcastReceiver receiver) {
            receivers--;
            super.unregisterReceiver(receiver);
        }
    }
}
