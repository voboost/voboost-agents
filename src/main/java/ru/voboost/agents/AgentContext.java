package ru.voboost.agents;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;

import android.content.Context;

import org.json.JSONObject;

import ru.voboost.reflect.Reflect;

/**
 * Per-agent runtime services. Created by AgentEntry for each started agent
 * from its config slice. Agents retain and tear down the hook/task handles they
 * create through this context; the context does not maintain a second registry.
 *
 * Runtime scope: hooker (LSPlant facade), scheduler, reflection, config and diagnostics.
 * targetClassLoader/androidContext are resolved lazily (the app classloader
 * at the time of the hook call; the app Context via ActivityThread).
 */
public final class AgentContext {
    private static final String TAG = "voboost-ctx";

    private final String agentId;
    private volatile AgentConfig config;
    private final AgentRuntimeFacts runtimeFacts;
    private final HookEngine hooker;
    private final AgentScheduler scheduler;
    private final AgentSettingsTabs settingsTabs;
    private final ru.voboost.ui.AgentUi ui;
    private final Reflect reflect;
    private final Context androidContextOverride;
    private final ClassLoader targetClassLoaderOverride;
    private final String processNameOverride;
    private final AtomicLong faultSequence = new AtomicLong();
    private volatile FaultReporter faultReporter = FaultReporter.NONE;

    /** Runtime-owned callback health transition, fenced to one agent lifecycle. */
    interface FaultReporter {
        FaultReporter NONE =
                new FaultReporter() {
                    @Override
                    public void report(
                            long sequence,
                            String key,
                            String reason,
                            JSONObject details,
                            boolean terminal) {
                        AgentLog.debug(
                                TAG,
                                "FaultReporter.NONE.report: seq="
                                        + sequence
                                        + " key="
                                        + key
                                        + " reason="
                                        + reason
                                        + " terminal="
                                        + terminal);
                    }

                    @Override
                    public void clear(long sequence, String key) {
                        AgentLog.debug(
                                TAG, "FaultReporter.NONE.clear: seq=" + sequence + " key=" + key);
                    }
                };

        void report(long sequence, String key, String reason, JSONObject details, boolean terminal);

        void clear(long sequence, String key);
    }

    private AgentContext(
            String agentId,
            AgentConfig config,
            AgentRuntimeFacts runtimeFacts,
            HookEngine hooker,
            AgentScheduler scheduler,
            Reflect reflect,
            Context androidContextOverride,
            ClassLoader targetClassLoaderOverride,
            String processNameOverride) {
        this.agentId = agentId;
        this.config = config;
        this.runtimeFacts = runtimeFacts;
        this.hooker = hooker;
        this.scheduler = scheduler;
        this.reflect = reflect;
        this.androidContextOverride = androidContextOverride;
        this.targetClassLoaderOverride = targetClassLoaderOverride;
        this.processNameOverride = processNameOverride;
        this.settingsTabs = AgentSettingsTabRegistry.forAgent(agentId);
        this.ui = ru.voboost.ui.AgentUi.forOwner(agentId);
    }

