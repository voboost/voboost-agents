package ru.voboost.agents.launcher.window;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.LocaleList;
import android.view.inputmethod.InputMethod;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.launcher.apps.LauncherAppsConfig;
import ru.voboost.agents.launcher.apps.LauncherAppsConfigParser;
import ru.voboost.agents.launcher.apps.LauncherAppsIdentity;

/** Verified Android 9/11 ActivityRecord adapters. No device-wide configuration writes. */
public final class LauncherWindowAgent implements Agent {
    private static final String ID = "launcher";
    private final Map<Object, Configuration> original = new WeakHashMap<>();
    private final Map<Object, Configuration> applied = new WeakHashMap<>();
    private final Map<Object, LocaleOverride> localeOverrides = new WeakHashMap<>();
    private final Map<Object, Orientation> orientations = new WeakHashMap<>();
    private volatile Object amOwner;
    private final ThreadLocal<Boolean> inside = new ThreadLocal<>();
    private final List<HookHandle> hooks = new ArrayList<>();
    private volatile boolean enabled;
    private volatile boolean i18nRuEnabled;
    private volatile LauncherAppsConfig settings = new LauncherAppsConfig();
    private volatile boolean stopped;
    private Context systemContext;
    private Class<?> activityRecord;
    private LauncherWindowContract contract;
    private Method parent;
    private Method update;
    private Method ensure;
    private Method ensureDelivery;
    private Method globalConfiguration;
    private Method override;
    private Method configuration;
    private Method applyOverride;
    private Method displayId;
    private Method getRequestedOrientation;
    private Method setRequestedOrientation;
    private Field activityInfo;
    private Field windowController;
    private Constructor<?> infoCopy;
    private Field infoOrientation;
    private Field appInfo;
    private Field service;
    private Field windowConfiguration;
    private Method getBounds;
    private Method setBounds;
    private Method getAppBounds;
    private Method setAppBounds;

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    @Override
    public void start(final AgentContext context) throws Throwable {
        ClassLoader loader = context.targetClassLoader();
        contract = LauncherWindowContract.forSdk(android.os.Build.VERSION.SDK_INT);
        activityRecord = Class.forName(contract.activityRecord, false, loader);
        update = contract.resolveUpdate(activityRecord);
        if (contract.sdk == 30) parent = method(activityRecord, "getParent");
        ensure = method(activityRecord, "ensureActivityConfiguration", int.class, boolean.class);
        ensureDelivery =
                method(
                        activityRecord,
                        "ensureActivityConfiguration",
                        int.class,
                        boolean.class,
                        boolean.class);
        final Method attach =
                contract.resolveAttach(
                        activityRecord, Class.forName(contract.processRecord, false, loader));
        override = method(activityRecord, contract.overrideMethod);
        configuration = method(activityRecord, "getConfiguration");
        applyOverride = method(activityRecord, contract.applyMethod, Configuration.class);
        displayId = method(activityRecord, "getDisplayId");
        if (contract.sdk == 28) appInfo = field(activityRecord, "appInfo");
        activityInfo = field(activityRecord, "info");
        if (contract.sdk == 28)
            windowController = field(activityRecord, "mWindowContainerController");
        getRequestedOrientation = method(activityRecord, "getRequestedOrientation");
        setRequestedOrientation = method(activityRecord, "setRequestedOrientation", int.class);
        infoCopy = ActivityInfo.class.getConstructor(ActivityInfo.class);
        infoOrientation = ActivityInfo.class.getField("screenOrientation");
        service = field(activityRecord, contract.serviceField);
        globalConfiguration = method(service.getType(), "getGlobalConfiguration");
        windowConfiguration = field(Configuration.class, "windowConfiguration");
        Class<?> windows = windowConfiguration.getType();
        getBounds = method(windows, "getBounds");
        setBounds = method(windows, "setBounds", Rect.class);
        getAppBounds = method(windows, "getAppBounds");
        setAppBounds = method(windows, "setAppBounds", Rect.class);
        Class<?> thread = Class.forName("android.app.ActivityThread", false, loader);
        Object current = method(thread, "currentActivityThread").invoke(null);
        systemContext = (Context) method(thread, "getSystemContext").invoke(current);
        if (systemContext == null
                || update.getReturnType() != void.class
                || override.getReturnType() != Configuration.class
                || configuration.getReturnType() != Configuration.class
                || globalConfiguration.getReturnType() != Configuration.class
                || java.lang.reflect.Modifier.isStatic(globalConfiguration.getModifiers())
                || ensure.getReturnType() != boolean.class
                || ensureDelivery.getReturnType() != boolean.class
                || (appInfo != null && appInfo.getType() != ApplicationInfo.class)
                || activityInfo.getType() != ActivityInfo.class
                || getRequestedOrientation.getReturnType() != int.class
                || setRequestedOrientation.getReturnType() != void.class) {
            throw new IllegalStateException("launcher-window-contract-unavailable");
        }
        settings = LauncherAppsConfigParser.parse(context.config());
        i18nRuEnabled = Boolean.TRUE.equals(context.config().get("i18nRuEnabled", Boolean.class));
        enabled = context.config().enabled();
        installOrientationHooks(context);
        HookHandle hook =
                context.hooker()
                        .hook(
                                update,
                                new HookMethod() {
                                    @Override
                                    protected void after(HookParam param) {
                                        if (param.throwable() != null
                                                || stopped
                                                || !enabled
                                                || Boolean.TRUE.equals(inside.get())) return;
                                        try {
                                            apply(param.thiz());
                                        } catch (Exception failure) {
                                            AgentDiagnostics.error(
                                                    ID,
                                                    "window.apply",
                                                    "failed",
                                                    "error_type",
                                                    failure.getClass().getName(),
                                                    "error_message",
                                                    failure.getMessage());
                                            context.reportRetryableFault(
                                                    "window", "window-configuration-failed", null);
                                        }
                                    }
                                });
        if (hook == null || !hook.installed()) {
            if (hook != null) hook.unhook();
            stop();
            throw new IllegalStateException("launcher-window-hook-unavailable");
        }
        hooks.add(hook);
        try {
            addHook(context.hooker().hook(attach, configurationAttachHook(context)));
            addHook(context.hooker().hook(ensureDelivery, configurationDeliveryHook(context)));
        } catch (Exception failure) {
            stop();
            throw failure;
        }
        try {
            replayExistingActivities(loader);
        } catch (Exception failure) {
            stop();
            throw failure;
        }
        AgentDiagnostics.info(
                ID,
                "window.start",
                "hook-installed",
                "contract",
                contract.name,
                "host",
                activityRecord.getName());
    }

