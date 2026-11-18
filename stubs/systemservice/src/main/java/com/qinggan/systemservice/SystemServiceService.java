package com.qinggan.systemservice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Foreground service that keeps the {@code com.qinggan.systemservice} process
 * alive so the voboost-inject daemon can exercise the signed DEX agent runtime.
 *
 * <p>The service runs in the foreground with a persistent low-priority
 * notification. The actual SystemService business logic is intentionally minimal
 * here: the fixture exposes the OEM-shaped classes used by injected agents, so
 * the host process only needs to stay alive.
 */
public class SystemServiceService extends Service {
    /** Log tag. */
    private static final String TAG = "SystemServiceService";

    /** Notification channel id (low importance, no sound). */
    private static final String CHANNEL_ID = "voboost_systemservice_foreground";

    /** Notification id used for {@link #startForeground(int, Notification)}. */
    private static final int NOTIFICATION_ID = 1;

    /** Human-readable channel name shown in system settings. */
    private static final String CHANNEL_NAME = "SystemService stub foreground service";

    /** Loop sleep interval (ms) for the keep-alive worker thread. */
    private static final long KEEP_ALIVE_SLEEP_MS = 60_000L;

    /** Background keep-alive thread. */
    private Thread keepAliveThread;

    /** Flag controlling the keep-alive loop. */
    private volatile boolean running = false;

    @Override
    public final void onCreate() {
        super.onCreate();
        createNotificationChannel();
        Notification notification = buildNotification();
        startForeground(NOTIFICATION_ID, notification);
        // Models systemservice finishing early init and wiring the live binder
        // to CanBusService. Before this point, CanBusManager.getInstance()
        // throws IllegalStateException (!isConnected) and the Forced EV agent
        // must retry on the next observer fire — the readiness window modelled
        // by CanBusManager.isConnected().
        com.qinggan.canbus.CanBusManager.markConnected();
        startKeepAliveLoop();
        Log.i(TAG, "SystemService foreground service started");
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        // Sticky restart: if the process is killed, Android restarts the service
        // with a null intent, keeping the process alive for the inject daemon.
        return START_STICKY;
    }

    @Override
    public IBinder onBind(final Intent intent) {
        // Not a bound service.
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (keepAliveThread != null) {
            keepAliveThread.interrupt();
        }
        Log.i(TAG, "SystemService foreground service destroyed");
        super.onDestroy();
    }

    /** Creates the low-importance notification channel required on API 26+. */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps the SystemService agent fixture process alive");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    /** Builds the persistent foreground notification. */
    private Notification buildNotification() {
        return new Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("SystemService stub")
            .setContentText("Running (voboost injection target)")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setOngoing(true)
            .build();
    }

    /**
     * Starts a daemon thread that sleeps in a loop. The thread itself does no
     * real work: its only purpose is to keep the process address space mapped
     * so the daemon can inject into it.
     */
    private void startKeepAliveLoop() {
        running = true;
        keepAliveThread = new Thread(() -> {
            while (running && !Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(KEEP_ALIVE_SLEEP_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, "SystemServiceKeepAlive");
        keepAliveThread.setDaemon(true);
        keepAliveThread.start();
    }

    /**
     * Convenience helper to start the foreground service from a context.
     *
     * @param context context used to start the service
     */
    public static void start(final Context context) {
        Intent intent = new Intent(context, SystemServiceService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }
}
