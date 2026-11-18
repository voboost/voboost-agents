package ru.voboost.agents.media.apps;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONObject;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.AgentState;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Shared process-local lifecycle for the two physical media-app agents. */
abstract class MediaAppsRuntimeBase implements AgentAsync {
    interface Profile {
        String family();
    }

    interface RowFactory {
        Object create(MediaAppsAppCatalog.Entry entry) throws Throwable;
    }

    private static final String MEDIA_ENUM = "com.qinggan.media.helper.MediaEnum";
    private static final String MEDIA_JUMP_UTILS = "com.qinggan.media.helper.app.MediaJumpUtils";
    private static final long PACKAGE_DEBOUNCE_MS = 300L;
    private static final String SHARED_STATE_OWNER = "media-apps";
    private static final String SHARED_SELECTION_KEY = "media-selected-package";

    private final String agentId;
    private final String expectedHostPackage;

    final Object lock = new Object();
    final List<HookHandle> hooks = new ArrayList<>();
    final MediaAppsRowRegistry rowRegistry = new MediaAppsRowRegistry();

    AgentContext agentContext;
    Context androidContext;
    Handler main;
    MediaAppsEnumBridge bridge;
    Profile profile;

    private final IdentityHashMap<Object, Surface> surfaces = new IdentityHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean stopped = new AtomicBoolean(false);
    private final AtomicBoolean failed = new AtomicBoolean(false);
    private final ThreadLocal<Boolean> internalRefresh = new ThreadLocal<>();
    private AgentReadinessCallback readiness;
    private MediaAppsHookErrorBreaker breaker;
    private BroadcastReceiver packageReceiver;
    private boolean receiverRegistered;
    private AgentScheduler.Task scanTask;
    private MediaAppsScanDebouncer scanDebouncer;
    private MediaAppsAppCatalog catalog;
    private boolean catalogReady;
    private Object mediaConfigDelegate;
    private Set<Object> supportMedias;
    private Set<Object> controlMedias;
    private Map<Object, Object> mediaControlMap;
    private Object mediaManager;
    private Object bridgeControl;
    private boolean addedSupport;
    private boolean addedControl;
    private boolean createdBridgeControl;
    private boolean startReported;

    MediaAppsRuntimeBase(String agentId, String expectedHostPackage) {
        if (agentId == null || agentId.trim().isEmpty()) {
            throw new IllegalArgumentException("media-apps-agent-id-required");
        }
        if (expectedHostPackage == null || expectedHostPackage.trim().isEmpty()) {
            throw new IllegalArgumentException("media-apps-host-package-required");
        }
        this.agentId = agentId;
        this.expectedHostPackage = expectedHostPackage;
    }

    abstract Profile detectProfile(ClassLoader loader);

    abstract void installProfileHooks(Profile profile) throws Throwable;

