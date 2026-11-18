package ru.voboost.ui.qinggan;

import java.util.Map;
import java.util.WeakHashMap;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentLog;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.ui.Lang;

/**
 * T-Box version-row startup gesture for the {@code ui-qinggan} executor:
 * the hidden-mode recovery path into the interface mode.
 *
 * <p>The stock Settings app opens its engineering menus through five quick
 * taps on the Software/Hardware version rows; the T-Box hardware version row
 * carries no stock listener. This hook attaches the same five-tap gesture to
 * that row and, on completion, submits the one-line startup escalation
 * {@code radio|voboost-startup:interface} through the agent pipe. The daemon
 * authorizes exactly this line from this executor (hidden→interface only),
 * commits the canonical plan and pushes the fresh desired document; the
 * dormant settings module delivered in hidden mode then starts live and the
 * Voboost tab mounts without restarting the Settings app.
 *
 * <p>Fail-closed by construction: the hook installs only when the stock
 * {@code SystemFragment.onCreateView} seam and the
 * {@code kv_tbox_mpu_res_version} row resolve; on any other contract (e.g.
 * an A11 build without the row) the gesture simply never arms.
 */
public final class HookSystemStartupGesture implements AutoCloseable {

    private static final String TAG = "ui-qinggan-gesture";
    private static final String SYSTEM_FRAGMENT =
            "com.qinggan.app.setting.module.system.SystemFragment";

    /** Visible "T-Box hardware version" row of the System version block. */
    private static final String TBOX_ROW_ID = "kv_tbox_mpu_res_version";

    /** The Voboost settings tab id (SettingsAgent shows surface/tab). */
    private static final String VOBOOST_TAB = "voboost";

    /** Mirrors the stock five-tap / 500 ms SystemFragment gesture. */
    static final int REQUIRED_TAPS = 5;

    static final long TAP_WINDOW_MS = 500L;

    /** Ack poll cadence/deadline, mirroring SettingsMutations. */
    static final long ACK_DEADLINE_MS = 10_000L;

    static final long ACK_POLL_INTERVAL_MS = 250L;

    /** The one authorized escalation line (daemon route mirrors these). */
    static final String ESCALATION_TYPE = "radio";

    static final String ESCALATION_PAYLOAD = "voboost-startup:interface";

    private final HookEngine hooker;
    private final AgentScheduler scheduler;
    private final ru.voboost.reflect.Reflect reflect;
    private final Map<View, Boolean> rows = new WeakHashMap<>();
    private AgentScheduler.Task ackTask;
    private long lifetime;
    private final StartupTapCounter counter =
            new StartupTapCounter(
                    REQUIRED_TAPS,
                    TAP_WINDOW_MS,
                    new StartupTapCounter.Clock() {
                        @Override
                        public long now() {
                            return System.nanoTime() / 1_000_000L;
                        }
                    });
    private final StartupGestureGate gate = new StartupGestureGate();

    private HookHandle onCreateViewHook;
    private HookHandle onResumeHook;
    private volatile boolean running;

    private HookSystemStartupGesture(AgentContext context) {
        this.hooker = context.hooker();
        this.scheduler = context.scheduler();
        this.reflect = context.reflect();
    }

    /** Opens the gesture binding; never null. {@link #start()} probes the seam. */
    static HookSystemStartupGesture open(AgentContext context) {
        return new HookSystemStartupGesture(context);
    }