    /** Both retained frameworks delegate their two-argument delivery path to this overload. */
    HookMethod configurationDeliveryHook(final AgentContext context) {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                refreshForDelivery(context, param.thiz());
            }
        };
    }

    /** A cold launch snapshots the activity configuration after attaching its process. */
    HookMethod configurationAttachHook(final AgentContext context) {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) {
                if (param.throwable() == null && param.arg(0) != null)
                    refreshForDelivery(context, param.thiz());
            }
        };
    }

    private void refreshForDelivery(AgentContext context, Object activity) {
        if (stopped || !enabled || Boolean.TRUE.equals(inside.get())) return;
        try {
            Object am = lock(service.get(activity));
            synchronized (am) {
                if (stopped || !enabled || !attached(activity)) return;
                apply(activity);
            }
        } catch (Exception failure) {
            AgentDiagnostics.error(
                    ID,
                    "window.delivery",
                    "failed",
                    "error_type",
                    failure.getClass().getName(),
                    "error_message",
                    failure.getMessage());
            context.reportRetryableFault("window", "window-configuration-failed", null);
        }
    }

    private void replayExistingActivities(ClassLoader loader) throws Exception {
        Object owner =
                method(
                                Class.forName("android.os.ServiceManager", false, loader),
                                "getService",
                                String.class)
                        .invoke(null, contract.sdk == 28 ? "activity" : "activity_task");
        if (owner == null) throw new IllegalStateException("launcher-window-service-unavailable");
        Object am = lock(owner);
        amOwner = am;
        synchronized (am) {
            List<Object> existing = existingActivities(owner, contract.sdk, activityRecord);
            int count = 0;
            for (Object activity : existing) {
                if (stopped || !enabled) return;
                if (!attached(activity) || !configurable(application(activity))) continue;
                apply(activity);
                ensure.invoke(activity, 0, false);
                count++;
            }
            AgentDiagnostics.info(ID, "window.replay", "completed", "activities", count);
        }
    }

    // Snapshot before applying: ensureActivityConfiguration may relaunch or remove records.
    static List<Object> existingActivities(Object owner, int sdk, Class<?> record)
            throws Exception {
        LauncherWindowContract.forSdk(sdk);
        List<Object> result = new ArrayList<>();
        if (sdk == 28) {
            Object supervisor = field(owner.getClass(), "mStackSupervisor").get(owner);
            Object displays = field(supervisor.getClass(), "mActivityDisplays").get(supervisor);
            int count = (Integer) method(displays.getClass(), "size").invoke(displays);
            Method valueAt = method(displays.getClass(), "valueAt", int.class);
            for (int index = 0; index < count; index++)
                collectActivities(valueAt.invoke(displays, index), record, result, 0);
        } else {
            collectActivities(
                    field(owner.getClass(), "mRootWindowContainer").get(owner), record, result, 0);
        }
        return result;
    }

    private static void collectActivities(
            Object container, Class<?> record, List<Object> result, int depth) throws Exception {
        if (container == null || depth > 16 || result.size() > 4096)
            throw new IllegalStateException("launcher-window-activity-tree-invalid");
        if (record.isInstance(container)) {
            result.add(container);
            return;
        }
        int count = (Integer) method(container.getClass(), "getChildCount").invoke(container);
        if (count < 0 || count > 4096)
            throw new IllegalStateException("launcher-window-activity-tree-invalid");
        Method childAt = method(container.getClass(), "getChildAt", int.class);
        for (int index = 0; index < count; index++)
            collectActivities(childAt.invoke(container, index), record, result, depth + 1);
    }

    private void installOrientationHooks(final AgentContext context) throws Exception {
        final Constructor<?> constructor = contract.resolveConstructor(activityRecord);
        try {
            addHook(
                    context.hooker()
                            .hook(
                                    constructor,
                                    new HookMethod() {
                                        @Override
                                        protected void before(HookParam param) throws Throwable {
                                            try {
                                                if (stopped || !enabled) return;
                                                ActivityInfo source =
                                                        param.arg(contract.infoArgument);
                                                if (source == null
                                                        || !forceBaseline(source.applicationInfo))
                                                    return;
                                                Object am = lock(param.arg(0));
                                                amOwner = am;
                                                synchronized (am) {
                                                    if (stopped || !enabled) return;
                                                    Object copy =
                                                            landscapeCopy(
                                                                    source,
                                                                    infoCopy,
                                                                    infoOrientation);
                                                    synchronized (orientations) {
                                                        orientations.put(
                                                                param.thiz(),
                                                                new Orientation(
                                                                        source.screenOrientation,
                                                                        copy));
                                                    }
                                                    param.args()[contract.infoArgument + 1] = copy;
                                                }
                                            } catch (Exception failure) {
                                                orientationFailure(context, failure);
                                            }
                                        }

                                        @Override
                                        protected void after(HookParam param) {
                                            if (param.throwable() != null) {
                                                synchronized (orientations) {
                                                    orientations.remove(param.thiz());
                                                }
                                            }
                                        }
                                    }));
            addHook(
                    context.hooker()
                            .hook(
                                    setRequestedOrientation,
                                    new HookMethod() {
                                        @Override
                                        protected void before(HookParam param) throws Throwable {
                                            try {
                                                if (stopped
                                                        || !enabled
                                                        || Boolean.TRUE.equals(inside.get()))
                                                    return;
                                                Object activity = param.thiz();
                                                if (!forceBaseline(application(activity))) return;
                                                Object am = lock(service.get(activity));
                                                amOwner = am;
                                                synchronized (am) {
                                                    if (stopped || !enabled) return;
                                                    Orientation state = orientation(activity);
                                                    state.requested((Integer) param.arg(0));
                                                    param.args()[1] =
                                                            ActivityInfo
                                                                    .SCREEN_ORIENTATION_LANDSCAPE;
                                                }
                                            } catch (Exception failure) {
                                                orientationFailure(context, failure);
                                            }
                                        }
                                    }));
        } catch (Exception failure) {
            stop();
            throw failure;
        }
    }

    private void orientationFailure(AgentContext context, Exception failure) {
        AgentDiagnostics.error(
                ID,
                "window.orientation",
                "failed",
                "error_type",
                failure.getClass().getName(),
                "error_message",
                failure.getMessage());
        context.reportRetryableFault("window-orientation", "window-orientation-failed", null);
    }

    private void addHook(HookHandle handle) {
        if (handle == null || !handle.installed()) {
            if (handle != null) handle.unhook();
            throw new IllegalStateException("launcher-window-hook-unavailable");
        }
        hooks.add(handle);
    }

    private boolean eligible(ApplicationInfo application) {
        return application != null
                && LauncherWindowPolicy.eligible(application.uid, application.flags, false)
                && !isKeyboard(application.packageName)
                && systemContext
                                .getPackageManager()
                                .getLaunchIntentForPackage(application.packageName)
                        != null;
    }

    private String originalIdentity(ApplicationInfo application) {
        if (application == null
                || !LauncherWindowPolicy.originalEligible(
                        application.uid,
                        application.packageName,
                        isKeyboard(application.packageName))) return null;
        return settings.originalIdentity(application.uid / 100000, application.packageName);
    }

    private boolean forceBaseline(ApplicationInfo application) {
        return eligible(application) && originalIdentity(application) == null;
    }

    private boolean configurable(ApplicationInfo application) {
        return eligible(application) || originalIdentity(application) != null;
    }

    private Orientation orientation(Object activity) throws Exception {
        synchronized (orientations) {
            Orientation state = orientations.get(activity);
            if (state == null) {
                state = new Orientation((Integer) getRequestedOrientation.invoke(activity), null);
                orientations.put(activity, state);
            }
            return state;
        }
    }

    private void forceExistingOrientation(Object activity) throws Exception {
        if (!attached(activity)) return;
        Orientation state = orientation(activity);
        int current = (Integer) getRequestedOrientation.invoke(activity);
        if (current == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
            if (state.privateInfo != null) state.applied = true;
            return;
        }
        inside.set(Boolean.TRUE);
        try {
            setRequestedOrientation.invoke(activity, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            state.applied =
                    (Integer) getRequestedOrientation.invoke(activity)
                            == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
            if (!state.applied)
                throw new IllegalStateException("launcher-window-orientation-readback-mismatch");
        } finally {
            inside.remove();
        }
    }

    static Object landscapeCopy(Object source, Constructor<?> constructor, Field orientation)
            throws Exception {
        Object copy = constructor.newInstance(source);
        if (copy == source)
            throw new IllegalStateException("launcher-window-private-info-copy-required");
        orientation.setInt(copy, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        return copy;
    }

    static void restoreInfo(Object currentInfo, Orientation state, Field orientation)
            throws Exception {
        if (state.privateInfo != null
                && currentInfo == state.privateInfo
                && orientation.getInt(state.privateInfo)
                        == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
            orientation.setInt(state.privateInfo, state.manifest);
        }
    }

    static final class Orientation {
        final int manifest;
        final Object privateInfo;
        int latestRequest;
        boolean applied;

        Orientation(int original, Object privateInfo) {
            manifest = original;
            latestRequest = original;
            this.privateInfo = privateInfo;
            applied = privateInfo != null;
        }

        void requested(int request) {
            latestRequest = request;
            applied = true;
        }

        boolean mayRestore(int current) {
            return applied && current == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        }
    }

    private ApplicationInfo application(Object activity) throws IllegalAccessException {
        return contract.sdk == 28
                ? (ApplicationInfo) appInfo.get(activity)
                : ((ActivityInfo) activityInfo.get(activity)).applicationInfo;
    }

    private Object lock(Object owner) throws Exception {
        return configurationLock(owner, contract.sdk);
    }

    static Object configurationLock(Object owner, int sdk) throws Exception {
        LauncherWindowContract.forSdk(sdk);
        Object lock = sdk == 28 ? owner : field(owner.getClass(), "mGlobalLock").get(owner);
        if (lock == null) throw new IllegalStateException("launcher-window-lock-unavailable");
        return lock;
    }

    private boolean attached(Object activity) throws Exception {
        return contract.sdk == 28
                ? windowController.get(activity) != null
                : parent.invoke(activity) != null;
    }

    private void update(Object activity) throws Exception {
        if (contract.sdk == 28) {
            update.invoke(activity);
        } else {
            Object container = parent.invoke(activity);
            if (container != null) {
                Object parentConfig =
                        method(container.getClass(), "getConfiguration").invoke(container);
                update.invoke(activity, parentConfig);
            }
        }
    }

    private void apply(Object activity) throws Exception {
        Object owner = service.get(activity);
        Object am = lock(owner);
        amOwner = am;
        synchronized (am) {
            if (stopped || !enabled) return;
            ApplicationInfo application = application(activity);
            String originalIdentity = originalIdentity(application);
            boolean installed = originalIdentity == null && eligible(application);
            if (!installed && originalIdentity == null) return;
            if (!installed) {
                ActivityInfo target = (ActivityInfo) activityInfo.get(activity);
                if (target == null
                        || !application.packageName.equals(target.packageName)
                        || !LauncherWindowPolicy.originalEligible(
                                application.uid,
                                target.packageName,
                                target.processName,
                                isKeyboard(target.packageName))) return;
            }
            Configuration selected = (Configuration) globalConfiguration.invoke(owner);
            LocaleList selectedLocales = selected == null ? null : selected.getLocales();
            if (installed) forceExistingOrientation(activity);
            Object wm = field(owner.getClass(), "mWindowManager").get(owner);
            Object mapObject = field(wm.getClass(), "mWindowMap").get(wm);
            if (!(mapObject instanceof Map)) {
                throw new IllegalStateException("launcher-window-map-unavailable");
            }
            synchronized (contract.sdk == 28 ? mapObject : am) {
                int id = (Integer) displayId.invoke(activity);
                Object root = field(wm.getClass(), "mRoot").get(wm);
                Object display =
                        method(root.getClass(), "getDisplayContent", int.class).invoke(root, id);
                Object info = method(display.getClass(), "getDisplayInfo").invoke(display);
                int width = field(info.getClass(), "logicalWidth").getInt(info);
                int height = field(info.getClass(), "logicalHeight").getInt(info);
                LauncherAppsConfig currentSettings = settings;
                String identity =
                        installed
                                ? LauncherAppsIdentity.user(
                                        application.uid / 100000, application.packageName)
                                : originalIdentity;
                Rect full = new Rect(0, 0, width, height);
                List<LauncherWindowPolicy.Bounds> docks = new ArrayList<>();
                List<LauncherWindowPolicy.Bounds> statuses = new ArrayList<>();
                for (Object window : ((Map<?, ?>) mapObject).values()) {
                    if (currentSettings.appPreference(identity).displayMode()
                            == LauncherAppsConfig.DisplayMode.FULLSCREEN) break;
                    if ((Integer) method(window.getClass(), "getDisplayId").invoke(window) != id
                            || !(Boolean) method(window.getClass(), "isVisibleLw").invoke(window))
                        continue;
                    Object attrs = method(window.getClass(), "getAttrs").invoke(window);
                    int type = field(attrs.getClass(), "type").getInt(attrs);
                    // QG navigation/status types are present in both retained Free A9/A11 sources.
                    if (type != 2110 && type != 2118) continue;
                    if (type == 2118
                            && currentSettings.appPreference(identity).displayMode()
                                    == LauncherAppsConfig.DisplayMode.LEFT_INSET) continue;
                    Rect frame =
                            new Rect((Rect) method(window.getClass(), "getFrameLw").invoke(window));
                    if (!full.contains(frame) || frame.isEmpty()) {
                        throw new IllegalStateException("launcher-window-bar-frame-invalid");
                    }
                    LauncherWindowPolicy.Bounds bar =
                            new LauncherWindowPolicy.Bounds(
                                    frame.left, frame.top, frame.right, frame.bottom);
                    if (type == 2110) docks.add(bar);
                    else statuses.add(bar);
                }
                int density = currentSettings.effectiveDensityDpi(identity);
                LauncherWindowPolicy.Bounds area =
                        LauncherWindowPolicy.displayArea(
                                new LauncherWindowPolicy.Bounds(0, 0, width, height),
                                docks,
                                statuses,
                                currentSettings.appPreference(identity).displayMode());
                Rect safe = new Rect(area.left, area.top, area.right, area.bottom);
                inside.set(Boolean.TRUE);
                try {
                    Configuration current = (Configuration) override.invoke(activity);
                    Configuration next = new Configuration(current);
                    LocaleChange locale =
                            localeChange(
                                    i18nRuEnabled,
                                    selectedLocales,
                                    current.getLocales(),
                                    localeOverrides.get(activity));
                    next.densityDpi = density;
                    if (installed) next.orientation = Configuration.ORIENTATION_LANDSCAPE;
                    next.screenWidthDp = safe.width() * 160 / density;
                    next.screenHeightDp = safe.height() * 160 / density;
                    next.smallestScreenWidthDp = Math.min(next.screenWidthDp, next.screenHeightDp);
                    if (!next.getLocales().equals(locale.locales)) next.setLocales(locale.locales);
                    Object wc = windowConfiguration.get(next);
                    setBounds.invoke(wc, new Rect(safe));
                    setAppBounds.invoke(wc, new Rect(safe));
                    if (next.equals(current)) {
                        rememberLocale(activity, locale.owner);
                        return;
                    }
                    final boolean first;
                    final Configuration previousApplied;
                    synchronized (original) {
                        first = !original.containsKey(activity);
                        previousApplied = applied.get(activity);
                        if (first) original.put(activity, new Configuration(current));
                        applied.put(activity, new Configuration(next));
                    }
                    Configuration observed;
                    try {
                        applyOverride.invoke(activity, next);
                        observed = (Configuration) configuration.invoke(activity);
                        Rect actual = (Rect) getAppBounds.invoke(windowConfiguration.get(observed));
                        if (observed.densityDpi != density
                                || (installed && observed.orientation != 2)
                                || !locale.locales.equals(
                                        ((Configuration) override.invoke(activity)).getLocales())
                                || !safe.equals(actual)) {
                            throw new IllegalStateException(
                                    "launcher-window-config-readback-mismatch");
                        }
                    } catch (Exception failure) {
                        try {
                            // Still under the same AMS/WM locks: no intervening writer can be
                            // overwritten.
                            applyOverride.invoke(activity, current);
                            synchronized (original) {
                                if (first) original.remove(activity);
                                if (previousApplied == null) applied.remove(activity);
                                else applied.put(activity, previousApplied);
                            }
                        } catch (Exception rollback) {
                            failure.addSuppressed(rollback);
                        }
                        throw failure;
                    }
                    rememberLocale(activity, locale.owner);
                    AgentDiagnostics.info(
                            ID,
                            "window.apply",
                            "applied",
                            "package",
                            application.packageName,
                            "display",
                            id,
                            "bounds",
                            safe.toShortString(),
                            "density",
                            observed.densityDpi,
                            "locale",
                            observed.getLocales().toLanguageTags());
                } finally {
                    inside.remove();
                }
            }
        }
    }

    static final class LocaleOverride {
        final LocaleList original;
        final LocaleList applied;

        LocaleOverride(LocaleList original, LocaleList applied) {
            this.original = original;
            this.applied = applied;
        }
    }

    static final class LocaleChange {
        final LocaleList locales;
        final LocaleOverride owner;

        LocaleChange(LocaleList locales, LocaleOverride owner) {
            this.locales = locales;
            this.owner = owner;
        }
    }

    static LocaleChange localeChange(
            boolean russianEnabled,
            LocaleList system,
            LocaleList current,
            LocaleOverride previous) {
        boolean russian =
                russianEnabled
                        && system != null
                        && !system.isEmpty()
                        && "ru".equals(system.get(0).getLanguage());
        if (!russian) {
            return new LocaleChange(
                    previous != null && current.equals(previous.applied)
                            ? previous.original
                            : current,
                    null);
        }
        if (previous == null && current.equals(system)) return new LocaleChange(current, null);
        LocaleList original =
                previous != null && current.equals(previous.applied) ? previous.original : current;
        return new LocaleChange(system, new LocaleOverride(original, system));
    }

    private void rememberLocale(Object activity, LocaleOverride owner) {
        if (owner == null) localeOverrides.remove(activity);
        else localeOverrides.put(activity, owner);
    }

    private boolean isKeyboard(String packageName) {
        Intent query = new Intent(InputMethod.SERVICE_INTERFACE).setPackage(packageName);
        List<ResolveInfo> services =
                systemContext
                        .getPackageManager()
                        .queryIntentServices(query, PackageManager.GET_META_DATA);
        return services != null && !services.isEmpty();
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        LauncherAppsConfig next =
                config.enabled() ? LauncherAppsConfigParser.parse(config) : settings;
        // Keep restoration and publication atomic with ActivityRecord callbacks on other threads.
        Object owner = amOwner;
        synchronized (owner == null ? this : owner) {
            inside.set(Boolean.TRUE);
            try {
                restoreOwnedState();
            } finally {
                inside.remove();
            }
            settings = next;
            i18nRuEnabled = Boolean.TRUE.equals(config.get("i18nRuEnabled", Boolean.class));
            enabled = config.enabled();
            if (enabled && !stopped) {
                try {
                    replayExistingActivities(activityRecord.getClassLoader());
                } catch (Exception failure) {
                    throw new IllegalStateException(
                            "launcher-window-config-replay-failed", failure);
                }
            }
        }
    }

    @Override
    public void stop() {
        stopped = true;
        Throwable failure = null;
        try {
            AgentCleanup.unhookAllReverse(hooks);
        } catch (Throwable cleanup) {
            failure = cleanup;
        }
        // Callbacks are fenced by stopped, so restore owned state even when native cleanup
        // needs another attempt. Keep failed handles and configuration entries for that retry.
        try {
            restoreOwnedState();
        } catch (Throwable restore) {
            if (failure == null) failure = restore;
            else failure.addSuppressed(restore);
        }
        AgentContractFailures.rethrowIfFatal(failure);
        if (failure != null)
            throw new IllegalStateException("launcher-window-stop-incomplete", failure);
    }

    private void restoreOwnedState() {
        Object am = amOwner;
        if (am == null) return;
        synchronized (am) {
            RuntimeException failure = null;
            synchronized (orientations) {
                java.util.Iterator<Map.Entry<Object, Orientation>> pending =
                        orientations.entrySet().iterator();
                while (pending.hasNext()) {
                    Map.Entry<Object, Orientation> entry = pending.next();
                    Object activity = entry.getKey();
                    Orientation state = entry.getValue();
                    try {
                        restoreInfo(activityInfo.get(activity), state, infoOrientation);
                        if (attached(activity)) {
                            int current = (Integer) getRequestedOrientation.invoke(activity);
                            if (state.mayRestore(current)) {
                                setRequestedOrientation.invoke(activity, state.latestRequest);
                                if ((Integer) getRequestedOrientation.invoke(activity)
                                        != state.latestRequest) {
                                    throw new IllegalStateException(
                                            "launcher-window-orientation-restore-mismatch");
                                }
                            }
                        }
                        pending.remove();
                    } catch (Exception error) {
                        if (failure == null)
                            failure =
                                    new IllegalStateException(
                                            "launcher-window-orientation-restore-failed", error);
                        else failure.addSuppressed(error);
                    }
                }
            }
            synchronized (original) {
                java.util.Iterator<Map.Entry<Object, Configuration>> entries =
                        original.entrySet().iterator();
                while (entries.hasNext()) {
                    Map.Entry<Object, Configuration> entry = entries.next();
                    try {
                        Object activity = entry.getKey();
                        Configuration now =
                                new Configuration((Configuration) override.invoke(activity));
                        Configuration before = entry.getValue();
                        Configuration ours = applied.get(activity);
                        if (now.densityDpi == ours.densityDpi) now.densityDpi = before.densityDpi;
                        if (now.orientation == ours.orientation)
                            now.orientation = before.orientation;
                        if (now.screenWidthDp == ours.screenWidthDp)
                            now.screenWidthDp = before.screenWidthDp;
                        if (now.screenHeightDp == ours.screenHeightDp)
                            now.screenHeightDp = before.screenHeightDp;
                        if (now.smallestScreenWidthDp == ours.smallestScreenWidthDp) {
                            now.smallestScreenWidthDp = before.smallestScreenWidthDp;
                        }
                        LocaleOverride locale = localeOverrides.get(activity);
                        if (locale != null && now.getLocales().equals(locale.applied))
                            now.setLocales(locale.original);
                        Object wc = windowConfiguration.get(now);
                        Object ourWc = windowConfiguration.get(ours);
                        // Ask Android to recompute current geometry instead of restoring an old
                        // display rectangle.
                        if (getBounds.invoke(wc).equals(getBounds.invoke(ourWc))) {
                            setBounds.invoke(wc, new Object[] {null});
                        }
                        Object app = getAppBounds.invoke(wc);
                        if (app != null && app.equals(getAppBounds.invoke(ourWc))) {
                            setAppBounds.invoke(wc, new Object[] {null});
                        }
                        applyOverride.invoke(activity, now);
                        Configuration restored = (Configuration) override.invoke(activity);
                        Object restoredWc = windowConfiguration.get(restored);
                        if (restored.densityDpi != now.densityDpi
                                || restored.orientation != now.orientation
                                || restored.screenWidthDp != now.screenWidthDp
                                || restored.screenHeightDp != now.screenHeightDp
                                || restored.smallestScreenWidthDp != now.smallestScreenWidthDp
                                || !restored.getLocales().equals(now.getLocales())
                                || !java.util.Objects.equals(
                                        getBounds.invoke(restoredWc), getBounds.invoke(wc))
                                || !java.util.Objects.equals(
                                        getAppBounds.invoke(restoredWc), getAppBounds.invoke(wc))) {
                            throw new IllegalStateException(
                                    "launcher-window-restore-readback-mismatch");
                        }
                        update(activity);
                        ensure.invoke(activity, 0, false);
                        applied.remove(activity);
                        localeOverrides.remove(activity);
                        entries.remove();
                    } catch (Exception error) {
                        if (failure == null)
                            failure =
                                    new IllegalStateException(
                                            "launcher-window-restore-failed", error);
                        else failure.addSuppressed(error);
                    }
                }
            }
            if (failure != null) throw failure;
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException missing) {
                // Inherited hidden Android APIs belong to ConfigurationContainer.
            }
        }
        throw new NoSuchFieldException(owner.getName() + "." + name);
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters)
            throws NoSuchMethodException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name, parameters);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException missing) {
                // Require the exact signature; never guess another overload.
            }
        }
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }
}
