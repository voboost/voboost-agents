package ru.voboost.agents.launcher.apps;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import org.json.JSONObject;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Main-thread owner of reflective OEM projection, hooks, state, and rollback. */
final class LauncherAppsRuntime {
    interface CallbackDrainer {
        void drain();
    }

    interface ReconcileRequester {
        void request();

        void fail(String reason);
    }

    private static final String STATE_PREFERENCES = "voboost_launcher_state";
    private static final String AGENT_ID = "launcher";

    private AgentContext agentContext;
    private final Context context;
    private final LauncherAppsCapabilities capabilities;
    private ReconcileRequester reconcileRequester;
    private final LauncherAppsLoadScope loadScope = new LauncherAppsLoadScope();
    private final LauncherAppsItemRegistry registry = new LauncherAppsItemRegistry();
    private final LauncherAppsBindTrace bindTrace = new LauncherAppsBindTrace();
    private final LauncherAppsUnmanagedEvidence unmanagedEvidence =
            new LauncherAppsUnmanagedEvidence();
    private final AtomicReference<LauncherAppsSnapshot> snapshot = new AtomicReference<>();
    private final LauncherAppsStockBindEvidence stockBindEvidence =
            new LauncherAppsStockBindEvidence();
    private long stockScreensGeneration = Long.MIN_VALUE;
    private final Map<Integer, List<?>> stockScreens = new java.util.LinkedHashMap<>();
    private final LauncherAppsStateStore stateStore;
    private LauncherAppsBeanFactoryHook factoryProjection;
    private LauncherAppsItemBinder itemBinder;
    private LauncherAppsClickHandler clickHandler;

    private LauncherAppsHookTransaction hooks;
    private LauncherAppsPackageLifecycleReceiver packageReceiver;
    private LauncherAppsAccountScope currentAccount;
    private boolean receiverRegistered;
    private android.content.BroadcastReceiver iconResourcesReceiver;
    private volatile boolean stopped;
    private volatile boolean mutationFenced;
    private final AgentCallbackFence callbackFence = new AgentCallbackFence();
    private final CallbackDrainer callbackDrainer;
    private boolean callbackFailureClaimed;
    private volatile String firstFailureReason;
    private boolean cleanupPending;
    private final Map<Integer, WeakReference<Object>> nxpViews = new HashMap<>();
    private final List<WeakReference<Object>> mountedBars = new ArrayList<>();
    private boolean nxpReloading;
    private volatile boolean iconPrewarmRequired;
    private volatile boolean iconPrewarmSupported = true;
    private volatile LauncherAppsIconCatalog pendingIcons;
    private LauncherAppsIconCatalog preparedIcons;
    private LauncherAppsIconCache iconCache;
    private final java.util.concurrent.ConcurrentLinkedQueue<String> iconInvalidations =
            new java.util.concurrent.ConcurrentLinkedQueue<>();
    private boolean cacheQuiesced;
    private final java.util.concurrent.atomic.AtomicLong nativeResourceRequest =
            new java.util.concurrent.atomic.AtomicLong(-1);

    private volatile LauncherAppsConfig visibilityConfig = new LauncherAppsConfig();
    private Set<Integer> visibilityUnsupportedScreens = Collections.emptySet();
    private final ThreadLocal<Integer> unfilteredReads =
            new ThreadLocal<Integer>() {
                @Override
                protected Integer initialValue() {
                    return 0;
                }
            };
    private java.util.concurrent.ScheduledExecutorService inventoryWorker;
    private android.os.Handler inventoryMain;

    private final boolean cleanupOnlyTestRuntime;
    private final AgentDiagnosticTransition resourceWaitLog = new AgentDiagnosticTransition();
    private final AgentDiagnosticTransition reconcileLog = new AgentDiagnosticTransition();