    /** Build a context from the agent's desired-state config slice. */
    public static AgentContext create(String agentId, JSONObject configJson) {
        return create(
                agentId,
                configJson,
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE));
    }

    /** Build a lifecycle context from config plus root-owned immutable facts. */
    public static AgentContext create(
            String agentId, JSONObject configJson, AgentRuntimeFacts runtimeFacts) {
        AgentConfig config = new AgentConfig(configJson, true);
        AgentContext ctx =
                new AgentContext(
                        agentId,
                        config,
                        java.util.Objects.requireNonNull(runtimeFacts, "runtime-facts"),
                        new HookEngine(agentId),
                        new AgentScheduler(agentId),
                        new Reflect(),
                        null,
                        null,
                        null);
        return ctx;
    }

    /**
     * Composed-agent slice: same agent identity and runtime services (hooker, scheduler,
     * reflect, overrides, fault channel) with a different config view. Composition owners
     * must not build a second engine stack — a derived runtime keeps every sub-runtime on
     * the owning context's hook seam and fault fence, so a composition teardown remains
     * exhaustive on every host.
     */
    public static AgentContext createDerived(AgentContext parent, JSONObject configJson) {
        java.util.Objects.requireNonNull(parent, "parent-context");
        AgentLog.debug(
                TAG,
                "createDerived: agentId="
                        + parent.agentId
                        + " configJson="
                        + (configJson == null ? "null" : configJson.length() + " chars"));
        AgentContext derived =
                new AgentContext(
                        parent.agentId,
                        new AgentConfig(configJson, true),
                        parent.runtimeFacts,
                        parent.hooker,
                        parent.scheduler,
                        parent.reflect,
                        parent.androidContextOverride,
                        parent.targetClassLoaderOverride,
                        parent.processNameOverride);
        derived.faultReporter = parent.faultReporter;
        return derived;
    }

    /** Package-owned host fixture seam; production injection resolves both values dynamically. */
    static AgentContext createFixture(
            String agentId,
            JSONObject configJson,
            AgentRuntimeFacts runtimeFacts,
            Context androidContext,
            ClassLoader targetClassLoader,
            String processName) {
        AgentLog.debug(TAG, "createFixture(1): agentId=" + agentId + " processName=" + processName);
        return createFixture(
                agentId,
                configJson,
                runtimeFacts,
                androidContext,
                targetClassLoader,
                processName,
                new HookEngine(agentId),
                new AgentScheduler(agentId));
    }

    /** Explicit host fixture boundary with injected hook/scheduler implementations. */
    static AgentContext createFixture(
            String agentId,
            JSONObject configJson,
            AgentRuntimeFacts runtimeFacts,
            Context androidContext,
            ClassLoader targetClassLoader,
            String processName,
            HookEngine hooker,
            AgentScheduler scheduler) {
        AgentLog.debug(TAG, "createFixture(2): agentId=" + agentId + " processName=" + processName);
        if (androidContext == null || targetClassLoader == null) {
            AgentLog.debug(TAG, "createFixture: null context or loader, throwing");
            throw new IllegalArgumentException("fixture-runtime-boundary-required");
        }
        if (processName == null || processName.isEmpty()) {
            AgentLog.debug(TAG, "createFixture: empty process, throwing");
            throw new IllegalArgumentException("fixture-process-required");
        }
        if (hooker == null || scheduler == null) {
            AgentLog.debug(TAG, "createFixture: null hooker or scheduler, throwing");
            throw new IllegalArgumentException("fixture-service-boundary-required");
        }
        AgentContext ctx =
                new AgentContext(
                        agentId,
                        new AgentConfig(configJson, true),
                        java.util.Objects.requireNonNull(runtimeFacts, "runtime-facts"),
                        hooker,
                        scheduler,
                        new Reflect(),
                        androidContext,
                        targetClassLoader,
                        processName);
        AgentLog.debug(TAG, "createFixture: context created for agentId=" + agentId);
        return ctx;
    }

    String processNameOverride() {
        AgentLog.debug(TAG, "processNameOverride: " + processNameOverride);
        return processNameOverride;
    }

    public String agentId() {
        return agentId;
    }

    public AgentConfig config() {
        return config;
    }

    public AgentRuntimeFacts runtimeFacts() {
        return runtimeFacts;
    }

    AgentConfig replaceConfig(AgentConfig replacement) {
        AgentLog.debug(
                TAG,
                "replaceConfig: agentId="
                        + agentId
                        + " replacement="
                        + (replacement == null ? "null" : "present"));
        AgentConfig isolated =
                new AgentConfig(
                        replacement == null ? new JSONObject() : replacement.jsonCopy(), true);
        config = isolated;
        AgentLog.debug(TAG, "replaceConfig: config replaced");
        return isolated;
    }

    public HookEngine hooker() {
        return hooker;
    }

    public AgentScheduler scheduler() {
        return scheduler;
    }

    /** Settings-tab authority bound to this exact agent ID and signed catalog declaration. */
    public AgentSettingsTabs settingsTabs() {
        return settingsTabs;
    }

    /** UI declaration facade bound to this exact agent id (mount/event owner). */
    public ru.voboost.ui.AgentUi ui() {
        return ui;
    }

    public Reflect reflect() {
        return reflect;
    }

    /** Publish a recoverable callback failure while the agent remains operational. */
    public void reportRetryableFault(String key, String reason, JSONObject details) {
        AgentLog.debug(
                TAG,
                "reportRetryableFault: agentId=" + agentId + " key=" + key + " reason=" + reason);
        FaultReporter reporter = faultReporter;
        if (reporter == FaultReporter.NONE) {
            AgentLog.debug(TAG, "reportRetryableFault: no reporter, returning");
            return;
        }
        long seq = faultSequence.incrementAndGet();
        AgentLog.debug(TAG, "reportRetryableFault: seq=" + seq);
        reporter.report(seq, key, reason, copyDetails(details), false);
    }

    /** Publish a terminal callback failure for this exact lifecycle generation. */
    public void reportTerminalFault(String key, String reason, JSONObject details) {
        AgentLog.debug(
                TAG,
                "reportTerminalFault: agentId=" + agentId + " key=" + key + " reason=" + reason);
        FaultReporter reporter = faultReporter;
        if (reporter == FaultReporter.NONE) {
            AgentLog.debug(TAG, "reportTerminalFault: no reporter, returning");
            return;
        }
        long seq = faultSequence.incrementAndGet();
        AgentLog.debug(TAG, "reportTerminalFault: seq=" + seq);
        reporter.report(seq, key, reason, copyDetails(details), true);
    }

    /** Clear only the recoverable fault owned by {@code key}. */
    public void clearFault(String key) {
        AgentLog.debug(TAG, "clearFault: agentId=" + agentId + " key=" + key);
        FaultReporter reporter = faultReporter;
        if (reporter == FaultReporter.NONE) {
            AgentLog.debug(TAG, "clearFault: no reporter, returning");
            return;
        }
        long seq = faultSequence.incrementAndGet();
        AgentLog.debug(TAG, "clearFault: seq=" + seq);
        reporter.clear(seq, key);
    }

    void bindFaultReporter(FaultReporter reporter) {
        AgentLog.debug(
                TAG,
                "bindFaultReporter: agentId="
                        + agentId
                        + " reporter="
                        + (reporter == null ? "null" : reporter.getClass().getName()));
        if (reporter == null || reporter == FaultReporter.NONE) {
            AgentLog.debug(TAG, "bindFaultReporter: null or NONE, throwing");
            throw new IllegalArgumentException("managed-fault-reporter-required");
        }
        if (faultReporter != FaultReporter.NONE) {
            AgentLog.debug(TAG, "bindFaultReporter: already bound, throwing");
            throw new IllegalStateException("fault-reporter-already-bound");
        }
        faultReporter = reporter;
        AgentLog.debug(TAG, "bindFaultReporter: bound");
    }

    /** Revoke the lifecycle capability before stop; queued reports remain controller-fenced. */
    void closeFaultChannel() {
        AgentLog.debug(TAG, "closeFaultChannel: agentId=" + agentId);
        faultReporter = FaultReporter.NONE;
    }

    private static JSONObject copyDetails(JSONObject details) {
        if (details == null) {
            AgentLog.debug(TAG, "copyDetails: null, returning empty");
            return new JSONObject();
        }
        try {
            return new JSONObject(details.toString());
        } catch (Throwable failure) {
            AgentLog.debug(TAG, "copyDetails: copy failed, returning empty");
            return new JSONObject();
        }
    }

    /** Exact target application class loader selected by the injection boundary. */
    public ClassLoader targetClassLoader() {
        ClassLoader loader =
                targetClassLoaderOverride == null
                        ? Reflect.targetClassLoader()
                        : targetClassLoaderOverride;
        return loader;
    }

    /** Resolve the current host Application without retaining an Activity. */
    public Context androidContext() {
        if (androidContextOverride != null) {
            return androidContextOverride;
        }
        try {
            Class<?> activityThread = reflect.use("android.app.ActivityThread");
            Method currentApplication = activityThread.getDeclaredMethod("currentApplication");
            Object application = currentApplication.invoke(null);
            Context result = application instanceof Context ? (Context) application : null;
            return result;
        } catch (Throwable failure) {
            AgentLog.error(TAG, "androidContext unavailable: " + failure);
            return null;
        }
    }
}
