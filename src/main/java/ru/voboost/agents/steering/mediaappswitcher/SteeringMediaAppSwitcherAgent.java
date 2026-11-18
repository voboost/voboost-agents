package ru.voboost.agents.steering.mediaappswitcher;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.KeyEvent;

import ru.voboost.agents.*;
import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.media.apps.MediaAppsActiveSource;
import ru.voboost.agents.media.apps.MediaAppsAppCatalog;
import ru.voboost.agents.steering.*;

/** Cycles discovered user media apps on the stock-mapped steering star key. */
public final class SteeringMediaAppSwitcherAgent implements Agent {
    public static final String AGENT_ID = "steering-media-app-switcher";

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong catalogGeneration = new AtomicLong(0);
    private volatile MediaAppsAppCatalog catalog =
            MediaAppsAppCatalog.create(
                    0, java.util.Collections.<MediaAppsAppCatalog.Entry>emptyList(), null);
    private volatile String lastLaunchedPackage;
    private volatile String lastSharedPackage;
    private final MediaAppsActiveSource activeSource = MediaAppsActiveSource.production();

    private AgentContext agentContext;
    private Context context;
    private SteeringMediaAppSwitcherScanner scanner;
    private HandlerThread scanThread;
    private Handler scanHandler;
    private BroadcastReceiver packageReceiver;
    private SteeringTranslatorSinkHookCoordinator.Registration registration;
    private AgentContractBinding contract;