    LauncherAppsRuntime(
            AgentContext agentContext,
            Context context,
            LauncherAppsCapabilities capabilities,
            ReconcileRequester reconcileRequester) {
        if (agentContext == null
                || context == null
                || capabilities == null
                || reconcileRequester == null) {
            throw new IllegalArgumentException("launcher-runtime-input-required");
        }
        this.agentContext = agentContext;
        this.context = context;
        this.capabilities = capabilities;
        this.cleanupOnlyTestRuntime = false;
        this.callbackDrainer =
                new CallbackDrainer() {
                    @Override
                    public void drain() {
                        callbackFence.drain();
                    }
                };
        this.reconcileRequester = reconcileRequester;
        this.stateStore =
                new LauncherAppsStateStore(
                        new LauncherAppsSharedPreferencesStateBackend(context, STATE_PREFERENCES));
        this.factoryProjection = createFactoryProjection();
        this.itemBinder =
                new LauncherAppsItemBinder(
                        registry,
                        new LauncherAppsItemBinder.FailureListener() {
                            @Override
                            public void onStaleBinding(String packageName) {
                                ReconcileRequester requester =
                                        LauncherAppsRuntime.this.reconcileRequester;
                                if (requester != null) requester.request();
                            }

                            @Override
                            public void onBinderMetadataFailure(String packageName) {
                                ReconcileRequester requester =
                                        LauncherAppsRuntime.this.reconcileRequester;
                                if (requester != null) requester.fail("binder-metadata-failure");
                            }

                            @Override
                            public void onBindingFailure(
                                    String packageName, String stage, Throwable failure) {
                                String reason =
                                        "metadata".equals(stage)
                                                ? "binder-metadata-failure"
                                                : "binding-operation-failure";
                                // Report the real first cause before requester.fail closes the
                                // fence.
                                AgentDiagnostics.info(
                                        AGENT_ID,
                                        "item.bind.failure",
                                        "claimed",
                                        "package_name",
                                        packageName,
                                        "stage",
                                        stage,
                                        "error_type",
                                        AgentDiagnostics.failureClass(failure),
                                        "reason",
                                        reason);
                                ReconcileRequester requester =
                                        LauncherAppsRuntime.this.reconcileRequester;
                                if (requester != null) requester.fail(reason);
                            }
                        });
        this.clickHandler =
                new LauncherAppsClickHandler(
                        registry,
                        new LauncherAppsAndroidLaunchIntentResolver(context.getPackageManager()),
                        new LauncherAppsReflectiveOemLauncherInvoker(
                                capabilities.method("launcher-start-app")),
                        new LauncherAppsClickHandler.ReconcileRequester() {
                            @Override
                            public void requestPackageReconcile(String packageName) {
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "package.reconcile",
                                        "requested-after-launch-failure",
                                        "package_name",
                                        packageName);
                                ReconcileRequester requester =
                                        LauncherAppsRuntime.this.reconcileRequester;
                                if (requester != null) requester.request();
                            }
                        });
    }

    /** JVM lifecycle-test seam; production runtimes always use the Android-backed constructor. */
    LauncherAppsRuntime(LauncherAppsHookTransaction hooks) {
        this(hooks, null);
    }

    /** JVM lifecycle-test seam for deterministic callback-drain failures. */
    LauncherAppsRuntime(LauncherAppsHookTransaction hooks, CallbackDrainer callbackDrainer) {
        if (hooks == null) throw new IllegalArgumentException("launcher-test-hooks-required");
        this.agentContext = null;
        this.context = null;
        this.capabilities = null;
        this.reconcileRequester = null;
        this.stateStore = null;
        this.hooks = hooks;
        this.cleanupOnlyTestRuntime = true;
        this.callbackDrainer =
                callbackDrainer == null
                        ? new CallbackDrainer() {
                            @Override
                            public void drain() {
                                callbackFence.drain();
                            }
                        }
                        : callbackDrainer;
    }

    void start(LauncherAppsPackageLifecycleGeneration lifecycleGenerations) {
        ensureActive();
        if (lifecycleGenerations == null) {
            throw new IllegalArgumentException("package-lifecycle-generation-required");
        }
        AgentDiagnostics.debug(AGENT_ID, "runtime.start", "started");
        snapshot.set(
                passthroughSnapshot(
                        LauncherAppsInstalledAppCatalog.create(
                                0,
                                Collections.<LauncherAppsInstalledAppDescriptor>emptyList(),
                                java.util.Locale.ROOT),
                        0));
        capabilities.requireCurrentContract();
        installHooks();
        AgentDiagnostics.debug(AGENT_ID, "runtime.hooks", "installed");
        packageReceiver =
                new LauncherAppsPackageLifecycleReceiver(
                        lifecycleGenerations,
                        new LauncherAppsPackageLifecycleReceiver.Listener() {
                            @Override
                            public void onPackageGeneration(
                                    LauncherAppsPackageLifecycleGeneration.Request request) {
                                if (inactive()) return;
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "package.lifecycle",
                                        "reconcile-requested",
                                        "generation",
                                        request.generation(),
                                        "invalidated_packages",
                                        request.invalidatedPackages().size());
                                for (String invalidatedPackage : request.invalidatedPackages()) {
                                    AgentDiagnostics.info(
                                            AGENT_ID,
                                            "package.lifecycle.item",
                                            "reconcile-requested",
                                            "package_name",
                                            invalidatedPackage,
                                            "generation",
                                            request.generation(),
                                            "at_boot_ms",
                                            LauncherAppsFirstEmittedEvidence.bootTime());
                                }
                                iconInvalidations.addAll(
                                        lifecycleGenerations
                                                .snapshotAndClear()
                                                .invalidatedPackages());
                                ReconcileRequester requester =
                                        LauncherAppsRuntime.this.reconcileRequester;
                                if (requester != null) requester.request();
                            }
                        });
        context.registerReceiver(
                packageReceiver, LauncherAppsPackageLifecycleReceiver.intentFilter());
        receiverRegistered = true;
        AgentDiagnostics.info(AGENT_ID, "package.receiver", "registered");
        if (!capabilities.nxp()) {
            iconResourcesReceiver =
                    new android.content.BroadcastReceiver() {
                        @Override
                        public void onReceive(Context ignored, android.content.Intent intent) {
                            if (inactive()) return;
                            ReconcileRequester requester = reconcileRequester;
                            if (requester != null) requester.request();
                        }
                    };
            android.content.IntentFilter iconChanges = new android.content.IntentFilter();
            iconChanges.addAction(android.content.Intent.ACTION_CONFIGURATION_CHANGED);
            iconChanges.addAction("action.qg.theme.changed");
            iconChanges.addAction("action.qg.theme.skin.changed");
            context.registerReceiver(iconResourcesReceiver, iconChanges);
        }
    }

    Set<String> prepareCatalogExclusions() {
        ensureActive();
        if (capabilities.nxp()) {
            AgentDiagnostics.debug(AGENT_ID, "exclusions.complete", "deferred-until-stock-init");
            return Collections.emptySet();
        }
        AgentDiagnostics.debug(AGENT_ID, "exclusions.begin", "begin");
        if (capabilities.nxp()) reloadNxpViews();
        else invoke(capabilities.method("manager-reload"), null);
        AgentDiagnostics.debug(AGENT_ID, "exclusions.reload", "invoked");
        Set<String> packages = new LinkedHashSet<>();
        Method packageName = capabilities.method("bean-get-package-name");
        for (int screenId : supportedScreens()) {
            ensureActive();
            Object value = nativeApps(screenId);
            int observed = 0;
            int accepted = 0;
            String valueType = value == null ? "null" : value.getClass().getName();
            if (value instanceof List) {
                for (Object bean : (List<?>) value) {
                    if (bean == null) continue;
                    observed++;
                    Object name = invoke(packageName, bean);
                    if (name instanceof String && !((String) name).isEmpty()) {
                        packages.add((String) name);
                        accepted++;
                    }
                }
            }
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "exclusions.screen",
                    "probed",
                    "screen_id",
                    screenId,
                    "value_type",
                    valueType,
                    "observed",
                    observed,
                    "accepted",
                    accepted);
        }
        AgentDiagnostics.debug(
                AGENT_ID, "exclusions.complete", "done", "packages", packages.size());
        return Collections.unmodifiableSet(packages);
    }

    LauncherAppsReconcileResult reconcile(
            LauncherAppsConfig config, LauncherAppsInstalledAppCatalog catalog, long generation) {
        ensureActive();
        if (config == null || catalog == null || generation < 0) {
            throw new IllegalArgumentException("launcher-reconcile-input-required");
        }
        if (capabilities.nxp()) {
            if (!config.itemVisibility().isEmpty()) {
                throw new IllegalStateException("nxp-visibility-unsupported");
            }
            return reconcileNxp(catalog, generation);
        }
        final LauncherAppsConfig previousVisibility = visibilityConfig;
        LauncherAppsIconCatalog pending = pendingIcons;
        if (pending != null && pending.generation == generation) {
            if (!pending.resourcesReady()) {
                JSONObject pendingDetails = details();
                try {
                    pendingDetails.put("iconResourcesReady", false);
                } catch (org.json.JSONException failure) {
                    throw runtimeFailure("icon-readiness-details-failed", failure);
                }
                if (resourceWaitLog.changed("waiting", "native-resources", generation))
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "icon.publish",
                            "waiting-native-resources",
                            "generation",
                            generation);
                return new LauncherAppsReconcileResult(pendingDetails, false);
            }
            preparedIcons = pending;
            if (resourceWaitLog.changed("active", "native-resources-ready", generation))
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "icon.publish",
                        "native-resources-ready",
                        "generation",
                        generation);
        }
        final LauncherAppsSnapshot beforeCommit = snapshot.get();
        final LauncherAppsAccountScope account;
        final List<Integer> screens;
        final Map<Integer, Set<String>> ownedByScreen;
        final List<LauncherAppsReconcileTransaction.ScreenMutation> stages;
        try {
            LauncherAppsSnapshot passthrough = passthroughSnapshot(catalog, generation);
            snapshot.set(passthrough);
            account = resolveAccount(true);
            recoverPendingMutations(account);
            screens = supportedScreens();
            ownedByScreen = new HashMap<>();
            stages = new ArrayList<>();
            for (int screenId : screens) {
                ensureActive();
                LauncherAppsBucketKey bucket =
                        new LauncherAppsBucketKey(
                                account.accountId(), preferenceKey(screenId), screenId);
                ownedByScreen.put(screenId, stateStore.ownedTokens(bucket));
            }
            snapshot.set(passiveSnapshot(catalog, generation, ownedByScreen));
            boolean needsOemBaseline = false;
            for (int screenId : screens) {
                ensureActive();
                SharedPreferences preferences = (SharedPreferences) account.preferencesHandle();
                if (preferences.getString(preferenceKey(screenId), null) == null) {
                    needsOemBaseline = true;
                }
            }
            if (needsOemBaseline) {
                ensureActive();
                AgentDiagnostics.debug(AGENT_ID, "catalog.baseline", "reload-required");
                invoke(capabilities.method("manager-reload"), null);
            } else {
                AgentDiagnostics.debug(AGENT_ID, "catalog.baseline", "persisted-order-present");
            }

            for (int screenId : screens) {
                ensureActive();
                String preferenceKey = preferenceKey(screenId);
                LauncherAppsBucketKey bucket =
                        new LauncherAppsBucketKey(account.accountId(), preferenceKey, screenId);
                SharedPreferences preferences = (SharedPreferences) account.preferencesHandle();
                String persisted = preferences.getString(preferenceKey, null);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "reconcile.screen",
                        "begin",
                        "screen_id",
                        screenId,
                        "persisted",
                        persisted == null ? "absent" : "present");
                final int capturedScreen = screenId;
                LauncherAppsOrder base;
                try {
                    base =
                            new LauncherAppsInitialOrderCapture()
                                    .capture(
                                            persisted,
                                            new LauncherAppsInitialOrderCapture.PassthroughProbe() {
                                                @Override
                                                public List<String>
                                                        loadPassthroughAndReadObservedTokens()
                                                                throws Throwable {
                                                    return observedTokens(capturedScreen);
                                                }
                                            });
                } catch (Throwable failure) {
                    throw runtimeFailure("initial-order-unavailable", failure);
                }
                LauncherAppsPreferenceSeeder.Result seeded =
                        new LauncherAppsPreferenceSeeder()
                                .seed(base, catalog.ordered(), stateStore.ownedTokens(bucket));
                stages.add(
                        screenMutation(
                                preferences,
                                preferenceKey,
                                persisted,
                                seeded.order().csv(),
                                bucket,
                                stateStore.ownedTokens(bucket),
                                seeded.ownedTokens(),
                                true));
                ownedByScreen.put(screenId, seeded.ownedTokens());
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "reconcile.screen",
                        "complete",
                        "screen_id",
                        screenId,
                        "seeded_tokens",
                        seeded.ownedTokens().size());
            }
            ensureActive();
        } catch (Throwable failure) {
            compensateStagingFailure(beforeCommit, false, failure);
            throw runtimeFailure("launcher-reconcile-staging-failed", failure);
        }
        final LauncherAppsSnapshot configured =
                new LauncherAppsSnapshot(generation, catalog, ownedByScreen);
        try {
            LauncherAppsReconcileTransaction.execute(
                    stages,
                    new LauncherAppsReconcileTransaction.Projection() {
                        @Override
                        public void publish() {
                            ensureActive();
                            snapshot.set(configured);
                            visibilityConfig = config;
                            invoke(capabilities.method("manager-reload"), null);
                        }

                        @Override
                        public void restore() {
                            snapshot.set(beforeCommit);
                            visibilityConfig = previousVisibility;
                            invoke(capabilities.method("manager-reload"), null);
                        }
                    });
        } catch (Throwable failure) {
            if (failure.getSuppressed().length > 0) cleanupPending = true;
            throw runtimeFailure("launcher-reconcile-transaction-failed", failure);
        }
        currentAccount = account;
        Set<Integer> unsupportedScreens = new LinkedHashSet<>();
        for (int screen : screens) {
            LauncherAppsBucketKey bucket =
                    new LauncherAppsBucketKey(account.accountId(), preferenceKey(screen), screen);
            String csv =
                    ((SharedPreferences) account.preferencesHandle())
                            .getString(preferenceKey(screen), null);
            if (csv != null && !csv.isEmpty()) {
                List<String> tokens = LauncherAppsOrder.parse(csv).tokens();
                if (new LinkedHashSet<String>(tokens).size() != tokens.size()) {
                    int user = android.os.Process.myUid() / 100000;
                    for (String token : tokens) {
                        String identity =
                                catalog.get(token) != null
                                        ? LauncherAppsIdentity.user(user, token)
                                        : LauncherAppsIdentity.original(
                                                user,
                                                account.accountId(),
                                                capabilities.contractId(),
                                                token);
                        if (!config.visible(identity)) unsupportedScreens.add(screen);
                    }
                    AgentDiagnostics.info(
                            AGENT_ID,
                            "full-order.capture",
                            "ambiguous-native-tokens",
                            "screen_id",
                            screen);
                    continue;
                }
                LauncherAppsFullOrder stored = stateStore.fullOrder(bucket);
                LauncherAppsFullOrder full =
                        stored == null
                                ? new LauncherAppsFullOrder(tokens)
                                : stored.append(tokens)
                                        .reorder(
                                                tokens,
                                                Collections.<String>emptySet(),
                                                new LinkedHashSet<String>(tokens));
                stateStore.replaceFullOrder(bucket, full);
            }
        }
        visibilityUnsupportedScreens = Collections.unmodifiableSet(unsupportedScreens);
        startInventoryPublication();
        captureInventory();
        if (reconcileLog.changed("active", "complete", generation))
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile",
                    "complete",
                    "generation",
                    generation,
                    "screens",
                    screens.size(),
                    "catalog_size",
                    catalog.ordered().size());
        return new LauncherAppsReconcileResult(details(), true);
    }

    synchronized void stop() {
        if (stopped && !cleanupPending) {
            AgentDiagnostics.debug(AGENT_ID, "runtime.stop", "already-stopped");
            return;
        }
        AgentDiagnostics.debug(AGENT_ID, "runtime.stop", "started");
        visibilityConfig = new LauncherAppsConfig();
        if (inventoryWorker != null) {
            inventoryWorker.shutdownNow();
            inventoryWorker = null;
        }
        stopped = true;
        mutationFenced = true;
        pendingIcons = null;
        preparedIcons = null;
        if (iconCache != null) iconCache.close();
        callbackFence.close();
        stockBindEvidence.close();
        stockScreens.clear();
        stockScreensGeneration = Long.MIN_VALUE;
        if (cleanupOnlyTestRuntime) {
            try {
                callbackDrainer.drain();
                if (hooks != null) {
                    hooks.close();
                    hooks = null;
                }
                cleanupPending = false;
            } catch (RuntimeException failure) {
                cleanupPending = true;
                throw failure;
            }
            return;
        }
        RuntimeException cleanupFailure = null;
        if (iconResourcesReceiver != null) {
            try {
                context.unregisterReceiver(iconResourcesReceiver);
                iconResourcesReceiver = null;
            } catch (RuntimeException failure) {
                cleanupFailure = appendCleanupFailure(cleanupFailure, failure);
            }
        }
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(packageReceiver);
                receiverRegistered = false;
                packageReceiver = null;
                AgentDiagnostics.debug(AGENT_ID, "package.receiver", "unregistered");
            } catch (RuntimeException failure) {
                cleanupFailure = failure;
                reportFailure("package.receiver", "unregister-failed-during-stop", failure);
            }
        }
        try {
            callbackDrainer.drain();
        } catch (RuntimeException failure) {
            cleanupFailure = appendCleanupFailure(cleanupFailure, failure);
            cleanupPending = true;
            throw cleanupFailure;
        }
        try {
            LauncherAppsAndroidBindingTarget.restoreNativeWidths();
            rollbackCurrentAccount();
            rebindMountedBarsAfterCleanup();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            reportFailure("rollback", "failed-during-stop", failure);
            cleanupFailure = appendCleanupFailure(cleanupFailure, failure);
            cleanupPending = true;
            // Hooks, identity registrations, and capabilities protect remaining projected beans.
            throw cleanupFailure;
        }
        if (hooks != null) {
            try {
                hooks.close();
                hooks = null;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                reportFailure("hooks", "close-failed-during-stop", failure);
                cleanupFailure = appendCleanupFailure(cleanupFailure, failure);
            }
        }
        snapshot.set(null);
        registry.clear();
        if (cleanupFailure == null) {
            try {
                capabilities.close();
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                reportFailure("contract.binding", "close-failed-during-stop", failure);
                cleanupFailure = appendCleanupFailure(cleanupFailure, failure);
            }
        }
        agentContext = null;
        reconcileRequester = null;
        if (hooks == null) {
            factoryProjection = null;
            itemBinder = null;
            clickHandler = null;
        }
        if (cleanupFailure != null) {
            cleanupPending = true;
            throw cleanupFailure;
        }
        cleanupPending = false;
        currentAccount = null;
        nxpViews.clear();
        mountedBars.clear();
        registry.clear();
        AgentDiagnostics.info(AGENT_ID, "runtime.stop", "complete");
    }

    static RuntimeException appendCleanupFailure(RuntimeException current, Throwable failure) {
        RuntimeException converted =
                failure instanceof RuntimeException
                        ? (RuntimeException) failure
                        : new IllegalStateException("launcher-runtime-cleanup-failed", failure);
        if (current == null) return converted;
        if (current != converted) current.addSuppressed(converted);
        return current;
    }

    private void installHooks() {
        callbackFence.open();
        final List<LauncherAppsHookTransaction.Request> requests = new ArrayList<>();
        addBinderHooks(requests, "adapter", "adapter-beans", "holder");
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method("bar-on-click"), baseClickHook()));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method("account-update"), accountTransitionHook()));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method("account-reload"), accountTransitionHook()));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method("factory-generate-app"), factoryHook()));
        if (capabilities.nxp()) {
            requests.add(
                    new LauncherAppsHookTransaction.Request(
                            capabilities.method("nxp-init-apps"), nxpInitHook()));
        } else {
            requests.add(
                    new LauncherAppsHookTransaction.Request(
                            capabilities.method("bar-init-apps"), mountedBarInitHook()));
            requests.add(
                    new LauncherAppsHookTransaction.Request(
                            capabilities.method("manager-get-all-apps"), visibilityHook()));
            requests.add(
                    new LauncherAppsHookTransaction.Request(
                            capabilities.method("manager-swap"), visibleSwapHook()));
            requests.add(
                    new LauncherAppsHookTransaction.Request(
                            capabilities.method("manager-load-data"), loadHook()));
            requests.add(
                    new LauncherAppsHookTransaction.Request(
                            capabilities.method("theme-resources-ready"),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    if (!inactive() && param.throwable() == null)
                                        requestNativeIconReconcile(false);
                                }
                            }));
        }

        final HookEngine hooker = agentContext.hooker();
        AgentDiagnostics.debug(AGENT_ID, "hooks.install", "requested", "count", requests.size());
        try {
            hooks =
                    LauncherAppsHookTransaction.install(
                            new LauncherAppsHookTransaction.Installer() {
                                @Override
                                public HookHandle install(
                                        java.lang.reflect.Member member, HookMethod callback) {
                                    HookMethod selected = installationCallback(callback);
                                    return hooker.hook(member, selected);
                                }
                            },
                            requests);
        } catch (LauncherAppsHookTransaction.InstallCleanupPending failure) {
            // Keep the handles which reverse cleanup could not remove so stop can retry them.
            hooks = failure.transaction();
            throw failure;
        }
        AgentDiagnostics.debug(
                AGENT_ID, "hooks.install", "complete", "installed", hooks.installedCount());
    }

    HookMethod installationCallback(HookMethod callback) {
        if (callback instanceof OwnedBinderHook) return callback;
        return LauncherAppsBindTrace.installationCallback(callback, fencedCallback(callback));
    }

    /** The identity shield must remain outside the terminal callback fence. */
    final class OwnedBinderHook extends HookMethod {
        private final HookMethod fenced;
        private final Field beans;
        private final Field item;

        OwnedBinderHook(HookMethod delegate, Field beans, Field item) {
            this.fenced = fencedCallback(delegate);
            this.beans = beans;
            this.item = item;
        }

        @Override
        protected void before(HookParam param) throws Throwable {
            if (shield(param)) return;
            fenced.dispatchBefore(param);
            // Failure can fence the lifecycle while the before-callback is in flight.
            shield(param);
        }

        private boolean shield(HookParam param) throws Throwable {
            if (!inactive()) return false;
            Object[] args = param.args();
            if (args == null || args.length < 3 || !(args[2] instanceof Integer)) return false;
            try {
                beans.setAccessible(true);
                Object value = beans.get(param.thiz());
                if (!(value instanceof List)) return false;
                List<?> current = (List<?>) value;
                int position = (Integer) args[2];
                if (position < 0 || position >= current.size()) return false;
                if (registry.find(current.get(position)) == null) return false;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                claimCallbackFailure(failure);
                return false; // No identity proof: never adopt or suppress an unknown OEM bean.
            }
            // Terminal BEFORE touching recycled views: no synthetic bean may enter OEM binding.
            Throwable originalFailure = param.throwable();
            if (originalFailure != null) param.setThrowable(originalFailure);
            else param.setResult(param.result());
            try {
                Object holder = args[1];
                if (holder != null) {
                    item.setAccessible(true);
                    Object view = item.get(holder);
                    if (view instanceof View) ((View) view).setVisibility(View.INVISIBLE);
                }
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                // The result remains terminal even when a detached holder cannot be hidden.
            }
            return true;
        }

        @Override
        protected void after(HookParam param) throws Throwable {
            fenced.dispatchAfter(param);
        }
    }

    HookMethod fencedCallback(final HookMethod delegate) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                dispatchCallback(delegate, param, true);
            }

            @Override
            protected void after(HookParam param) {
                try {
                    dispatchCallback(delegate, param, false);
                } finally {
                    bindTrace.exit(param);
                }
            }
        };
    }

    private void dispatchCallback(HookMethod delegate, HookParam param, boolean before) {
        AgentCallbackFence.Ticket ticket = callbackFence.enter();
        if (ticket == null) return;
        Throwable failure = null;
        try {
            if (before) delegate.dispatchBefore(param);
            else delegate.dispatchAfter(param);
        } catch (Throwable caught) {
            AgentContractFailures.rethrowIfFatal(caught);
            failure = caught;
        } finally {
            ticket.close();
        }
        if (failure != null) claimCallbackFailure(failure);
    }

    private void claimCallbackFailure(Throwable failure) {
        ReconcileRequester requester;
        synchronized (this) {
            if (callbackFailureClaimed || stopped || mutationFenced) return;
            callbackFailureClaimed = true;
            if (firstFailureReason == null) firstFailureReason = "launcher-hook-callback-failed";
            mutationFenced = true;
            callbackFence.close();
            stockBindEvidence.close();
            requester = reconcileRequester;
        }
        reportFailure("hook.callback", "terminal-failure", failure);
        if (requester != null) {
            try {
                requester.fail("launcher-hook-callback-failed");
            } catch (Throwable publicationFailure) {
                AgentContractFailures.rethrowIfFatal(publicationFailure);
                reportFailure("hook.callback", "fault-publication-failed", publicationFailure);
            }
        }
    }

    static Object invokeOriginalTerminally(HookParam param) throws Throwable {
        try {
            Object result = param.invokeOriginal(param.args());
            // Mark the hook terminal before any caller-owned post-processing can fail. Otherwise
            // LSPlant would observe an unfinished before-hook and invoke the OEM original again.
            param.setResult(result);
            return result;
        } catch (Throwable failure) {
            // The before-hook already attempted the OEM original. Preserve that exact failure as
            // the terminal hook outcome so LSPlant cannot invoke the original a second time.
            param.setThrowable(failure);
            throw failure;
        }
    }

    private HookMethod nxpInitHook() {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) throws Throwable {
                if (inactive()) return;
                if (param.throwable() != null || nxpReloading) return;
                Integer screen = param.arg(0);
                if (screen == null) return;
                nxpViews.put(screen, new WeakReference<Object>(param.thiz()));
                AgentDiagnostics.debug(
                        AGENT_ID, "nxp.baseline", "captured-after-stock-init", "screen_id", screen);
                ReconcileRequester requester = reconcileRequester;
                if (requester != null) requester.request();
            }
        };
    }

    private LauncherAppsReconcileResult reconcileNxp(
            LauncherAppsInstalledAppCatalog catalog, long generation) {
        final LauncherAppsSnapshot beforeCommit = snapshot.get();
        final LauncherAppsAccountScope account;
        try {
            account = resolveAccount(true);
        } catch (Throwable failure) {
            compensateStagingFailure(beforeCommit, true, failure);
            throw runtimeFailure("nxp-reconcile-staging-failed", failure);
        }
        Map<Integer, Set<String>> ownedByScreen = new HashMap<>();
        final List<LauncherAppsReconcileTransaction.ScreenMutation> stages = new ArrayList<>();
        boolean projected = false;
        try {
            for (int screenId : supportedScreens()) {
                ensureActive();
                WeakReference<Object> reference = nxpViews.get(screenId);
                Object view = reference == null ? null : reference.get();
                LauncherAppsBucketKey bucket =
                        new LauncherAppsBucketKey(
                                account.accountId(), preferenceKey(screenId), screenId);
                Set<String> priorOwned = stateStore.ownedTokens(bucket);
                ownedByScreen.put(screenId, priorOwned);
                if (view == null) continue;
                try {
                    Field preferencesField = capabilities.field("nxp-preferences");
                    Field beansField = capabilities.field("nxp-beans");
                    preferencesField.setAccessible(true);
                    beansField.setAccessible(true);
                    SharedPreferences preferences = (SharedPreferences) preferencesField.get(view);
                    List<String> observed = observedNxpTokens(beansField.get(view));
                    String key = preferenceKey(screenId);
                    String previous = preferences.getString(key, null);
                    LauncherAppsOrder baseline =
                            previous == null || previous.isEmpty()
                                    ? LauncherAppsOrder.parse(joinTokens(observed))
                                    : LauncherAppsOrder.parse(previous);
                    LauncherAppsPreferenceSeeder.Result seeded =
                            new LauncherAppsPreferenceSeeder()
                                    .seed(
                                            baseline,
                                            withoutStockApps(catalog, observed, priorOwned),
                                            priorOwned);
                    stages.add(
                            screenMutation(
                                    preferences,
                                    key,
                                    previous,
                                    seeded.order().csv(),
                                    bucket,
                                    priorOwned,
                                    seeded.ownedTokens(),
                                    true));
                    ownedByScreen.put(screenId, seeded.ownedTokens());
                    projected = true;
                } catch (Throwable failure) {
                    throw runtimeFailure("nxp-reconcile-failed", failure);
                }
            }
        } catch (Throwable failure) {
            compensateStagingFailure(beforeCommit, true, failure);
            throw runtimeFailure("nxp-reconcile-staging-failed", failure);
        }
        final LauncherAppsSnapshot configured =
                new LauncherAppsSnapshot(generation, catalog, ownedByScreen);
        if (projected) {
            ensureActive();
            try {
                LauncherAppsReconcileTransaction.execute(
                        stages,
                        new LauncherAppsReconcileTransaction.Projection() {
                            @Override
                            public void publish() {
                                ensureActive();
                                snapshot.set(configured);
                                reloadNxpViews();
                            }

                            @Override
                            public void restore() {
                                snapshot.set(beforeCommit);
                                reloadNxpViews();
                            }
                        });
            } catch (Throwable failure) {
                if (failure.getSuppressed().length > 0) cleanupPending = true;
                throw runtimeFailure("nxp-reconcile-transaction-failed", failure);
            }
        } else {
            snapshot.set(configured);
        }
        currentAccount = account;
        if (reconcileLog.changed(
                projected ? "active" : "waiting",
                projected ? "complete" : "waiting-for-stock-init",
                generation))
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "reconcile",
                    projected ? "complete" : "waiting-for-stock-init",
                    "generation",
                    generation,
                    "contract",
                    capabilities.contractId());
        return new LauncherAppsReconcileResult(details(), projected);
    }

    static List<LauncherAppsInstalledAppDescriptor> withoutStockApps(
            LauncherAppsInstalledAppCatalog catalog,
            List<String> observedStockTokens,
            Set<String> priorOwnedTokens) {
        Set<String> stock = new LinkedHashSet<>(observedStockTokens);
        stock.removeAll(priorOwnedTokens);
        List<LauncherAppsInstalledAppDescriptor> result = new ArrayList<>();
        for (LauncherAppsInstalledAppDescriptor descriptor : catalog.ordered()) {
            if (!stock.contains(descriptor.packageName())) result.add(descriptor);
        }
        return result;
    }

    private List<String> observedNxpTokens(Object value) throws Throwable {
        if (!(value instanceof List)) throw new IllegalStateException("oem-app-list-unavailable");
        List<String> result = new ArrayList<>();
        Method subtype = capabilities.method("bean-get-sub-type");
        for (Object bean : (List<?>) value) {
            if (bean == null) continue;
            Object token = invoke(subtype, bean);
            if (token instanceof String && !((String) token).isEmpty()) result.add((String) token);
        }
        return result;
    }

    private static String joinTokens(List<String> tokens) {
        StringBuilder csv = new StringBuilder();
        for (String token : tokens) {
            if (csv.length() > 0) csv.append(',');
            csv.append(token);
        }
        return csv.toString();
    }

    private LauncherAppsReconcileTransaction.ScreenMutation screenMutation(
            final SharedPreferences preferences,
            final String preferenceKey,
            String previousOrder,
            String nextOrder,
            final LauncherAppsBucketKey bucket,
            Set<String> previousOwned,
            Set<String> nextOwned,
            boolean journalIntent) {
        return new LauncherAppsScreenMutation(
                new LauncherAppsScreenMutation.ActiveGuard() {
                    @Override
                    public void ensureActive() {
                        LauncherAppsRuntime.this.ensureActive();
                    }
                },
                new LauncherAppsScreenMutation.OrderWriter() {
                    @Override
                    public boolean write(String value) {
                        SharedPreferences.Editor editor = preferences.edit();
                        if (value == null) editor.remove(preferenceKey);
                        else editor.putString(preferenceKey, value);
                        return editor.commit();
                    }
                },
                new LauncherAppsScreenMutation.OwnershipWriter() {
                    @Override
                    public void replace(Set<String> value) {
                        stateStore.replaceOwnedTokens(bucket, value);
                    }
                },
                stateStore == null || !journalIntent
                        ? null
                        : new LauncherAppsScreenMutation.PendingTransactionWriter() {
                            @Override
                            public void begin(
                                    String previousOrder,
                                    Set<String> previousOwned,
                                    String nextOrder) {
                                stateStore.recordPendingMutation(
                                        bucket, previousOrder, previousOwned, nextOrder);
                            }

                            @Override
                            public void ownershipCommitted() {
                                stateStore.markPendingOwnershipCommitted(bucket);
                            }

                            @Override
                            public void clear() {
                                stateStore.clearPendingMutation(bucket);
                            }
                        },
                previousOrder,
                nextOrder,
                previousOwned,
                nextOwned);
    }

    private static boolean same(Object left, Object right) {
        return left == null ? right == null : left.equals(right);
    }

    private void reloadNxpViews() {
        nxpReloading = true;
        try {
            for (Map.Entry<Integer, WeakReference<Object>> entry : nxpViews.entrySet()) {
                final Object view = entry.getValue().get();
                final Integer screenId = entry.getKey();
                final LauncherAppsSnapshot current = snapshot.get();
                if (view != null) {
                    try {
                        if (current == null) {
                            invoke(capabilities.method("nxp-reload"), view, screenId);
                        } else {
                            loadScope.call(
                                    current,
                                    new LauncherAppsLoadScope.ScopedCall<Object>() {
                                        @Override
                                        public Object run() throws Throwable {
                                            return invoke(
                                                    capabilities.method("nxp-reload"),
                                                    view,
                                                    screenId);
                                        }
                                    });
                        }
                    } catch (Throwable failure) {
                        throw runtimeFailure("nxp-reload-failed", failure);
                    }
                }
            }
        } finally {
            nxpReloading = false;
        }
    }

    private void compensateStagingFailure(
            LauncherAppsSnapshot beforeCommit, boolean nxp, Throwable failure) {
        try {
            snapshot.set(beforeCommit);
            if (nxp) reloadNxpViews();
            else invoke(capabilities.method("manager-reload"), null);
        } catch (Throwable compensationFailure) {
            if (failure != compensationFailure) failure.addSuppressed(compensationFailure);
            cleanupPending = true;
            // Retained callbacks must become immediate pass-through until stop retries cleanup.
            stopped = true;
        }
    }

    /**
     * Undoes screen mutations whose process died between the OEM order commit
     * and the ownership commit, so the next normal reconcile re-seeds
     * ownership deterministically and a disable after the crash removes the
     * agent-added token from the launcher. An ownership-phase journal means
     * both writes landed: the durable state is consistent and only the journal
     * clear was lost. A later external rewrite of the OEM order is never
     * stomped: the undo writes back only while the persisted value still
     * equals the journal's nextOrder.
     */
    private void recoverPendingMutations(LauncherAppsAccountScope account) throws Throwable {
        if (stateStore == null) return;
        for (String pendingKey : stateStore.pendingBuckets()) {
            LauncherAppsBucketKey bucket = stateStore.pendingBucket(pendingKey);
            if (bucket == null) continue;
            if (!account.accountId().equals(bucket.accountId())) {
                // review-069 R3: each account recovers ONLY its own pending
                // journals. A bucket owned by another account belongs to
                // that account's own launcher preferences handle: acting on
                // it from here would either mutate THIS account's order by
                // coincidence (persisted == nextOrder of the other account)
                // or delete the other account's only recovery record.
                // Preserved untouched until its owner next starts.
                continue;
            }
            LauncherAppsStateStore.PendingMutation pending = stateStore.pendingMutation(bucket);
            if (pending == null) continue;
            try {
                if (pending.ownershipCommitted() || !pending.orderChanged()) {
                    // Both writes landed (or nothing could change): the
                    // durable state is already the intended one, only the
                    // journal clear was lost by the crash.
                    stateStore.clearPendingMutation(bucket);
                    continue;
                }
                // Order-phase journal: only the order write may have landed.
                // Undo it back to the recorded previous order — but only
                // while the persisted OEM value still matches nextOrder, so a
                // later external change is untouched and the leftover token
                // surfaces through normal seeding instead of being guessed.
                SharedPreferences preferences = (SharedPreferences) account.preferencesHandle();
                String persisted = preferences.getString(bucket.preferenceKey(), null);
                if (persisted == null
                        ? pending.previousOrder() == null
                        : persisted.equals(pending.previousOrder())) {
                    // review-0901 F2: the crash cut BEFORE the order write
                    // landed (persisted already equals previousOrder). The
                    // journal is the SOLE surviving evidence of the
                    // pre-mutation ownership: restore previousOwned into
                    // the ledger and only then consume the journal. Never
                    // delete the record without this restoration — that
                    // would re-treat our own token as foreign forever.
                    stateStore.replaceOwnedTokens(bucket, pending.previousOwned());
                    if (pending.previousFullOrder() != null)
                        stateStore.replaceFullOrder(bucket, pending.previousFullOrder());
                    stateStore.clearPendingMutation(bucket);
                    continue;
                }
                if (persisted != null && persisted.equals(pending.nextOrder())) {
                    // review-069 R3: the recovery undo must NOT journal a
                    // reversed intent of its own. A crash inside the undo
                    // then leaves THIS original journal intact, and the next
                    // start replays it monotonically: persisted still equals
                    // nextOrder -> the undo simply runs again (same
                    // direction); the order write landed -> persisted no
                    // longer matches -> the journal self-witnesses a torn
                    // undo that already completed and clears below. The
                    // pre-fix reversed journal instead re-undid toward
                    // nextOrder forever (flip-flop) and destroyed the
                    // original previous/next ownership pair.
                    LauncherAppsReconcileTransaction.ScreenMutation undo =
                            screenMutation(
                                    preferences,
                                    bucket.preferenceKey(),
                                    persisted,
                                    pending.previousOrder(),
                                    bucket,
                                    pending.previousOwned(),
                                    pending.previousOwned(),
                                    false);
                    undo.commit();
                    if (pending.previousFullOrder() != null)
                        stateStore.replaceFullOrder(bucket, pending.previousFullOrder());
                    // No-op insurance only when the undo could not change
                    // anything (order falsy-equal): clear here too. In all
                    // other crash paths the journal below is cleared by the
                    // next start's replay of this same record, never by a
                    // reversed one.
                    stateStore.clearPendingMutation(bucket);
                    continue;
                }
                // review-0901 F2: the persisted order matches NEITHER the
                // journal's previousOrder NOR its nextOrder — a later
                // external rewrite happened between the crash and this
                // start. The order belongs to the external writer and stays
                // untouched, but the journal is still the only evidence of
                // the pre-mutation ownership: restore the ledger from it
                // before consuming the record, never destroy it blindly.
                stateStore.replaceOwnedTokens(bucket, pending.previousOwned());
                if (pending.previousFullOrder() != null)
                    stateStore.replaceFullOrder(bucket, pending.previousFullOrder());
                stateStore.clearPendingMutation(bucket);
            } catch (Throwable recoveryFailure) {
                // The journal stays recorded and the next start retries the
                // recovery; nothing is deleted or overwritten blindly.
                throw runtimeFailure("launcher-pending-recovery-failed", recoveryFailure);
            }
        }
    }

    private void addBinderHooks(
            List<LauncherAppsHookTransaction.Request> requests,
            String methodPrefix,
            String beansKey,
            String holderPrefix) {
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method(methodPrefix + "-bind-two"),
                        ownedBinderHook(beansKey, holderPrefix)));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method(methodPrefix + "-bind-three"),
                        ownedBinderHook(beansKey, holderPrefix)));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method(methodPrefix + "-bind-erased-two"),
                        ownedBinderHook(beansKey, holderPrefix)));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        capabilities.method(methodPrefix + "-bind-erased-three"),
                        ownedBinderHook(beansKey, holderPrefix)));
    }

    private void requestNativeIconReconcile(boolean onlyPending) {
        if (inactive() || !iconPrewarmRequired) return;
        LauncherAppsIconCatalog pending = pendingIcons;
        if (onlyPending) {
            if (pending == null || pending.resourcesReady()) return;
            long previous = nativeResourceRequest.get();
            if (previous == pending.generation
                    || !nativeResourceRequest.compareAndSet(previous, pending.generation)) return;
        }
        ReconcileRequester requester = reconcileRequester;
        if (requester != null) requester.request();
    }

    private HookMethod loadHook() {
        return new HookMethod() {
            @Override
            protected void before(final HookParam param) throws Throwable {
                if (inactive()) return;
                final LauncherAppsSnapshot current = snapshot.get();
                if (current == null) {
                    AgentDiagnostics.debug(AGENT_ID, "hook.load", "skipped-no-snapshot");
                    return;
                }
                AgentDiagnostics.debug(
                        AGENT_ID, "hook.load", "projecting", "generation", current.generation());
                Object result =
                        loadScope.call(
                                current,
                                new LauncherAppsLoadScope.ScopedCall<Object>() {
                                    @Override
                                    public Object run() throws Throwable {
                                        return invokeOriginalTerminally(param);
                                    }
                                });
                param.setResult(result);
                requestNativeIconReconcile(true);
            }
        };
    }

    private HookMethod factoryHook() {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) throws Throwable {
                if (inactive()) return;
                if (param.throwable() != null) {
                    AgentDiagnostics.debug(AGENT_ID, "hook.factory", "skipped-oem-failure");
                    return;
                }
                String token = param.arg(0);
                Integer screenId = param.arg(1);
                Object projected =
                        factoryProjection.project(
                                token, screenId == null ? -1 : screenId, param.result());
                param.setResult(projected);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "hook.factory",
                        "projected",
                        "token",
                        token,
                        "screen_id",
                        screenId == null ? -1 : screenId,
                        "bean_identity",
                        projected == null ? 0 : System.identityHashCode(projected),
                        "registry_present",
                        registry.find(projected) != null);
            }
        };
    }

    private Object nativeApps(int screenId) {
        unfilteredReads.set(unfilteredReads.get() + 1);
        try {
            return invoke(capabilities.method("manager-get-all-apps"), null, screenId);
        } finally {
            unfilteredReads.set(unfilteredReads.get() - 1);
        }
    }

    private String visibilityIdentity(Object bean, int screenId, LauncherAppsSnapshot current)
            throws Throwable {
        String token = (String) invoke(capabilities.method("bean-get-sub-type"), bean);
        if (token == null || token.isEmpty()) return null;
        int user = android.os.Process.myUid() / 100000;
        if (current.catalog().get(token) != null) return LauncherAppsIdentity.user(user, token);
        LauncherAppsAccountScope account =
                currentAccount == null ? resolveAccount(true) : currentAccount;
        return LauncherAppsIdentity.original(
                user, account.accountId(), capabilities.contractId(), token);
    }

    private boolean ambiguousNativeTokens(List<?> beans) {
        Set<String> tokens = new LinkedHashSet<>();
        for (Object bean : beans) {
            if (bean == null) return true;
            Object token = invoke(capabilities.method("bean-get-sub-type"), bean);
            if (!(token instanceof String)
                    || ((String) token).isEmpty()
                    || !tokens.add((String) token)) return true;
        }
        return false;
    }

    private List<?> visibleBeans(List<?> nativeBeans, int screen, LauncherAppsSnapshot current)
            throws Throwable {
        if (visibilityConfig.itemVisibility().isEmpty() || ambiguousNativeTokens(nativeBeans))
            return nativeBeans;
        List<Object> visible = new ArrayList<>();
        for (Object bean : nativeBeans) {
            if (bean == null) continue;
            String identity = visibilityIdentity(bean, screen, current);
            if (identity == null || visibilityConfig.visible(identity)) visible.add(bean);
        }
        // Native drag mutates the getter result also held by the mounted adapter.
        return visible.size() == nativeBeans.size() ? nativeBeans : visible;
    }

    private HookMethod mountedBarInitHook() {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) throws Throwable {
                if (inactive() || param.throwable() != null) return;
                Object bar = param.thiz();
                LauncherAppsSnapshot current = snapshot.get();
                Integer screen = param.arg(0);
                if (bar == null || current == null || screen == null) return;
                boolean known = false;
                java.util.Iterator<WeakReference<Object>> entries = mountedBars.iterator();
                while (entries.hasNext()) {
                    Object previous = entries.next().get();
                    if (previous == null) entries.remove();
                    else if (previous == bar) known = true;
                }
                if (!known) mountedBars.add(new WeakReference<Object>(bar));
                Field beans = capabilities.field("bar-beans");
                beans.setAccessible(true);
                Object value = beans.get(bar);
                if (!(value instanceof List))
                    throw new IllegalStateException("mounted-bar-list-unavailable");
                List<?> projected = visibleBeans((List<?>) value, screen, current);
                beans.set(bar, projected);
                rebindMountedBar(bar, projected, false);
            }
        };
    }

    private void rebindMountedBar(Object bar, Object beans, boolean notify) throws Throwable {
        Field adapterField = capabilities.field("bar-adapter");
        adapterField.setAccessible(true);
        Object adapter = adapterField.get(bar);
        if (adapter == null) return; // Initial native setListener constructs it after initApps.
        Field adapterBeans = capabilities.field("adapter-beans");
        adapterBeans.setAccessible(true);
        adapterBeans.set(adapter, beans);
        if (notify) invoke(capabilities.method("adapter-notify-data-set-changed"), adapter);
    }

    private void rebindMountedBarsAfterCleanup() throws Throwable {
        if (capabilities.nxp()) return;
        Field beans = capabilities.field("bar-beans");
        beans.setAccessible(true);
        for (WeakReference<Object> reference : mountedBars) {
            Object bar = reference.get();
            if (bar != null) {
                Field screen = capabilities.field("bar-screen-id");
                screen.setAccessible(true);
                Object nativeBeans = nativeApps(screen.getInt(bar));
                beans.set(bar, nativeBeans);
                rebindMountedBar(bar, nativeBeans, true);
            }
        }
    }

    private HookMethod visibilityHook() {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) throws Throwable {
                if (inactive()
                        || unfilteredReads.get() > 0
                        || param.throwable() != null
                        || visibilityConfig.itemVisibility().isEmpty()) return;
                LauncherAppsSnapshot current = snapshot.get();
                Integer screen = param.arg(0);
                if (current == null || screen == null || !(param.result() instanceof List)) return;
                if (ambiguousNativeTokens((List<?>) param.result())) {
                    AgentDiagnostics.info(
                            AGENT_ID,
                            "visibility.project",
                            "unsupported-ambiguous-order",
                            "screen_id",
                            screen);
                    return;
                }
                param.setResult(visibleBeans((List<?>) param.result(), screen, current));
            }
        };
    }

    private HookMethod visibleSwapHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) throws Throwable {
                if (inactive() || visibilityConfig.itemVisibility().isEmpty()) return;
                try {
                    LauncherAppsSnapshot current = snapshot.get();
                    if (current == null) return;
                    Integer screen = param.arg(0), from = param.arg(1), to = param.arg(2);
                    if (screen == null || from == null || to == null) return;
                    Object value = nativeApps(screen);
                    if (!(value instanceof List))
                        throw new IllegalStateException("oem-app-list-unavailable");
                    if (ambiguousNativeTokens((List<?>) value)) {
                        AgentDiagnostics.info(
                                AGENT_ID,
                                "visibility.swap",
                                "native-passthrough-ambiguous-order",
                                "screen_id",
                                screen);
                        return;
                    }
                    List<String> nativeTokens = new ArrayList<>();
                    Set<String> hidden = new LinkedHashSet<>();
                    for (Object bean : (List<?>) value) {
                        String token =
                                (String) invoke(capabilities.method("bean-get-sub-type"), bean);
                        LauncherAppsOrder.of(Collections.singletonList(token));
                        nativeTokens.add(token);
                        String identity = visibilityIdentity(bean, screen, current);
                        if (identity != null && !visibilityConfig.visible(identity))
                            hidden.add(token);
                    }
                    if (hidden.isEmpty()) return;
                    LauncherAppsAccountScope account = resolveAccount(true);
                    SharedPreferences preferences = (SharedPreferences) account.preferencesHandle();
                    String key = preferenceKey(screen);
                    LauncherAppsBucketKey bucket =
                            new LauncherAppsBucketKey(account.accountId(), key, screen);
                    String previousCsv = preferences.getString(key, null);
                    if (previousCsv == null
                            || !LauncherAppsOrder.parse(previousCsv)
                                    .tokens()
                                    .equals(nativeTokens)) {
                        throw new IllegalStateException("visible-order-conflict");
                    }
                    Set<String> available = new LinkedHashSet<>(nativeTokens);
                    LauncherAppsFullOrder stored = stateStore.fullOrder(bucket);
                    LauncherAppsFullOrder before =
                            stored == null
                                    ? new LauncherAppsFullOrder(nativeTokens)
                                    : stored.append(nativeTokens)
                                            .reorder(
                                                    nativeTokens,
                                                    Collections.<String>emptySet(),
                                                    available);
                    List<String> visible =
                            new ArrayList<>(before.project(hidden, available).tokens());
                    if (from < 0 || to < 0 || from >= visible.size() || to >= visible.size()) {
                        throw new IllegalArgumentException("invalid-visible-swap");
                    }
                    visible.add(to, visible.remove((int) from));
                    LauncherAppsFullOrder after = before.reorder(visible, hidden, available);
                    String nextCsv = after.project(Collections.<String>emptySet(), available).csv();
                    stateStore.recordPendingMutation(
                            bucket,
                            previousCsv,
                            stateStore.ownedTokens(bucket),
                            nextCsv,
                            before,
                            after);
                    if (!previousCsv.equals(preferences.getString(key, null))) {
                        throw new IllegalStateException("visible-order-conflict");
                    }
                    if (!preferences.edit().putString(key, nextCsv).commit()
                            || !nextCsv.equals(preferences.getString(key, null))) {
                        throw new IllegalStateException("visible-order-write-failed");
                    }
                    stateStore.markPendingOwnershipCommitted(bucket);
                    stateStore.clearPendingMutation(bucket);
                    param.setResult(null);
                    invoke(capabilities.method("manager-reload"), null);
                    AgentDiagnostics.info(
                            AGENT_ID,
                            "visibility.swap",
                            "applied",
                            "screen_id",
                            screen,
                            "hidden",
                            hidden.size());
                } catch (Throwable failure) {
                    // The outer callback fence reports failures. Mark this invocation terminal
                    // first so it can never fall through to OEM swap with filtered indices.
                    param.setResult(null);
                    throw failure;
                }
            }
        };
    }

    private void startInventoryPublication() {
        if (inventoryWorker != null) return;
        inventoryMain = new android.os.Handler(android.os.Looper.getMainLooper());
        inventoryWorker =
                java.util.concurrent.Executors.newSingleThreadScheduledExecutor(
                        new java.util.concurrent.ThreadFactory() {
                            @Override
                            public Thread newThread(Runnable task) {
                                Thread thread = new Thread(task, "launcher-inventory");
                                thread.setDaemon(true);
                                return thread;
                            }
                        });
        inventoryWorker.scheduleWithFixedDelay(
                new Runnable() {
                    @Override
                    public void run() {
                        inventoryMain.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        if (!inactive()) captureInventory();
                                    }
                                });
                    }
                },
                10,
                10,
                java.util.concurrent.TimeUnit.SECONDS);
    }

    private String originalPackageName(Object bean) {
        Object value = invoke(capabilities.method("bean-get-package-name"), bean);
        if (!(value instanceof String)) return null;
        String name = (String) value;
        return name.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+") ? name : null;
    }

    private void captureInventory() {
        if (inactive() || capabilities.nxp() || inventoryWorker == null) return;
        LauncherAppsSnapshot current = snapshot.get();
        if (current == null) return;
        try {
            final List<LauncherApplicationsInventory.Item> items = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            Map<String, Integer> originalTypes = new HashMap<>();
            int user = android.os.Process.myUid() / 100000;
            for (LauncherAppsInstalledAppDescriptor app : current.catalog().ordered()) {
                String identity = LauncherAppsIdentity.user(user, app.packageName());
                if (seen.add(identity))
                    items.add(
                            new LauncherApplicationsInventory.Item(
                                    identity, app.label(), "installed"));
            }
            for (int screen : supportedScreens()) {
                Object value = nativeApps(screen);
                if (!(value instanceof List))
                    throw new IllegalStateException("oem-app-list-unavailable");
                if (ambiguousNativeTokens((List<?>) value)) {
                    AgentDiagnostics.info(
                            AGENT_ID,
                            "inventory.capture",
                            "unsupported-ambiguous-order",
                            "screen_id",
                            screen);
                    continue;
                }
                for (Object bean : (List<?>) value) {
                    String token = (String) invoke(capabilities.method("bean-get-sub-type"), bean);
                    if (current.catalog().get(token) != null) continue;
                    String identity = visibilityIdentity(bean, screen, current);
                    if (identity == null) continue;
                    Integer type = (Integer) invoke(capabilities.method("bean-get-type"), bean);
                    Integer previousType = originalTypes.put(identity, type);
                    if (previousType != null && !previousType.equals(type)) {
                        throw new IllegalStateException("original-identity-kind-conflict");
                    }
                    if (!seen.add(identity)) continue;
                    Integer nameRes =
                            (Integer) invoke(capabilities.method("bean-get-name-res"), bean);
                    if (nameRes == null || nameRes == 0)
                        throw new IllegalStateException("original-label-unavailable");
                    String label = context.getResources().getString(nameRes);
                    items.add(
                            new LauncherApplicationsInventory.Item(
                                    identity,
                                    label,
                                    type != null && type != 1 ? "folder" : "original",
                                    type != null && type == 1 ? originalPackageName(bean) : null,
                                    user));
                }
            }
            final java.util.concurrent.ScheduledExecutorService worker = inventoryWorker;
            worker.execute(
                    new Runnable() {
                        @Override
                        public void run() {
                            if (!inactive()) {
                                try {
                                    LauncherApplicationsInventory.publish(
                                            LauncherApplicationsInventory.NATIVE, items);
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    AgentDiagnostics.info(
                                            AGENT_ID,
                                            "inventory.publish",
                                            "failed",
                                            "error_type",
                                            failure.getClass().getName());
                                }
                            }
                        }
                    });
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.info(
                    AGENT_ID,
                    "inventory.capture",
                    "failed",
                    "error_type",
                    failure.getClass().getName());
        }
    }

    private void observeUnmanagedBind(
            Object adapter, Object bean, int position, LauncherAppsSnapshot current) {
        try {
            Object icon = invoke(capabilities.method("bean-get-icon"), bean);
            if (!(icon instanceof Integer)
                    || ((Integer) icon) != 0
                    || !unmanagedEvidence.claim(bean, current.generation())) return;
            Object token = invoke(capabilities.method("bean-get-sub-type"), bean);
            Object packageName = invoke(capabilities.method("bean-get-package-name"), bean);
            Object type = invoke(capabilities.method("bean-get-type"), bean);
            String key = token instanceof String ? (String) token : "";
            AgentDiagnostics.info(
                    AGENT_ID,
                    "item.unmanaged-zero-icon",
                    "before-oem",
                    "bean_class",
                    bean.getClass().getName(),
                    "bean_identity",
                    System.identityHashCode(bean),
                    "adapter_identity",
                    System.identityHashCode(adapter),
                    "position",
                    position,
                    "generation",
                    current.generation(),
                    "registry_size",
                    registry.size(),
                    "icon_resource",
                    icon,
                    "type",
                    type,
                    "token",
                    key.length() <= 256 ? key : "overflow",
                    "package_name",
                    packageName instanceof String && ((String) packageName).length() <= 256
                            ? packageName
                            : "unavailable",
                    "catalog_present",
                    current.catalog().get(key) != null,
                    "owned_primary",
                    current.ownsToken(0, key),
                    "owned_secondary",
                    current.ownsToken(1, key));
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            // Diagnostic access must not change the existing OEM dispatch outcome.
        }
    }

    private HookMethod ownedBinderHook(String beansKey, String holderPrefix) {
        return new OwnedBinderHook(
                binderHook(beansKey, holderPrefix),
                capabilities.field(beansKey),
                capabilities.field(
                        "holder".equals(holderPrefix)
                                ? "holder-item-view"
                                : holderPrefix + ".itemView"));
    }

    private HookMethod binderHook(final String beansKey, final String holderPrefix) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) throws Throwable {
                if (inactive()) return;
                LauncherAppsSnapshot current = snapshot.get();
                if (current == null) {
                    AgentDiagnostics.debug(AGENT_ID, "hook.bind", "skipped-no-snapshot");
                    return;
                }
                Object holder = param.arg(0);
                Integer position = param.arg(1);
                if (holder == null || position == null) {
                    AgentDiagnostics.debug(AGENT_ID, "hook.bind", "skipped-invalid-arguments");
                    return;
                }
                Field beansField = capabilities.field(beansKey);
                beansField.setAccessible(true);
                Object value = beansField.get(param.thiz());
                if (!(value instanceof List)) {
                    AgentDiagnostics.debug(AGENT_ID, "hook.bind", "skipped-beans-unavailable");
                    return;
                }
                List<?> beans = (List<?>) value;
                if (position < 0 || position >= beans.size()) {
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "hook.bind",
                            "skipped-position-out-of-range",
                            "position",
                            position,
                            "size",
                            beans.size());
                    return;
                }
                Object bean = beans.get(position);
                LauncherAppsItemRegistry.Registration registration =
                        registry.refresh(bean, current);
                if (registration == null) {
                    try {
                        Field icon =
                                capabilities.field(
                                        "holder".equals(holderPrefix)
                                                ? "holder-icon-view"
                                                : holderPrefix + ".iconView");
                        icon.setAccessible(true);
                        LauncherAppsAndroidBindingTarget.restoreNativeWidth(
                                (View) icon.get(holder));
                    } catch (Throwable failure) {
                        AgentContractFailures.rethrowIfFatal(failure);
                    }
                    observeUnmanagedBind(param.thiz(), bean, position, current);
                    LauncherAppsStockBindEvidence.Binding observation =
                            registration == null
                                    ? observeStockBind(
                                            param, bean, holder, holderPrefix, current.generation())
                                    : null;
                    LauncherAppsItemBinder.Result result =
                            itemBinder.bind(
                                    bean,
                                    current.generation(),
                                    observation == null ? null : observation.target,
                                    null);
                    if (result != LauncherAppsItemBinder.Result.PASS_THROUGH) param.setResult(null);
                    try {
                        stockBindEvidence.boundary(
                                observation,
                                result == LauncherAppsItemBinder.Result.PASS_THROUGH,
                                context,
                                capabilities);
                    } catch (Throwable failure) {
                        stockBindEvidence.cancel();
                        AgentContractFailures.rethrowIfFatal(failure);
                    }
                    AgentDiagnostics.debug(
                            AGENT_ID,
                            "hook.bind",
                            result.name().toLowerCase(java.util.Locale.ROOT),
                            "position",
                            position,
                            "generation",
                            current.generation());
                    if (result == LauncherAppsItemBinder.Result.PASS_THROUGH) {
                        try {
                            bindTrace.enter(
                                    param,
                                    param.thiz(),
                                    beans,
                                    bean,
                                    position,
                                    ((Integer) invoke(capabilities.method("bean-get-icon"), bean))
                                            .intValue(),
                                    current.generation());
                        } catch (Throwable failure) {
                            AgentContractFailures.rethrowIfFatal(failure);
                        }
                    }
                    return;
                }
                if (registration.generation() != current.generation()) {
                    LauncherAppsItemBinder.Result result =
                            itemBinder.bind(
                                    bean,
                                    current.generation(),
                                    bindingTarget(
                                            holder,
                                            holderPrefix,
                                            null,
                                            registration.screenId() == 0),
                                    null);
                    if (result != LauncherAppsItemBinder.Result.PASS_THROUGH) param.setResult(null);
                    return;
                }
                final boolean usePrepared = iconPrewarmRequired;
                final LauncherAppsIconCatalog bindIcons = preparedIcons;
                Drawable nativeIcon =
                        usePrepared
                                ? null
                                : registration != null
                                                && registration.generation() == current.generation()
                                        ? nativeReferenceIcon(registration.screenId())
                                        : null;
                boolean steelStyle = registration == null || registration.screenId() == 0;
                if (!usePrepared && nativeIcon != null && steelStyle)
                    steelStyle = !"simple".equals(currentThemeTitle());
                LauncherAppsAndroidBindingTarget target =
                        bindingTarget(holder, holderPrefix, nativeIcon, steelStyle);
                // Managed binds skip OEM updateItemTheme; retain its native label-color path.
                target.applyNativeLabelTheme(
                        invoke(capabilities.method("theme-instance"), null, context),
                        capabilities.method("theme-color"));
                LauncherAppsItemBinder.Result result =
                        itemBinder.bind(
                                bean,
                                current.generation(),
                                target,
                                usePrepared
                                        ? new LauncherAppsItemBinder.MetadataProvider() {
                                            @Override
                                            public Object icon(
                                                    LauncherAppsInstalledAppDescriptor descriptor) {
                                                LauncherAppsIconCatalog icons = bindIcons;
                                                return icons == null
                                                                || icons.generation
                                                                        != current.generation()
                                                        ? null
                                                        : icons.drawable(
                                                                context,
                                                                descriptor.packageName(),
                                                                registration.screenId());
                                            }
                                        }
                                        : new LauncherAppsAndroidInstalledMetadataProvider(
                                                context.getPackageManager()));
                if (result != LauncherAppsItemBinder.Result.PASS_THROUGH) param.setResult(null);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "hook.bind",
                        result.name().toLowerCase(java.util.Locale.ROOT),
                        "position",
                        position,
                        "generation",
                        current.generation());
            }

            @Override
            protected void after(HookParam param) {
                if (inactive()) {
                    stockBindEvidence.cancel();
                    return;
                }
                try {
                    stockBindEvidence.complete(param, context, capabilities);
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                }
            }
        };
    }

    private LauncherAppsStockBindEvidence.Binding observeStockBind(
            HookParam param, Object bean, Object holder, String holderPrefix, long generation) {
        if (stockBindEvidence.active(generation)) return null;
        try {
            if (stockScreensGeneration != generation) {
                stockScreens.clear();
                stockScreensGeneration = generation;
                for (int candidate = 0; candidate <= 1; candidate++) {
                    Object list;
                    if (capabilities.nxp()) {
                        WeakReference<Object> reference = nxpViews.get(candidate);
                        Object view = reference == null ? null : reference.get();
                        if (view == null) continue;
                        Field field = capabilities.field("nxp-beans");
                        field.setAccessible(true);
                        list = field.get(view);
                    } else {
                        list = invoke(capabilities.method("manager-get-all-apps"), null, candidate);
                    }
                    if (list instanceof List) stockScreens.put(candidate, (List<?>) list);
                }
            }
            int screenId = -1;
            List<?> screenBeans = null;
            for (Map.Entry<Integer, List<?>> screen : stockScreens.entrySet()) {
                int candidate = screen.getKey();
                Object list = screen.getValue();
                if (!(list instanceof List)) continue;
                for (Object item : (List<?>) list) {
                    if (item != bean) continue;
                    if (screenId != -1 && screenId != candidate) return null;
                    screenId = candidate;
                    screenBeans = (List<?>) list;
                }
            }
            if (screenId < 0) return null;
            return stockBindEvidence.begin(
                    param,
                    bean,
                    generation,
                    screenId,
                    bindingTarget(holder, holderPrefix, null, true),
                    context,
                    capabilities,
                    screenBeans,
                    registry);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return null;
        }
    }

    LauncherAppsIconRenderPlan[] captureIconPlans() {
        long captureStarted = System.nanoTime();
        ensureActive();
        try {
            if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper())
                throw new IllegalStateException("icon-plan-main-thread-required");
            if (capabilities.nxp()) return null;
            android.content.res.Resources resources = context.getResources();
            int layout =
                    resources.getIdentifier("all_app_item", "layout", context.getPackageName());
            int iconId = resources.getIdentifier("item_icon", "id", context.getPackageName());
            if (layout == 0 || iconId == 0) {
                iconPrewarmSupported = false;
                AgentDiagnostics.debug(AGENT_ID, "icon.plan", "unsupported-native-layout");
                return null;
            }
            View root = android.view.LayoutInflater.from(context).inflate(layout, null);
            View icon = root.findViewById(iconId);
            if (icon == null || icon.getLayoutParams() == null) return null;
            int width = icon.getLayoutParams().width, height = icon.getLayoutParams().height;
            if (width <= 0 || height <= 0 || width > 4096 || height > 4096) {
                iconPrewarmSupported = false;
                AgentDiagnostics.debug(AGENT_ID, "icon.plan", "unsupported-native-geometry");
                return null;
            }
            String themeTitle = currentThemeTitle();
            String themeIdentity = completeThemeIdentity(themeTitle);
            if (themeIdentity == null) {
                AgentDiagnostics.debug(AGENT_ID, "icon.plan", "theme-resources-pending");
                return null;
            }
            Drawable nativeReference = nativeReferenceIcon(1);
            LauncherAppsIconDrawable.NativeStyle style =
                    nativeIconStyle(!"simple".equals(themeTitle));
            if (style == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "icon.plan",
                        iconPrewarmSupported ? "pending-native-style" : "unsupported-native-style");
                return null;
            }

            android.graphics.Bitmap reference = snapshotPixels(nativeReference, width, height);
            android.graphics.Bitmap frame =
                    style == null ? null : snapshotPixels(style.frame, width, height);
            android.graphics.Bitmap surface =
                    style == null ? null : snapshotPixels(style.surface, width, height);
            android.graphics.Bitmap silhouette =
                    style == null ? null : snapshotPixels(style.silhouette, width, height);
            String configuration = resources.getConfiguration().toString();
            // A new installed renderer must never reuse derivatives produced by older code.
            themeIdentity =
                    LauncherAppsIconCache.key(
                            themeIdentity, String.valueOf(AgentEntry.codeGenerationId()));
            if (!themeTitle.equals(currentThemeTitle())) return null;
            return new LauncherAppsIconRenderPlan[] {
                new LauncherAppsIconRenderPlan(
                        resources,
                        reference,
                        frame,
                        surface,
                        silhouette,
                        width,
                        height,
                        !"simple".equals(themeTitle),
                        themeIdentity,
                        configuration,
                        0,
                        style.glyph == null ? null : snapshotPixels(style.glyph, width, height)),
                new LauncherAppsIconRenderPlan(
                        resources,
                        reference,
                        frame,
                        surface,
                        silhouette,
                        width,
                        height,
                        false,
                        themeIdentity,
                        configuration,
                        1)
            };
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "icon.plan",
                    "pending-native-resources",
                    "error_type",
                    failure.getClass().getSimpleName());
            return null;
        } finally {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "icon.plan",
                    "capture-finished",
                    "elapsed_us",
                    (System.nanoTime() - captureStarted) / 1000L);
        }
    }

    private String currentThemeTitle() throws Throwable {
        if (capabilities.nxp()
                || capabilities.method("theme-manager-instance") == null
                || capabilities.method("theme-current-title") == null) return null;
        Object manager = invoke(capabilities.method("theme-manager-instance"), null, context);
        Object title = invoke(capabilities.method("theme-current-title"), manager);
        return title instanceof String ? (String) title : null;
    }

    private String completeThemeIdentity(String theme) throws Throwable {
        if (theme == null) return null;
        if (!"default".equals(theme)) {
            String key =
                    "simple".equals(theme)
                            ? "simple"
                            : "golden".equals(theme) ? "golden" : "default";
            Object skin = invoke(capabilities.method("theme-" + key + "-instance"), null, context);
            Field resources = capabilities.field("theme-" + key + "-resources");
            resources.setAccessible(true);
            if (!(resources.get(skin) instanceof android.content.res.Resources)) return null;
        }
        android.content.pm.PackageInfo info =
                context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        return LauncherAppsIconCache.key(
                theme,
                context.getPackageName(),
                Long.toString(info.getLongVersionCode()),
                Long.toString(info.lastUpdateTime));
    }

    private static android.graphics.Bitmap snapshotPixels(
            Drawable drawable, int width, int height) {
        android.graphics.Rect bounds = new android.graphics.Rect(drawable.getBounds());
        android.graphics.Bitmap pixels =
                android.graphics.Bitmap.createBitmap(
                        width, height, android.graphics.Bitmap.Config.ARGB_8888);
        try {
            drawable.setBounds(0, 0, width, height);
            drawable.draw(new android.graphics.Canvas(pixels));
        } finally {
            drawable.setBounds(bounds);
        }
        return pixels;
    }

    synchronized void prepareCatalogIcons(
            LauncherAppsInstalledAppCatalog catalog,
            LauncherAppsIconRenderPlan[] plans,
            LauncherAppsIconCache.Publication publication) {
        try (AgentCacheFence.Lease admission = AgentCacheFence.acquireLauncherIcons()) {
            if (admission == null || cacheQuiesced) {
                quiesceIconCache();
                return;
            }

            if (capabilities.nxp() || !iconPrewarmSupported || stopped || !publication.current())
                return;
            iconPrewarmRequired = true;
            try {
                if (iconCache == null) {
                    try {
                        iconCache = new LauncherAppsIconCache(context.getCacheDir());
                    } catch (java.io.IOException failure) {
                        iconCache = LauncherAppsIconCache.memoryOnly();
                        AgentDiagnostics.debug(
                                AGENT_ID,
                                "icon.cache",
                                "memory-only",
                                "error_type",
                                failure.getClass().getSimpleName());
                    }
                }
                Set<String> invalidated = new java.util.LinkedHashSet<>();
                String packageName;
                int queued = iconInvalidations.size();
                for (int index = 0; index < queued; index++) {
                    packageName = iconInvalidations.poll();
                    if (packageName != null) invalidated.add(packageName);
                }
                LauncherAppsIconCatalog icons;
                try {
                    icons =
                            LauncherAppsIconCatalog.prepare(
                                    context, catalog, plans, iconCache, publication, invalidated);
                } finally {
                    if (plans == null || !publication.current())
                        iconInvalidations.addAll(invalidated);
                }
                if (publication.current() && !stopped) pendingIcons = icons;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "icon.prepare",
                        "cache-unavailable",
                        "error_type",
                        failure.getClass().getSimpleName());
            }
        }
    }

    synchronized void quiesceIconCache() {
        cacheQuiesced = true;
        if (iconCache != null) iconCache.close();
        pendingIcons = null;
        // Existing views keep immutable pixels. New bindings retain the prior live renderer.
        iconPrewarmRequired = false;
        AgentDiagnostics.debug(AGENT_ID, "icon.cache", "quiesced");
    }

    private Drawable nativeReferenceIcon(int screenId) throws Throwable {
        try {
            if (capabilities.nxp()) return null;
            String name =
                    screenId == 0 && !"simple".equals(currentThemeTitle())
                            ? "folder_hotseat"
                            : "ic_app_cloudapp";
            int resource =
                    context.getResources()
                            .getIdentifier(name, "drawable", context.getPackageName());
            if (resource == 0) {
                iconPrewarmSupported = false;
                return null;
            }
            Object theme = invoke(capabilities.method("theme-instance"), null, context);
            Object drawable = invoke(capabilities.method("theme-drawable"), theme, resource);
            if (!(drawable instanceof Drawable)) return null;
            return (Drawable) drawable;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "icon.reference",
                    "pending-native-style",
                    "error_type",
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    private LauncherAppsAndroidBindingTarget bindingTarget(
            Object holder, String holderPrefix, Drawable nativeIcon, boolean steelStyle)
            throws Throwable {
        Field item =
                capabilities.field(
                        "holder".equals(holderPrefix)
                                ? "holder-item-view"
                                : holderPrefix + ".itemView");
        Field icon =
                capabilities.field(
                        "holder".equals(holderPrefix)
                                ? "holder-icon-view"
                                : holderPrefix + ".iconView");
        Field name =
                capabilities.field(
                        "holder".equals(holderPrefix)
                                ? "holder-name-view"
                                : holderPrefix + ".nameView");
        item.setAccessible(true);
        icon.setAccessible(true);
        name.setAccessible(true);
        LauncherAppsIconDrawable.NativeStyle style =
                nativeIcon == null ? null : nativeIconStyle(steelStyle);
        if (nativeIcon != null && style == null) {
            AgentDiagnostics.debug(AGENT_ID, "icon.reference", "unsupported-native-style");
            nativeIcon = null;
        }
        return new LauncherAppsAndroidBindingTarget(
                (View) item.get(holder),
                (View) icon.get(holder),
                (TextView) name.get(holder),
                nativeIcon,
                steelStyle,
                style);
    }

    private LauncherAppsIconDrawable.NativeStyle nativeIconStyle(boolean steelStyle)
            throws Throwable {
        try {
            String[] names = {"folder_hotseat", "ic_app_cloudapp_main", "ic_app_cloudapp"};
            int[] resources = new int[names.length];
            for (int index = 0; index < names.length; index++) {
                resources[index] =
                        context.getResources()
                                .getIdentifier(names[index], "drawable", context.getPackageName());
                if (resources[index] == 0) {
                    iconPrewarmSupported = false;
                    return null;
                }
            }
            Object theme = invoke(capabilities.method("theme-instance"), null, context);
            Drawable[] drawables = new Drawable[names.length];
            for (int index = 0; index < names.length; index++) {
                Object drawable =
                        invoke(capabilities.method("theme-drawable"), theme, resources[index]);
                if (!(drawable instanceof Drawable)) return null;
                drawables[index] = (Drawable) drawable;
            }
            Drawable glyph =
                    drawables[1]; // Native framed-icon body supplies geometry, never Music.
            return new LauncherAppsIconDrawable.NativeStyle(
                    drawables[0], drawables[1], drawables[2], glyph);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "icon.reference",
                    "pending-native-style",
                    "error_type",
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    private HookMethod baseClickHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) throws Throwable {
                if (inactive()) return;
                LauncherAppsSnapshot current = snapshot.get();
                View view = param.arg(0);
                if (current == null || view == null) {
                    AgentDiagnostics.debug(AGENT_ID, "hook.click", "skipped-unavailable-state");
                    return;
                }
                Field screen = capabilities.field("bar-screen-id");
                screen.setAccessible(true);
                boolean handled =
                        clickHandler.handle(
                                view.getTag(),
                                current.generation(),
                                view.getContext(),
                                screen.getInt(param.thiz()));
                if (handled) {
                    param.setResult(null);
                }
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "hook.click",
                        handled ? "handled" : "passed-through",
                        "generation",
                        current.generation());
            }
        };
    }

    private HookMethod accountTransitionHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) throws Throwable {
                if (inactive()) return;
                AgentDiagnostics.info(AGENT_ID, "account.transition", "started");
                LauncherAppsAccountScope previous =
                        currentAccount == null ? resolveAccount(true) : currentAccount;
                currentAccount = previous;
                Object result = invokeOriginalTerminally(param);
                LauncherAppsAccountScope resolved = resolveAccount(true);
                if (!previous.sameCapturedScope(resolved)) {
                    rollbackCurrentAccount();
                    if (capabilities.nxp()) nxpViews.clear();
                } else {
                    AgentDiagnostics.debug(AGENT_ID, "account.transition", "same-scope-preserved");
                }
                currentAccount = resolved;
                param.setResult(result);
                ReconcileRequester requester = reconcileRequester;
                if (requester != null) requester.request();
                AgentDiagnostics.info(AGENT_ID, "account.transition", "reconcile-requested");
            }
        };
    }

    private LauncherAppsBeanFactoryHook createFactoryProjection() {
        final Constructor<?> constructor = capabilities.constructor("bean-constructor");
        final Method setSubtype = capabilities.method("bean-set-sub-type");
        constructor.setAccessible(true);
        setSubtype.setAccessible(true);
        return new LauncherAppsBeanFactoryHook(
                loadScope,
                registry,
                new LauncherAppsBeanFactoryHook.IconReadiness() {
                    @Override
                    public boolean ready(String packageName, int screen, long generation) {
                        LauncherAppsIconCatalog icons = preparedIcons;
                        return !iconPrewarmRequired
                                || (icons != null
                                        && icons.generation == generation
                                        && icons.ready(packageName, screen));
                    }
                },
                new LauncherAppsBeanFactoryHook.BeanCreator() {
                    @Override
                    public Object createInstalledBean(String packageName) throws Throwable {
                        Object bean = constructor.newInstance(0, 0, packageName);
                        invoke(setSubtype, bean, packageName);
                        return bean;
                    }
                });
    }

    private void rollbackCurrentAccount() {
        AgentDiagnostics.debug(AGENT_ID, "rollback", "started");
        LauncherAppsAccountScope account = currentAccount;
        if (account == null) {
            try {
                account = resolveAccount(false);
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "rollback",
                        "account-unavailable",
                        "error_type",
                        AgentDiagnostics.failureClass(failure),
                        "error_message",
                        AgentDiagnostics.failureMessage(failure));
                throw runtimeFailure("launcher-rollback-account-unavailable", failure);
            }
        }
        if (stateStore != null && !stateStore.pendingBuckets().isEmpty()) {
            try {
                recoverPendingMutations(account);
            } catch (Throwable recoveryFailure) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "rollback",
                        "pending-recovery-failed",
                        "error_type",
                        AgentDiagnostics.failureClass(recoveryFailure),
                        "error_message",
                        AgentDiagnostics.failureMessage(recoveryFailure));
                throw runtimeFailure("launcher-rollback-pending-recovery-failed", recoveryFailure);
            }
        }
        LauncherAppsSnapshot current = snapshot.get();
        LauncherAppsInstalledAppCatalog catalog =
                current == null
                        ? LauncherAppsInstalledAppCatalog.create(
                                0,
                                Collections.<LauncherAppsInstalledAppDescriptor>emptyList(),
                                java.util.Locale.ROOT)
                        : current.catalog();
        List<Integer> screens = supportedScreens();
        Map<Integer, Set<String>> ownedByScreen = new HashMap<>();
        for (int screenId : screens) {
            LauncherAppsBucketKey bucket =
                    new LauncherAppsBucketKey(
                            account.accountId(), preferenceKey(screenId), screenId);
            ownedByScreen.put(screenId, stateStore.ownedTokens(bucket));
        }
        snapshot.set(
                passiveSnapshot(
                        catalog, current == null ? 0 : current.generation(), ownedByScreen));
        for (int screenId : screens) {
            String key = preferenceKey(screenId);
            LauncherAppsBucketKey bucket =
                    new LauncherAppsBucketKey(account.accountId(), key, screenId);
            SharedPreferences preferences = (SharedPreferences) account.preferencesHandle();
            String persisted = preferences.getString(key, null);
            if (persisted == null || persisted.isEmpty()) {
                stateStore.replaceOwnedTokens(bucket, Collections.<String>emptySet());
                stateStore.clearFullOrder(bucket);
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "rollback.screen",
                        "metadata-removed-empty-order",
                        "screen_id",
                        screenId);
                continue;
            }
            LauncherAppsOrder base = LauncherAppsOrder.parse(persisted);
            LauncherAppsPreferenceSeeder.Result rolledBack =
                    new LauncherAppsPreferenceSeeder()
                            .seed(
                                    base,
                                    Collections.<LauncherAppsInstalledAppDescriptor>emptyList(),
                                    stateStore.ownedTokens(bucket));
            if (!base.csv().equals(rolledBack.order().csv())
                    && !preferences.edit().putString(key, rolledBack.order().csv()).commit()) {
                throw new IllegalStateException("launcher-rollback-commit-failed");
            }
            stateStore.replaceOwnedTokens(bucket, Collections.<String>emptySet());
            stateStore.clearFullOrder(bucket);
            AgentDiagnostics.debug(AGENT_ID, "rollback.screen", "complete", "screen_id", screenId);
        }
        if (capabilities.nxp()) reloadNxpViews();
        else invoke(capabilities.method("manager-reload"), null);
        registry.clear();
        stateStore.deleteBackingStoreIfEmpty();
        AgentDiagnostics.info(AGENT_ID, "rollback", "complete", "screens", screens.size());
    }

    private LauncherAppsAccountScope resolveAccount(boolean setup) {
        try {
            Object info = invoke(capabilities.method("account-info"), null);
            String id = (String) invoke(capabilities.method("account-id"), null, info);
            String resolved =
                    setup
                            ? LauncherAppsAccountScope.normalizeSetupAccountId(id)
                            : LauncherAppsAccountScope.requireResolvedAccountId(id);
            Object preferences = invoke(capabilities.method("account-preferences"), null);
            return new LauncherAppsAccountScope(resolved, preferences);
        } catch (Throwable failure) {
            throw runtimeFailure("account-scope-unavailable", failure);
        }
    }

    private List<Integer> supportedScreens() {
        List<Integer> result = new ArrayList<>();
        result.add(0);
        if (capabilities.nxp()) {
            result.add(1);
            return result;
        }
        if (capabilities.secondaryGrid()) {
            try {
                Object second = nativeApps(1);
                if (second instanceof List && second != nativeApps(0)) {
                    result.add(1);
                }
            } catch (Throwable failure) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "screen.detect",
                        "secondary-disabled",
                        "error_type",
                        AgentDiagnostics.failureClass(failure),
                        "error_message",
                        AgentDiagnostics.failureMessage(failure));
            }
        }
        AgentDiagnostics.debug(AGENT_ID, "screen.detect", "complete", "screens", result.size());
        return result;
    }

    private List<String> observedTokens(int screenId) throws Throwable {
        Object value = nativeApps(screenId);
        if (!(value instanceof List)) throw new IllegalStateException("oem-app-list-unavailable");
        List<String> result = new ArrayList<>();
        Method subtype = capabilities.method("bean-get-sub-type");
        Method type = capabilities.method("bean-get-type");
        for (Object bean : (List<?>) value) {
            if (bean == null || ((Integer) invoke(type, bean)) != 1) continue;
            String token = (String) invoke(subtype, bean);
            if (token != null && !token.isEmpty()) result.add(token);
        }
        return result;
    }

    private String preferenceKey(int screenId) {
        String key = screenId == 0 ? "constants-all-apps" : "constants-second-all-apps";
        try {
            Field field = capabilities.field(key);
            field.setAccessible(true);
            return (String) field.get(null);
        } catch (Throwable failure) {
            throw runtimeFailure("preference-key-unavailable", failure);
        }
    }

    private LauncherAppsSnapshot passthroughSnapshot(
            LauncherAppsInstalledAppCatalog catalog, long generation) {
        return passiveSnapshot(catalog, generation, Collections.<Integer, Set<String>>emptyMap());
    }

    private LauncherAppsSnapshot passiveSnapshot(
            LauncherAppsInstalledAppCatalog catalog,
            long generation,
            Map<Integer, Set<String>> ownedTokensByScreen) {
        return new LauncherAppsSnapshot(generation, catalog, ownedTokensByScreen);
    }

    JSONObject details() {
        JSONObject details = new JSONObject();
        try {
            details.put("capabilityFamily", capabilities.family());
            details.put(
                    "visibilityUnsupportedScreens",
                    new org.json.JSONArray(visibilityUnsupportedScreens));
            details.put("visibilityCapabilityUnsupported", !visibilityUnsupportedScreens.isEmpty());
        } catch (Throwable failure) {
            throw runtimeFailure("readiness-details-failed", failure);
        }
        return details;
    }

    private void ensureActive() {
        if (inactive()) throw new IllegalStateException("launcher-runtime-inactive");
    }

    void fenceMutations() {
        fenceMutations(null);
    }

    synchronized void fenceMutations(String reason) {
        if (firstFailureReason == null && reason != null) {
            firstFailureReason = reason.length() <= 160 ? reason : reason.substring(0, 160);
        }
        mutationFenced = true;
        callbackFence.close();
        stockBindEvidence.close();
    }

    boolean mutationsFenced() {
        return mutationFenced;
    }

    private boolean inactive() {
        return stopped || mutationFenced;
    }

    private static Object invoke(Method method, Object receiver, Object... arguments) {
        if (method == null) throw new IllegalArgumentException("resolved-method-required");
        String target = method.getDeclaringClass().getSimpleName() + "#" + method.getName();
        try {
            method.setAccessible(true);
            Object result = method.invoke(receiver, arguments);
            return result;
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            AgentContractFailures.rethrowIfFatal(cause);
            AgentDiagnostics.error(
                    AGENT_ID,
                    "oem.invoke",
                    "threw",
                    "target",
                    target,
                    "error_type",
                    AgentDiagnostics.failureClass(cause),
                    "error_message",
                    AgentDiagnostics.failureMessage(cause),
                    "stack",
                    AgentDiagnostics.failureStack(cause));
            throw runtimeFailure("oem-invocation-failed", cause);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.error(
                    AGENT_ID,
                    "oem.invoke",
                    "reflection-failed",
                    "target",
                    target,
                    "error_type",
                    AgentDiagnostics.failureClass(failure),
                    "error_message",
                    AgentDiagnostics.failureMessage(failure),
                    "stack",
                    AgentDiagnostics.failureStack(failure));
            throw runtimeFailure("oem-invocation-failed", failure);
        }
    }

    private static IllegalStateException runtimeFailure(String reason, Throwable cause) {
        return new IllegalStateException(reason, cause);
    }

    private static void reportFailure(String event, String outcome, Throwable failure) {
        AgentDiagnostics.error(
                AGENT_ID,
                event,
                outcome,
                "error_type",
                AgentDiagnostics.failureClass(failure),
                "error_message",
                AgentDiagnostics.failureMessage(failure),
                "stack",
                AgentDiagnostics.failureStack(failure));
    }
}