    @Override
    public final AgentStartHandle startAsync(
            AgentContext context, long lifecycleGeneration, AgentReadinessCallback callback) {
        if (context == null || callback == null || lifecycleGeneration < 0) {
            throw new IllegalArgumentException("media-apps-start-input-required");
        }
        synchronized (lock) {
            if (agentContext != null) {
                AgentDiagnostics.error(agentId, "agent.start", "rejected-already-started");
                throw new IllegalStateException("media-apps-already-started");
            }
            agentContext = context;
            readiness = callback;
        }
        AgentDiagnostics.info(
                agentId,
                "agent.start",
                "requested",
                "lifecycle_generation",
                lifecycleGeneration,
                "host_package",
                expectedHostPackage);
        androidContext = context.androidContext();
        if (androidContext == null) {
            reportFailure("android-context-unavailable", null);
            return cancellation();
        }
        main = new Handler(Looper.getMainLooper());
        scanDebouncer =
                new MediaAppsScanDebouncer(
                        new MediaAppsScanDebouncer.CallbackQueue() {
                            @Override
                            public void remove(Runnable callback) {
                                main.removeCallbacks(callback);
                            }

                            @Override
                            public void post(Runnable callback, long delayMs) {
                                if (delayMs > 0) main.postDelayed(callback, delayMs);
                                else main.post(callback);
                            }
                        },
                        new MediaAppsScanDebouncer.Listener() {
                            @Override
                            public void start(long generation) {
                                startScan(generation);
                            }
                        });
        breaker =
                new MediaAppsHookErrorBreaker(
                        new MediaAppsHookErrorBreaker.Listener() {
                            @Override
                            public void tripped(String where, Throwable failure) {
                                reportFailure("media-hook-breaker-" + where, failure);
                            }
                        });
        if (!main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        bootstrap();
                    }
                })) {
            reportFailure("media-main-dispatch-failed", null);
        }
        return cancellation();
    }

    @Override
    public final void onConfigChanged(AgentConfig config) {
        // The logical checkbox has no parameters. Semantic changes are
        // represented by the two desired entries being started/stopped.
        AgentDiagnostics.debug(agentId, "agent.config", "ignored-checkbox-only");
    }

    @Override
    public final void stop() {
        stopped.set(true);
        AgentDiagnostics.debug(agentId, "agent.stop", "requested");
        running.set(false);
        Handler handler = main;
        if (handler == null || Looper.myLooper() == Looper.getMainLooper()) {
            stopOnMain();
            return;
        }
        agentContext
                .scheduler()
                .runOnMainThreadAndWait(
                        new Runnable() {
                            @Override
                            public void run() {
                                stopOnMain();
                            }
                        });
    }

    final void installRequired(Member member, HookMethod callback, String reason) {
        if (member == null) throw new IllegalStateException(reason + "-missing");
        AgentDiagnostics.debug(agentId, "hook.install", "requested", "hook", reason);
        HookHandle hook = agentContext.hooker().hook(member, callback);
        if (!hook.installed()) {
            for (int i = hooks.size() - 1; i >= 0; i--) hooks.get(i).unhook();
            hooks.clear();
            throw new IllegalStateException(reason + "-hook-failed");
        }
        hooks.add(hook);
        AgentDiagnostics.debug(
                agentId, "hook.install", "installed", "hook", reason, "count", hooks.size());
    }

    final Member method(String className, String name, Object... parameterTypes) {
        return (Member) agentContext.hooker().method(className, name, parameterTypes);
    }

    final HookMethod fillDataHook(final RowFactory rowFactory) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                if (!running.get()) return;
                try {
                    Object raw = param.arg(0);
                    if (!(raw instanceof List)) return;
                    Object surface = param.thiz();
                    boolean refresh = Boolean.TRUE.equals(internalRefresh.get());
                    Surface state;
                    synchronized (lock) {
                        state = surfaces.get(surface);
                        if (!refresh || state == null) {
                            state = new Surface(new ArrayList<Object>((List<?>) raw), rowFactory);
                            surfaces.put(surface, state);
                            AgentDiagnostics.debug(
                                    agentId,
                                    "surface.capture",
                                    "baseline-recorded",
                                    "rows",
                                    state.baseline.size(),
                                    "surfaces",
                                    surfaces.size());
                        }
                        if (!catalogReady) {
                            AgentDiagnostics.debug(
                                    agentId, "surface.project", "deferred-catalog-not-ready");
                            return;
                        }
                    }
                    MediaAppsListPolicy.Projection projected = project(state.baseline, rowFactory);
                    rowRegistry.replace(surface, projected.identities());
                    param.setResult(param.invokeOriginal(new Object[] {surface, projected.rows()}));
                    AgentDiagnostics.debug(
                            agentId,
                            "surface.project",
                            "applied",
                            "baseline_rows",
                            state.baseline.size(),
                            "projected_rows",
                            projected.rows().size(),
                            "managed_rows",
                            projected.identities().size());
                } catch (Throwable failure) {
                    callbackError("fill-data", failure);
                    // Fail open: when projection fails before invokeOriginal,
                    // the OEM original still receives its untouched list.
                }
            }
        };
    }

    final HookMethod binderHook(
            final String rowField,
            final String bindingField,
            final String textField,
            final String iconField) {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) {
                if (!running.get() || param.throwable() != null) return;
                try {
                    Object row = readField(param.thiz(), rowField);
                    MediaAppsAppCatalog.Entry entry = rowRegistry.find(row);
                    if (entry == null) return;
                    Object owner =
                            bindingField == null
                                    ? param.thiz()
                                    : readField(param.thiz(), bindingField);
                    Object text = readField(owner, textField);
                    Object icon = readField(owner, iconField);
                    if (!(text instanceof TextView) || !(icon instanceof ImageView)) {
                        throw new IllegalStateException("media-row-view-contract-mismatch");
                    }
                    ((TextView) text).setText(entry.label());
                    Drawable drawable =
                            androidContext
                                    .getPackageManager()
                                    .getApplicationIcon(entry.packageName());
                    ((ImageView) icon).setImageDrawable(drawable);
                    AgentDiagnostics.debug(
                            agentId, "media-row.bind", "complete", "package", entry.packageName());
                } catch (Throwable failure) {
                    callbackError("bind-row", failure);
                    // The OEM binder already completed; its resource label/icon
                    // remain as a safe fallback for this row.
                }
            }
        };
    }

    final HookMethod exactRowClickHook(final String rowField, final boolean finishActivity) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                if (!running.get()) return;
                try {
                    Object row =
                            rowField == null ? param.arg(0) : readField(param.thiz(), rowField);
                    MediaAppsAppCatalog.Entry entry = rowRegistry.find(row);
                    if (entry == null) return;
                    AgentDiagnostics.debug(
                            agentId,
                            "media-row.click",
                            "intercepted",
                            "package",
                            entry.packageName(),
                            "finish_activity",
                            finishActivity);
                    activateAndLaunch(entry, contextFrom(param.thiz()));
                    if (finishActivity) invokeIfPresent(param.thiz(), "finish");
                    param.setResult(null);
                } catch (Throwable failure) {
                    callbackError("row-click", failure);
                    // Fail open: do not short-circuit the OEM click.
                }
            }
        };
    }

    final HookMethod bridgeOpenHook(final int enumArgument, final boolean receiverIsContext) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                if (!running.get()) return;
                try {
                    Object enumValue =
                            enumArgument < 0 ? bridge.enumValue() : param.arg(enumArgument);
                    MediaAppsAppCatalog.Entry selected = bridge.selected();
                    if (selected == null || !bridge.matches(enumValue)) return;
                    AgentDiagnostics.debug(
                            agentId,
                            "media-bridge.open",
                            "intercepted",
                            "package",
                            selected.packageName());
                    activateAndLaunch(
                            selected,
                            receiverIsContext ? contextFrom(param.thiz()) : androidContext);
                    param.setResult(null);
                } catch (Throwable failure) {
                    callbackError("bridge-open", failure);
                }
            }
        };
    }

    final HookMethod startIntentHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                if (!running.get()) return;
                try {
                    MediaAppsAppCatalog.Entry selected = bridge.selected();
                    if (selected == null || !bridge.matches(param.arg(0))) return;
                    Intent intent =
                            androidContext
                                    .getPackageManager()
                                    .getLaunchIntentForPackage(selected.packageName());
                    if (intent == null)
                        throw new IllegalStateException("media-launch-intent-missing");
                    param.setResult(intent);
                    AgentDiagnostics.debug(
                            agentId,
                            "media-intent.resolve",
                            "replaced",
                            "package",
                            selected.packageName());
                } catch (Throwable failure) {
                    callbackError("start-intent", failure);
                }
            }
        };
    }

    final HookMethod mediaFocusHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                if (!running.get()) return;
                try {
                    MediaAppsAppCatalog.Entry selected = bridge.selected();
                    if (selected == null || !bridge.matches(param.arg(0)) || param.arg(1) == null) {
                        return;
                    }
                    Object packageName = invokeRequired(param.arg(1), "getPackageName");
                    boolean matched = selected.packageName().equals(packageName);
                    param.setResult(matched);
                    AgentDiagnostics.debug(
                            agentId,
                            "media-focus.evaluate",
                            matched ? "matched" : "not-matched",
                            "package",
                            selected.packageName());
                } catch (Throwable failure) {
                    callbackError("media-focus", failure);
                }
            }
        };
    }

    final Object createProxyRow(String interfaceClass, String templateClass, String templateField)
            throws Throwable {
        final Class<?> contract = classRequired(interfaceClass);
        Class<?> templates = classRequired(templateClass);
        final Object template = readStaticField(templates, templateField);
        return Proxy.newProxyInstance(
                contract.getClassLoader(),
                new Class<?>[] {contract},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args)
                            throws Throwable {
                        String name = method.getName();
                        if ("equals".equals(name)) return proxy == (args == null ? null : args[0]);
                        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                        if ("toString".equals(name)) {
                            return "VoboostMediaRow@"
                                    + Integer.toHexString(System.identityHashCode(proxy));
                        }
                        method.setAccessible(true);
                        return method.invoke(template, args);
                    }
                });
    }

    final Object createBeanRow(String beanClass, String enumClass, String enumField)
            throws Throwable {
        Class<?> type = classRequired(beanClass);
        Class<?> enums = classRequired(enumClass);
        Object enumValue = readStaticField(enums, enumField);
        Constructor<?> constructor = type.getDeclaredConstructor(enums);
        constructor.setAccessible(true);
        return constructor.newInstance(enumValue);
    }

    final String mediaEnumName(Object row) throws Throwable {
        Object value = invokeRequired(row, "getMediaEnum");
        return value == null ? null : String.valueOf(value);
    }

    final Object readField(Object target, String name) throws Throwable {
        if (target == null) throw new IllegalStateException("field-target-null-" + name);
        Field field = findField(target.getClass(), name);
        field.setAccessible(true);
        return field.get(target);
    }

    final Object invokeRequired(Object target, String name, Object... args) throws Throwable {
        if (target == null) throw new IllegalStateException("method-target-null-" + name);
        Method method = findMethod(target.getClass(), name, args);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    final Class<?> classRequired(String name) {
        try {
            return Class.forName(name, false, agentContext.targetClassLoader());
        } catch (Throwable failure) {
            throw new IllegalStateException("missing-class-" + name, failure);
        }
    }

    final boolean classPresent(ClassLoader loader, String name) {
        try {
            Class.forName(name, false, loader);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    final void callbackError(String where, Throwable failure) {
        AgentDiagnostics.error(
                agentId,
                "hook.callback",
                "failed",
                "callback",
                where,
                "exception",
                AgentDiagnostics.failureClass(failure),
                "message",
                AgentDiagnostics.failureMessage(failure));
        breaker.record(where, failure, System.currentTimeMillis());
    }

    final MediaAppsAppCatalog currentCatalog() {
        synchronized (lock) {
            return catalog;
        }
    }

    private void bootstrap() {
        if (stopped.get() || failed.get()) {
            AgentDiagnostics.debug(
                    agentId,
                    "agent.bootstrap",
                    "ignored-inactive",
                    "stopped",
                    stopped.get(),
                    "failed",
                    failed.get());
            return;
        }
        try {
            String actualPackage = androidContext.getPackageName();
            if (!expectedHostPackage.equals(actualPackage)) {
                throw new IllegalStateException("unexpected-host-package-" + actualPackage);
            }
            AgentDiagnostics.debug(
                    agentId, "host.verify", "matched", "host_package", actualPackage);
            profile = detectProfile(agentContext.targetClassLoader());
            if (profile == null) throw new IllegalStateException("media-capability-family-missing");
            AgentDiagnostics.info(
                    agentId, "capability.detect", "matched", "family", profile.family());
            bridge = new MediaAppsEnumBridge(classRequired(MEDIA_ENUM));
            catalog =
                    MediaAppsAppCatalog.create(
                            0, new ArrayList<MediaAppsAppCatalog.Entry>(), Locale.ROOT);
            running.set(true);
            installProfileHooks(profile);
            AgentDiagnostics.info(agentId, "hook.install", "complete", "count", hooks.size());
            registerPackageReceiver();
            requestScan(false);
        } catch (Throwable failure) {
            reportFailure("media-start-failed", failure);
        }
    }

    private void registerPackageReceiver() {
        packageReceiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null || intent.getData() == null) return;
                        requestScan(true);
                    }
                };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        filter.addDataScheme("package");
        androidContext.registerReceiver(packageReceiver, filter);
        receiverRegistered = true;
        AgentDiagnostics.debug(agentId, "package.listener", "registered");
    }

    private void requestScan(boolean debounce) {
        MediaAppsScanDebouncer debouncer = scanDebouncer;
        if (debouncer == null) return;
        long requested = debouncer.request(debounce ? PACKAGE_DEBOUNCE_MS : 0L);
        AgentDiagnostics.debug(
                agentId,
                "catalog.scan",
                "requested",
                "generation",
                requested,
                "debounced",
                debounce);
    }

    private void startScan(final long requested) {
        if (!running.get() || stopped.get()) return;
        AgentScheduler.Task previous;
        synchronized (lock) {
            previous = scanTask;
        }
        if (previous != null) previous.cancel();
        AgentScheduler.Task task =
                agentContext
                        .scheduler()
                        .submit(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        scan(requested);
                                    }
                                });
        synchronized (lock) {
            scanTask = task;
        }
    }

    private void scan(final long generation) {
        try {
            AgentDiagnostics.debug(agentId, "catalog.scan", "started", "generation", generation);
            PackageManager packageManager = androidContext.getPackageManager();
            final MediaAppsAppCatalog scanned =
                    new MediaAppsAndroidMediaAppScanner(packageManager, agentId)
                            .scan(generation, Locale.getDefault());
            AgentDiagnostics.debug(
                    agentId,
                    "catalog.scan",
                    "complete",
                    "generation",
                    generation,
                    "apps",
                    scanned.apps().size());
            final String sharedSelection = AgentState.get(SHARED_STATE_OWNER, SHARED_SELECTION_KEY);
            main.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            applyCatalog(generation, scanned, sharedSelection);
                        }
                    });
        } catch (Throwable failure) {
            reportFailure("media-catalog-scan-failed", failure);
        }
    }

    private void applyCatalog(
            long generation, MediaAppsAppCatalog replacement, String sharedSelectionPackage) {
        if (!running.get() || failed.get()) return;
        MediaAppsScanDebouncer debouncer = scanDebouncer;
        long currentGeneration = debouncer == null ? -1L : debouncer.generation();
        synchronized (lock) {
            if (generation != currentGeneration) {
                AgentDiagnostics.debug(
                        agentId,
                        "catalog.apply",
                        "ignored-stale-generation",
                        "generation",
                        generation,
                        "current_generation",
                        currentGeneration);
                return;
            }
            catalog = replacement;
            catalogReady = true;
        }
        MediaAppsAppCatalog.Entry selected = bridge.selected();
        MediaAppsActiveSource activeSource = MediaAppsActiveSource.production();
        if (sharedSelectionPackage != null
                && !sharedSelectionPackage.isEmpty()
                && replacement.find(sharedSelectionPackage) == null) {
            activeSource.clearIf(sharedSelectionPackage);
        }
        // The scan may finish after a newer user choice. Read after the
        // conditional clear, so both the durable selection and bridge retain it.
        String latestSharedPackage = activeSource.resolve();
        MediaAppsAppCatalog.Entry reconciled =
                MediaAppsSelectionPolicy.reconcile(replacement, selected, latestSharedPackage);
        if (reconciled == null && selected != null) {
            restoreMediaBridge();
        } else if (reconciled != null && reconciled != selected) {
            bridge.select(reconciled);
        }
        AgentDiagnostics.info(
                agentId,
                "catalog.apply",
                "applied",
                "generation",
                generation,
                "apps",
                replacement.apps().size(),
                "selection",
                reconciled == null ? "none" : reconciled == selected ? "retained" : "adopted");
        if (!startReported) {
            startReported = true;
            AgentDiagnostics.info(
                    agentId,
                    "agent.start",
                    "initialized",
                    "family",
                    profile.family(),
                    "apps",
                    replacement.apps().size());
        }
        refreshSurfaces();
        JSONObject details = new JSONObject();
        try {
            details.put("capabilityFamily", profile.family());
            details.put("catalogGeneration", replacement.generation());
            details.put("apps", replacement.apps().size());
        } catch (Throwable ignored) {
            details = new JSONObject();
        }
        readiness.ready(details);
    }

    private MediaAppsListPolicy.Projection project(List<Object> baseline, final RowFactory factory)
            throws Throwable {
        MediaAppsAppCatalog snapshot = currentCatalog();
        if (snapshot == null) throw new IllegalStateException("media-catalog-unavailable");
        return MediaAppsListPolicy.project(
                baseline,
                snapshot,
                new MediaAppsListPolicy.EnumNameReader() {
                    @Override
                    public String mediaEnumName(Object row) throws Throwable {
                        return MediaAppsRuntimeBase.this.mediaEnumName(row);
                    }
                },
                new MediaAppsListPolicy.RowFactory() {
                    @Override
                    public Object create(MediaAppsAppCatalog.Entry entry) throws Throwable {
                        return factory.create(entry);
                    }
                });
    }

    private void refreshSurfaces() {
        List<Map.Entry<Object, Surface>> snapshot;
        synchronized (lock) {
            snapshot = new ArrayList<Map.Entry<Object, Surface>>(surfaces.entrySet());
        }
        AgentDiagnostics.debug(agentId, "surface.refresh", "started", "surfaces", snapshot.size());
        for (Map.Entry<Object, Surface> item : snapshot) {
            try {
                internalRefresh.set(Boolean.TRUE);
                invokeRequired(item.getKey(), "fillData", item.getValue().baseline);
            } catch (Throwable failure) {
                callbackError("surface-refresh", failure);
            } finally {
                internalRefresh.remove();
            }
        }
        AgentDiagnostics.debug(agentId, "surface.refresh", "complete", "surfaces", snapshot.size());
    }

    final void activateAndLaunch(MediaAppsAppCatalog.Entry entry, Context context)
            throws Throwable {
        MediaAppsAppCatalog.Entry previous = bridge.selected();
        try {
            bridge.select(entry);
            connectMediaBridge(context);
            Class<?> helper = classRequired(MEDIA_JUMP_UTILS);
            Method open =
                    helper.getDeclaredMethod(
                            "openMediaPageByPackage",
                            classRequired("android.content.Context"),
                            int.class,
                            String.class);
            open.setAccessible(true);
            Context launchContext = context == null ? androidContext : context;
            open.invoke(
                    null,
                    launchContext.getApplicationContext(),
                    Integer.valueOf(0),
                    entry.packageName());
            AgentState.set(SHARED_STATE_OWNER, SHARED_SELECTION_KEY, entry.packageName());
            AgentDiagnostics.info(
                    agentId, "media.launch", "started", "package", entry.packageName());
        } catch (Throwable failure) {
            try {
                if (previous == null) {
                    restoreMediaBridge();
                } else {
                    bridge.select(previous);
                    reconnectExistingBridge();
                }
            } catch (Throwable rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
    }

    @SuppressWarnings("unchecked")
    private void connectMediaBridge(Context context) throws Throwable {
        Object bridgeEnum = bridge.enumValue();
        if (mediaConfigDelegate == null) {
            Class<?> mediaConfigClass = classRequired("com.qinggan.media.helper.MediaConfig");
            Object mediaConfig = invokeStaticRequired(mediaConfigClass, "getInstance");
            mediaConfigDelegate = invokeRequired(mediaConfig, "getMediaConfigInter");
            Object support = invokeRequired(mediaConfigDelegate, "getSupportMedias");
            Object controls = invokeRequired(mediaConfigDelegate, "getControlMedias");
            if (!(support instanceof Set) || !(controls instanceof Set)) {
                throw new IllegalStateException("media-config-set-contract-mismatch");
            }
            supportMedias = (Set<Object>) support;
            controlMedias = (Set<Object>) controls;
            if (!supportMedias.contains(bridgeEnum)) {
                supportMedias.add(bridgeEnum);
                addedSupport = true;
                AgentDiagnostics.debug(agentId, "media-bridge.support", "added");
            }
            if (!controlMedias.contains(bridgeEnum)) {
                controlMedias.add(bridgeEnum);
                addedControl = true;
                AgentDiagnostics.debug(agentId, "media-bridge.control", "added");
            }
        }
        if (mediaManager == null) {
            Class<?> managerClass = classRequired("com.qinggan.app.mediaCentre.MediaManager");
            mediaManager = invokeStaticRequired(managerClass, "getInstance");
            Object rawMap = readField(mediaManager, "controlMap");
            if (!(rawMap instanceof Map)) {
                throw new IllegalStateException("media-control-map-contract-mismatch");
            }
            mediaControlMap = (Map<Object, Object>) rawMap;
            bridgeControl = mediaControlMap.get(bridgeEnum);
            if (bridgeControl == null) {
                Class<?> managerType =
                        classRequired("com.qinggan.app.mediaCentre.manager.MediaControlManager");
                Constructor<?> constructor =
                        managerType.getDeclaredConstructor(Context.class, bridgeEnum.getClass());
                constructor.setAccessible(true);
                Context owner = context == null ? androidContext : context;
                bridgeControl = constructor.newInstance(owner.getApplicationContext(), bridgeEnum);
                invokeRequired(bridgeControl, "addQinMediaListener", mediaManager);
                invokeRequired(mediaManager, "addMediaControl", bridgeControl);
                createdBridgeControl = true;
                AgentDiagnostics.debug(agentId, "media-bridge.manager", "created");
            } else {
                AgentDiagnostics.debug(agentId, "media-bridge.manager", "reused-existing");
            }
        }
        reconnectExistingBridge();
        invokeRequired(
                mediaManager, "play", bridgeEnum, context == null ? androidContext : context);
        AgentDiagnostics.debug(agentId, "media-bridge.play", "requested");
    }

    private void reconnectExistingBridge() throws Throwable {
        if (bridgeControl == null) {
            AgentDiagnostics.debug(agentId, "media-bridge.reconnect", "ignored-no-control");
            return;
        }
        Object helper = invokeRequired(bridgeControl, "getMediaBrowserHelper");
        invokeRequired(helper, "onStop");
        invokeRequired(helper, "connectService", bridge.enumValue());
        AgentDiagnostics.debug(agentId, "media-bridge.reconnect", "complete");
    }

    private Context contextFrom(Object value) {
        if (value instanceof Context) return (Context) value;
        try {
            Object context = invokeRequired(value, "getContext");
            if (context instanceof Context) return (Context) context;
        } catch (Throwable ignored) {
        }
        return androidContext;
    }

    private void stopOnMain() {
        MediaAppsScanDebouncer debouncer = scanDebouncer;
        if (debouncer != null) debouncer.stop();
        if (receiverRegistered) {
            try {
                androidContext.unregisterReceiver(packageReceiver);
                receiverRegistered = false;
                packageReceiver = null;
                AgentDiagnostics.debug(agentId, "package.listener", "removed");
            } catch (Throwable failure) {
                throw new IllegalStateException("media-package-listener-cleanup-pending", failure);
            }
        }
        AgentScheduler.Task task;
        synchronized (lock) {
            task = scanTask;
            scanTask = null;
        }
        if (task != null) task.cancel();
        AgentDiagnostics.debug(
                agentId,
                "catalog.scan",
                task == null ? "no-pending-task" : "pending-task-cancelled");
        AgentCleanup.unhookAllReverse(hooks);
        AgentDiagnostics.debug(agentId, "hook.remove", "complete", "count", 0);
        restoreMediaBridge();
        restoreOemSurfaces();
        rowRegistry.clear();
        synchronized (lock) {
            surfaces.clear();
        }
        AgentDiagnostics.info(agentId, "agent.stop", "complete", "oem_state_restored", true);
    }

    private void restoreMediaBridge() {
        if (bridge == null) return;
        Throwable cleanupFailure = null;
        try {
            if (bridgeControl != null) {
                Object helper = invokeRequired(bridgeControl, "getMediaBrowserHelper");
                invokeRequired(helper, "onStop");
            }
        } catch (Throwable failure) {
            cleanupFailure = failure;
            AgentDiagnostics.error(
                    agentId,
                    "media.bridge",
                    "disconnect-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
        try {
            bridge.restore();
            if (createdBridgeControl && mediaControlMap != null) {
                mediaControlMap.remove(bridge.enumValue());
            } else if (bridgeControl != null) {
                Object helper = invokeRequired(bridgeControl, "getMediaBrowserHelper");
                invokeRequired(helper, "connectService", bridge.enumValue());
            }
            if (addedControl && controlMedias != null) controlMedias.remove(bridge.enumValue());
            if (addedSupport && supportMedias != null) supportMedias.remove(bridge.enumValue());
        } catch (Throwable failure) {
            if (cleanupFailure == null) cleanupFailure = failure;
            else cleanupFailure.addSuppressed(failure);
            AgentDiagnostics.error(
                    agentId,
                    "media.bridge",
                    "restore-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
        if (cleanupFailure != null) {
            throw new IllegalStateException("media-bridge-cleanup-pending", cleanupFailure);
        }
        bridgeControl = null;
        mediaManager = null;
        mediaControlMap = null;
        supportMedias = null;
        controlMedias = null;
        mediaConfigDelegate = null;
        createdBridgeControl = false;
        addedSupport = false;
        addedControl = false;
    }

    private void restoreOemSurfaces() {
        List<Map.Entry<Object, Surface>> snapshot;
        synchronized (lock) {
            snapshot = new ArrayList<Map.Entry<Object, Surface>>(surfaces.entrySet());
        }
        Throwable cleanupFailure = null;
        for (Map.Entry<Object, Surface> item : snapshot) {
            try {
                invokeRequired(item.getKey(), "fillData", item.getValue().baseline);
            } catch (Throwable failure) {
                if (cleanupFailure == null) cleanupFailure = failure;
                else cleanupFailure.addSuppressed(failure);
                AgentDiagnostics.error(
                        agentId,
                        "surface.restore",
                        "failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
        if (cleanupFailure != null) {
            throw new IllegalStateException("media-surface-cleanup-pending", cleanupFailure);
        }
    }

    private void reportFailure(String reason, Throwable failure) {
        if (!failed.compareAndSet(false, true)) return;
        running.set(false);
        JSONObject details = new JSONObject();
        try {
            if (profile != null) details.put("capabilityFamily", profile.family());
            if (failure != null) details.put("exception", failure.getClass().getName());
        } catch (Throwable ignored) {
            details = new JSONObject();
        }
        AgentDiagnostics.error(
                agentId,
                "agent.failure",
                "terminal",
                "reason",
                reason,
                "exception",
                AgentDiagnostics.failureClass(failure),
                "message",
                AgentDiagnostics.failureMessage(failure));
        readiness.failed(reason, details);
    }

    private AgentStartHandle cancellation() {
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                MediaAppsRuntimeBase.this.stop();
            }
        };
    }

    private static Object readStaticField(Class<?> type, String name) throws Throwable {
        Field field = findField(type, name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static Object invokeStaticRequired(Class<?> type, String name, Object... args)
            throws Throwable {
        Method method = findMethod(type, name, args);
        method.setAccessible(true);
        return method.invoke(null, args);
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Method findMethod(Class<?> type, String name, Object[] args)
            throws NoSuchMethodException {
        Class<?> current = type;
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (name.equals(method.getName()) && matches(method.getParameterTypes(), args)) {
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException(name);
    }

    private static boolean matches(Class<?>[] types, Object[] args) {
        int count = args == null ? 0 : args.length;
        if (types.length != count) return false;
        for (int i = 0; i < count; i++) {
            if (args[i] == null) continue;
            Class<?> expected = wrap(types[i]);
            if (!expected.isInstance(args[i])) return false;
        }
        return true;
    }

    private static Class<?> wrap(Class<?> type) {
        if (type == int.class) return Integer.class;
        if (type == boolean.class) return Boolean.class;
        if (type == long.class) return Long.class;
        if (type == short.class) return Short.class;
        if (type == byte.class) return Byte.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        if (type == char.class) return Character.class;
        return type;
    }

    private static void invokeIfPresent(Object target, String name) {
        try {
            Method method = findMethod(target.getClass(), name, new Object[0]);
            method.setAccessible(true);
            method.invoke(target);
        } catch (Throwable ignored) {
        }
    }

    private static final class Surface {
        final List<Object> baseline;
        final RowFactory rowFactory;

        Surface(List<Object> baseline, RowFactory rowFactory) {
            this.baseline = baseline;
            this.rowFactory = rowFactory;
        }
    }
}