    @Override
    public void start(AgentContext agentContext) throws Throwable {
        this.agentContext = agentContext;
        AgentDiagnostics.info(AGENT_ID, "agent.start", "requested");
        contract = new SteeringMediaAppSwitcherContractSelector().select(agentContext);
        SteeringKeyManagerProfile profile = SteeringKeyManagerProfile.require(agentContext);
        AgentDiagnostics.info(
                AGENT_ID,
                "capability.detect",
                "matched",
                "profile",
                profile.name,
                "contract",
                contract.id());
        context = agentContext.androidContext();
        PackageManager packageManager = context.getPackageManager();
        scanner = new SteeringMediaAppSwitcherScanner(packageManager);
        try {
            catalog = scanner.scan(catalogGeneration.incrementAndGet(), Locale.getDefault());
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "catalog.scan",
                    "complete",
                    "generation",
                    catalog.generation(),
                    "app_count",
                    catalog.apps().size());
        } catch (Throwable failure) {
            // Discovery is an optional input. An empty snapshot preserves the
            // physical Source action until a later package lifecycle rescan.
            diagnoseFailure("catalog.scan", "failed_open", failure);
        }
        // Read-only cross-agent seam: the media-apps selection (if a source is
        // already active) seeds the launch cursor so the first star press picks
        // the NEXT app, never re-launches the current one. Unresolvable states
        // (no backend, nothing published) leave the cursor empty — an empty
        // catalog race then yields none_available, not a random launch.
        lastLaunchedPackage = activeSource.resolve();
        lastSharedPackage = lastLaunchedPackage;
        running.set(true);
        try {
            startPackageObserver();
            registration =
                    SteeringTranslatorSinkHookCoordinator.register(
                            agentContext,
                            SteeringTranslatorSinkHookCoordinator.Slot.MEDIA_APPS,
                            AGENT_ID,
                            new SteeringTranslatorSinkHookCoordinator.Client() {
                                @Override
                                public boolean onTranslated(KeyEvent raw, List<?> translated) {
                                    return handleTranslated(raw, translated);
                                }
                            });
        } catch (Throwable failure) {
            running.set(false);
            stopPackageObserver();
            closeContract();
            diagnoseFailure("agent.start", "failed", failure);
            throw failure;
        }
        AgentDiagnostics.info(
                AGENT_ID,
                "agent.start",
                "ready",
                "profile",
                profile.name,
                "app_count",
                catalog.apps().size());
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        AgentDiagnostics.debug(AGENT_ID, "config.change", "lifecycle_managed");
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)
                && registration == null
                && packageReceiver == null) {
            AgentDiagnostics.debug(AGENT_ID, "agent.stop", "already_stopped");
            return;
        }
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "requested");
        SteeringTranslatorSinkHookCoordinator.Registration current = registration;
        if (current != null) {
            current.close();
            if (registration == current) registration = null;
        }
        stopPackageObserver();
        closeContract();
        lastLaunchedPackage = null;
        lastSharedPackage = null;
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "complete");
    }

    private boolean handleTranslated(KeyEvent raw, List<?> translated) {
        if (!running.get()) {
            AgentDiagnostics.debug(AGENT_ID, "steering.key", "pass_through_not_running");
            return false;
        }
        int translatedCode = singleTranslatedCode(translated);
        if (!SteeringMediaAppSwitcherPolicy.owns(raw, translated)) {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "steering.key",
                    "pass_through_not_owned",
                    "raw_code",
                    raw.getKeyCode(),
                    "raw_action",
                    raw.getAction(),
                    "translated_count",
                    translated == null ? -1 : translated.size(),
                    "translated_code",
                    translatedCode);
            return false;
        }
        MediaAppsActiveSource.Selection shared = activeSource.selection();
        if (shared.available) {
            String sharedPackage = shared.packageName;
            if (sharedPackage == null
                    ? lastSharedPackage != null
                    : !sharedPackage.equals(lastSharedPackage)) {
                lastLaunchedPackage = sharedPackage;
            }
            lastSharedPackage = sharedPackage;
        }
        MediaAppsAppCatalog.Entry next = catalog.pickAfter(lastLaunchedPackage);
        if (next == null) {
            AgentDiagnostics.debug(AGENT_ID, "media_app.select", "none_available");
            return false;
        }
        try {
            Intent launch =
                    context.getPackageManager().getLaunchIntentForPackage(next.packageName());
            if (launch == null || launch.resolveActivity(context.getPackageManager()) == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "media_app.launch",
                        "pass_through_unresolvable",
                        "package",
                        next.packageName());
                return false;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // Synchronous by contract: absorb this SHORT only after startActivity returns.
            context.startActivity(launch);
            lastLaunchedPackage = next.packageName();
            // Publish the new selection through the same durable pair the
            // media-apps agent writes, so both agents agree on the active
            // source. A failed publish is non-fatal: the local cursor above
            // still prevents a same-session relaunch.
            if (activeSource.publish(lastLaunchedPackage)) lastSharedPackage = lastLaunchedPackage;
            AgentDiagnostics.info(
                    AGENT_ID, "media_app.launch", "complete", "package", next.packageName());
            return true;
        } catch (Throwable failure) {
            diagnoseFailure(
                    "media_app.launch", "failed_open", failure, "package", next.packageName());
            return false;
        }
    }

    private void startPackageObserver() {
        scanThread = new HandlerThread("voboost-steering-media-scan");
        scanThread.start();
        scanHandler = new Handler(scanThread.getLooper());
        packageReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ignored, Intent intent) {
                        Handler handler = scanHandler;
                        if (handler == null) return;
                        handler.removeCallbacksAndMessages(null);
                        handler.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        rescanCatalog();
                                    }
                                });
                    }
                };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme("package");
        context.registerReceiver(packageReceiver, filter);
        AgentDiagnostics.debug(AGENT_ID, "package_observer.start", "complete");
    }

    private void stopPackageObserver() {
        BroadcastReceiver receiver = packageReceiver;
        packageReceiver = null;
        if (receiver != null && context != null) {
            try {
                context.unregisterReceiver(receiver);
            } catch (IllegalArgumentException notRegistered) {
                // Registration can fail after the receiver object is created.
                // Cleanup must still release the worker and contract binding.
                AgentDiagnostics.debug(
                        AGENT_ID, "package_observer.stop", "receiver_not_registered");
            }
        }
        Handler handler = scanHandler;
        scanHandler = null;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        HandlerThread thread = scanThread;
        scanThread = null;
        if (thread != null) thread.quitSafely();
        AgentDiagnostics.debug(AGENT_ID, "package_observer.stop", "complete");
    }

    private void rescanCatalog() {
        if (!running.get()) return;
        try {
            MediaAppsAppCatalog next =
                    scanner.scan(catalogGeneration.incrementAndGet(), Locale.getDefault());
            catalog = next;
            String last = lastLaunchedPackage;
            if (last != null && next.find(last) == null) lastLaunchedPackage = null;
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "catalog.scan",
                    "complete",
                    "generation",
                    next.generation(),
                    "app_count",
                    next.apps().size());
        } catch (Throwable failure) {
            diagnoseFailure("catalog.scan", "failed_keep_previous", failure);
        }
    }

    private static void diagnoseFailure(
            String event, String outcome, Throwable failure, Object... fields) {
        Object[] details = new Object[fields.length + 6];
        System.arraycopy(fields, 0, details, 0, fields.length);
        details[fields.length] = "exception";
        details[fields.length + 1] = AgentDiagnostics.failureClass(failure);
        details[fields.length + 2] = "message";
        details[fields.length + 3] = AgentDiagnostics.failureMessage(failure);
        details[fields.length + 4] = "stack";
        details[fields.length + 5] = AgentDiagnostics.failureStack(failure);
        AgentDiagnostics.error(AGENT_ID, event, outcome, details);
    }

    private void closeContract() {
        AgentContractBinding current = contract;
        contract = null;
        if (current != null) current.close();
    }

    private static int singleTranslatedCode(List<?> translated) {
        if (translated == null || translated.size() != 1) return Integer.MIN_VALUE;
        Object value = translated.get(0);
        return value instanceof KeyEvent ? ((KeyEvent) value).getKeyCode() : Integer.MIN_VALUE;
    }
}