    /** Installs the seam. Returns false (and cleans up) when it is absent. */
    synchronized boolean start() {
        if (running) return true;
        lifetime++;
        try {
            HookHandle handle =
                    hooker.hook(
                            hooker.method(
                                    SYSTEM_FRAGMENT,
                                    "onCreateView",
                                    LayoutInflater.class,
                                    ViewGroup.class,
                                    Bundle.class),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    if (param.result() instanceof View) {
                                        attachRow((View) param.result());
                                    }
                                }
                            });
            if (!handle.installed()) {
                AgentDiagnostics.info(TAG, "gesture.start", "no-seam");
                return false;
            }
            onCreateViewHook = handle;
            HookHandle resumed =
                    hooker.hook(
                            hooker.method(SYSTEM_FRAGMENT, "onResume"),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    Object view = reflect.call(param.thiz(), "getView");
                                    if (view instanceof View) attachRow((View) view);
                                }
                            });
            if (!resumed.installed()) {
                close();
                return false;
            }
            onResumeHook = resumed;
            running = true;
            AgentDiagnostics.info(TAG, "gesture.start", "active", "row", TBOX_ROW_ID);
            return true;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.error(
                    TAG,
                    "gesture.start",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            close();
            return false;
        }
    }

    @Override
    public void close() {
        final Map<View, Boolean> detached;
        final HookHandle created;
        final HookHandle resumed;
        final AgentScheduler.Task poller;
        synchronized (this) {
            running = false;
            lifetime++;
            poller = ackTask;
            ackTask = null;
            gate.onTerminal();
            detached = new WeakHashMap<>(rows);
            rows.clear();
            created = onCreateViewHook;
            resumed = onResumeHook;
            onCreateViewHook = null;
            onResumeHook = null;
        }
        if (poller != null) poller.cancel();
        if (created != null) created.unhook();
        if (resumed != null) resumed.unhook();
        if (!detached.isEmpty())
            scheduler.runOnMainThreadAndWait(
                    new Runnable() {
                        @Override
                        public void run() {
                            for (Map.Entry<View, Boolean> entry : detached.entrySet()) {
                                View row = entry.getKey();
                                if (row != null) {
                                    row.setOnClickListener(null);
                                    row.setClickable(entry.getValue());
                                }
                            }
                        }
                    });
    }

    private synchronized void attachRow(View root) {
        if (!running) return;
        try {
            int rowId =
                    root.getResources()
                            .getIdentifier(TBOX_ROW_ID, "id", root.getContext().getPackageName());
            if (rowId == 0) {
                return; // foreign layout: fail closed, no listener
            }
            View row = root.findViewById(rowId);
            if (row == null || row.hasOnClickListeners()) {
                return;
            }
            // The stock T-Box row carries no click listener (initListener
            // never attaches one), so an own listener cannot collide.
            rows.put(row, row.isClickable());
            row.setClickable(true);
            row.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            onRowTapped(view);
                        }
                    });
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.error(
                    TAG,
                    "gesture.attach",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private synchronized void onRowTapped(View row) {
        if (!running) return;
        boolean tabMounted =
                QingganExecutor.mountFor(QingganExecutor.SURFACE_SETTING, VOBOOST_TAB) != null;
        if (!gate.tapCounts(tabMounted)) {
            return;
        }
        if (!counter.tap()) {
            return;
        }
        if (!gate.markInFlight()) return;
        notifyUser(row);
        submitEscalation();
    }

    private void notifyUser(View row) {
        try {
            String text =
                    Lang.of(
                                    "ru",
                                    "Voboost: включаю интерфейс настроек",
                                    "en",
                                    "Voboost: enabling the settings interface")
                            .resolve(QingganExecutor.effectiveLanguage());
            Toast.makeText(row.getContext(), text, Toast.LENGTH_SHORT).show();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            // The gesture stays functional without the toast.
            AgentDiagnostics.error(
                    TAG,
                    "gesture.toast",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private void submitEscalation() {
        final long requestId =
                AgentEvents.emit(QingganExecutor.AGENT_ID, ESCALATION_TYPE, ESCALATION_PAYLOAD);
        if (requestId < 0L) {
            AgentDiagnostics.error(TAG, "gesture.submit", "emit-failed");
            gate.onTerminal();
            return;
        }
        AgentDiagnostics.info(TAG, "gesture.submit", "sent", "requestId", Long.toString(requestId));
        final long epoch = lifetime;
        final long deadline = System.nanoTime() + ACK_DEADLINE_MS * 1_000_000L;
        scheduler.retry(
                new AgentScheduler.RetryPolicy(41, ACK_POLL_INTERVAL_MS),
                new AgentScheduler.RetryStep() {
                    @Override
                    public AgentScheduler.Decision step() {
                        synchronized (HookSystemStartupGesture.this) {
                            if (!running || lifetime != epoch || System.nanoTime() >= deadline)
                                return AgentScheduler.Decision.STOP;
                        }
                        String snapshot = AgentEvents.pollMutationAck(requestId);
                        if (snapshot == null) return AgentScheduler.Decision.RETRY;
                        synchronized (HookSystemStartupGesture.this) {
                            if (!running || lifetime != epoch) return AgentScheduler.Decision.STOP;
                            AgentEntry.applyDesiredSnapshot(snapshot);
                        }
                        return AgentScheduler.Decision.STOP;
                    }
                },
                new AgentScheduler.TaskRegistration() {
                    @Override
                    public void registered(AgentScheduler.Task task) {
                        ackTask = task;
                    }
                },
                new AgentScheduler.RetryCompletion() {
                    @Override
                    public void completed(
                            AgentScheduler.Task task, AgentScheduler.CompletionReason reason) {
                        synchronized (HookSystemStartupGesture.this) {
                            if (ackTask == task && lifetime == epoch) {
                                ackTask = null;
                                gate.onTerminal();
                            }
                        }
                    }
                });
        AgentLog.debug(TAG, "startup gesture submitted; ack poll armed");
    }
}
