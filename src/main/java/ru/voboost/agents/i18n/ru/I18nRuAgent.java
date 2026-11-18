package ru.voboost.agents.i18n.ru;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import android.content.ComponentCallbacks;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;
import android.os.SystemClock;
import android.view.View;
import android.widget.RadioGroup;

import org.json.JSONObject;

import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.i18n.I18nSettingsLocale;
import ru.voboost.ui.SystemLanguage;

/** Process-bound Settings controller or resource-only multimedia executor; root owns delivery. */
public final class I18nRuAgent implements AgentAsync {
    private static final String ID = "i18n-ru";
    private final Object observationFence = new Object();
    private final ArrayList<HookHandle> hooks = new ArrayList<HookHandle>();
    private final Map<Object, I18nRuLanguagePicker> pickers =
            new IdentityHashMap<Object, I18nRuLanguagePicker>();
    private AgentContext context;
    private AgentReadinessCallback readiness;
    private AgentScheduler.Task worker;
    private AgentScheduler.Task probeWorker;
    private volatile long probeEpoch;
    private volatile long currentProbeRevision;
    private AgentScheduler.Task heartbeat;
    private I18nRuAdmission admission;
    private AutoCloseable availability;
    private AutoCloseable settingsLocale;
    private Method updateLocale;
    private Method localePicker;
    private Method activityManagerService;
    private Method readConfiguration;
    private ComponentCallbacks configurationObserver;
    private final AtomicLong configurationRevision = new AtomicLong();
    private final AtomicBoolean observationPending = new AtomicBoolean();
    // One correlating ACTUAL-English witness per observed configuration revision; the agent
    // never manufactures an English Context for this proof.
    private volatile long englishWitnessRevision = Long.MIN_VALUE;
    private volatile long observedRevision;
    private volatile String lastConfiguration = "";
    private Method initLanguage;
    private Method qgLanguage;
    private Method preferences;
    private String languageKey;
    private boolean ownsLanguage;
    private I18nRuSystemUiLocale systemUiLocale;
    private I18nRuSystemUiPm25 systemUiPm25;
    private String rawAdmission;
    private long lifecycle;
    private boolean preservesNativeLanguageSignals;
    private volatile boolean active;
    private volatile boolean stopped;
    private volatile boolean cancelled;
    private final AtomicBoolean terminalReported = new AtomicBoolean();
    private volatile boolean initiallyReady;

    @Override
    public synchronized AgentStartHandle startAsync(
            AgentContext ctx, long generation, AgentReadinessCallback callback) {
        if (ctx == null || callback == null || generation < 0 || context != null)
            throw new IllegalArgumentException("i18n-start-input-invalid");
        context = ctx;
        readiness = callback;
        lifecycle = generation;
        worker =
                ctx.scheduler()
                        .submit(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        prepare();
                                    }
                                });
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                stop();
            }
        };
    }

    @Override
    public boolean acceptsConfigDuringStartup() {
        return true;
    }

    private void prepare() {
        final long requestEpoch = probeEpoch;
        if (stopped || cancelled) return;
        try {
            JSONObject config = new JSONObject(context.config().raw());
            if (config.length() == 0) return; // Wait honestly for root preflight while STARTING.
            if (config.length() == 1
                    && config.opt("resourceProbes") instanceof org.json.JSONArray) {
                beginProbe(
                        I18nRuAdmission.parseBatch(config.getJSONArray("resourceProbes")),
                        requestEpoch);
                return;
            }
            if (config.length() == 1 && config.opt("resourceProbe") instanceof JSONObject) {
                beginProbe(
                        new I18nRuAdmission[] {
                            I18nRuAdmission.parseProbe(config.getJSONObject("resourceProbe"))
                        },
                        requestEpoch);
                return;
            }
            if (config.length() != 1 || !(config.opt("resourceAdmission") instanceof JSONObject))
                throw new IllegalArgumentException("i18n-resource-admission-required");
            JSONObject raw = (JSONObject) config.opt("resourceAdmission");
            I18nRuAdmission preparedAdmission = I18nRuAdmission.parse(raw);
            preparedAdmission.verifyTargetProcess(context.androidContext().getPackageName());
            preparedAdmission.verifyCodeGeneration(AgentEntry.codeGenerationId());
            if (!preparedAdmission.mayPublishRussian())
                throw new IllegalStateException("i18n-resource-owner-incomplete");
            I18nRuResourceProbe.verify(context.androidContext(), preparedAdmission);
            synchronized (observationFence) {
                if (stopped || cancelled || requestEpoch != probeEpoch) return;
                admission = preparedAdmission;
                rawAdmission = raw.toString();
                // A new admission may bind different signed bytes; require a fresh witness.
                englishWitnessRevision = Long.MIN_VALUE;
            }
            if (!preparedAdmission.isSettingOwner()) {
                verifyControllerCapabilities();
                installResourceOwnerServices(requestEpoch);
                registerOwnerLocaleObserver();
                synchronized (observationFence) {
                    if (stopped || cancelled || requestEpoch != probeEpoch) return;
                    active = true;
                }
                // Own resource readiness is not aggregate multimedia admission or locale authority.
                publishReadiness();
                requestOwnerEnglishWitness();
                return;
            }
            final ClassLoader loader = context.targetClassLoader();
            final Class<?> fragment =
                    Class.forName(
                            "com.qinggan.app.setting.module.display.DisplayFragment",
                            false,
                            loader);
            final Class<?> presenter =
                    Class.forName(
                            "com.qinggan.app.setting.module.display.presenter.DisplayPresenter",
                            false,
                            loader);
            Class<?> localeUtils =
                    Class.forName("com.qinggan.app.setting.utils.LocaleUtils", false, loader);
            updateLocale = localeUtils.getDeclaredMethod("updateLanguageFor8155", Locale.class);
            updateLocale.setAccessible(true);
            localePicker =
                    Class.forName("com.android.internal.app.LocalePicker", false, loader)
                            .getDeclaredMethod("updateLocales", LocaleList.class);
            localePicker.setAccessible(true);
            activityManagerService =
                    Class.forName("android.app.ActivityManager", false, loader)
                            .getDeclaredMethod("getService");
            activityManagerService.setAccessible(true);
            readConfiguration =
                    Class.forName("android.app.IActivityManager", false, loader)
                            .getMethod("getConfiguration");
            readConfiguration.setAccessible(true);
            if (readConfiguration.getReturnType() != Configuration.class)
                throw new IllegalStateException("i18n-platform-readback-unsupported");
            initLanguage = presenter.getDeclaredMethod("initLangaugeValues");
            qgLanguage =
                    presenter.getDeclaredMethod(
                            "qGSettingsPutInt", String.class, String.class, Integer.TYPE);
            qgLanguage.setAccessible(true);
            preferences =
                    Class.forName("com.qinggan.app.setting.utils.SPUtils", false, loader)
                            .getDeclaredMethod("getWifiPreferences");
            preferences.setAccessible(true);
            Object key =
                    Class.forName("com.qinggan.provider.SettingsConst$System", false, loader)
                            .getField("SYSTEM_LANGUAGE_SETTING")
                            .get(null);
            if (!(key instanceof String))
                throw new IllegalStateException("i18n-native-language-key-missing");
            languageKey = (String) key;
            Method initListener = fragment.getDeclaredMethod("initListener");
            Method destroyView = fragment.getDeclaredMethod("onDestroyView");
            Class<?> settingApp =
                    Class.forName("com.qinggan.app.setting.componement.SettingApp", false, loader);
            preservesNativeLanguageSignals = hasNativeMultiSignalContract(settingApp);
            Method signal = settingApp.getDeclaredMethod("sendLanguageSignal", String.class);
            if (!context.scheduler()
                    .runOnMainThread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    if (stopped || requestEpoch != probeEpoch) return;
                                    try {
                                        install(initListener, destroyView, signal, requestEpoch);
                                    } catch (Throwable failure) {
                                        failForEpoch(
                                                "i18n-controller-install-failed",
                                                failure,
                                                requestEpoch);
                                    }
                                }
                            })) throw new IllegalStateException("i18n-main-dispatch-rejected");
        } catch (Throwable failure) {
            failForEpoch("i18n-resources-not-admitted", failure, requestEpoch);
        }
    }

    private void beginProbe(final I18nRuAdmission[] requests, final long epoch) throws Exception {
        for (I18nRuAdmission request : requests) {
            request.verifyCodeGeneration(AgentEntry.codeGenerationId());
            if (!request.complete) throw new IllegalStateException("i18n-probe-incomplete-owner");
        }
        probeWorker =
                context.scheduler()
                        .retry(
                                new AgentScheduler.RetryPolicy(Integer.MAX_VALUE, 1000L),
                                new AgentScheduler.RetryStep() {
                                    @Override
                                    public AgentScheduler.Decision step() throws Throwable {
                                        if (stopped
                                                || cancelled
                                                || probeEpoch != epoch
                                                || (requests[0].isCurrent()
                                                        && currentProbeRevision
                                                                != requests[0].probeRevision))
                                            return AgentScheduler.Decision.STOP;
                                        final boolean preflight =
                                                "preflight".equals(requests[0].phase);
                                        final I18nRuResourceProbe.Result[] results;
                                        final JSONObject readback;
                                        long observedAtBootMs = 0;
                                        if (preflight) {
                                            readback = new JSONObject();
                                            results =
                                                    I18nRuResourceProbe.batch(
                                                            requests,
                                                            new I18nRuResourceProbe.BatchAccess() {
                                                                public void validate(
                                                                        I18nRuAdmission request)
                                                                        throws Exception {
                                                                    request.verifyTargetProcess(
                                                                            context.androidContext()
                                                                                    .getPackageName());
                                                                    request.verifyCodeGeneration(
                                                                            AgentEntry
                                                                                    .codeGenerationId());
                                                                    I18nRuResourceProbe
                                                                            .validatePreflight(
                                                                                    context
                                                                                            .androidContext(),
                                                                                    request);
                                                                }

                                                                public int probe(
                                                                        I18nRuAdmission request)
                                                                        throws Exception {
                                                                    try {
                                                                        verifyControllerCapabilities();
                                                                    } catch (
                                                                            ReflectiveOperationException
                                                                                    mismatch) {
                                                                        throw new I18nRuResourceProbe
                                                                                .Incompatible(
                                                                                0, mismatch);
                                                                    } catch (
                                                                            IllegalStateException
                                                                                    mismatch) {
                                                                        throw new I18nRuResourceProbe
                                                                                .Incompatible(
                                                                                0, mismatch);
                                                                    }
                                                                    I18nRuResourceProbe
                                                                            .verifyComplement(
                                                                                    context
                                                                                            .androidContext(),
                                                                                    request,
                                                                                    requests);
                                                                    return I18nRuResourceProbe
                                                                            .preflight(
                                                                                    context
                                                                                            .androidContext(),
                                                                                    request);
                                                                }
                                                            });
                                        } else {
                                            if (requests.length != 1)
                                                throw new IllegalStateException(
                                                        "i18n-readback-batch-unsupported");
                                            if (requests[0].isCurrent()) {
                                                try {
                                                    if ("current-en".equals(requests[0].phase)) {
                                                        readback =
                                                                I18nRuResourceProbe
                                                                        .verifyActualEnglish(
                                                                                context
                                                                                        .androidContext(),
                                                                                requests[0]);
                                                    } else if ("current-zh"
                                                            .equals(requests[0].phase)) {
                                                        readback =
                                                                I18nRuResourceProbe.currentChinese(
                                                                        context.androidContext(),
                                                                        requests[0]);
                                                    } else {
                                                        readback =
                                                                I18nRuResourceProbe.currentReadback(
                                                                        context.androidContext(),
                                                                        requests[0]);
                                                    }
                                                    observedAtBootMs =
                                                            android.os.SystemClock
                                                                    .elapsedRealtime();
                                                    if (observedAtBootMs <= 0)
                                                        return AgentScheduler.Decision.RETRY;
                                                } catch (Exception unavailable) {
                                                    // A diagnostic observation cannot stop the
                                                    // active agent.
                                                    return AgentScheduler.Decision.RETRY;
                                                }
                                            } else {
                                                verifyControllerCapabilities();
                                                readback =
                                                        I18nRuResourceProbe.readback(
                                                                context.androidContext(),
                                                                requests[0]);
                                            }
                                            results =
                                                    new I18nRuResourceProbe.Result[] {
                                                        new I18nRuResourceProbe.Result(
                                                                requests[0],
                                                                "current-zh"
                                                                                .equals(
                                                                                        requests[0]
                                                                                                .phase)
                                                                        ? readback.getJSONObject(
                                                                                        "values")
                                                                                .length()
                                                                        : readback.length(),
                                                                true)
                                                    };
                                        }
                                        boolean sent = true;
                                        synchronized (observationFence) {
                                            if (stopped
                                                    || cancelled
                                                    || probeEpoch != epoch
                                                    || (requests[0].isCurrent()
                                                            && currentProbeRevision
                                                                    != requests[0].probeRevision))
                                                return AgentScheduler.Decision.STOP;
                                            final String generation = AgentEntry.codeGenerationId();
                                            final long document =
                                                    AgentEntry.codeDocumentGeneration();
                                            for (I18nRuResourceProbe.Result result : results) {
                                                JSONObject event =
                                                        probeEvent(
                                                                result.request,
                                                                result.checked,
                                                                readback,
                                                                generation,
                                                                document,
                                                                result.compatible);
                                                if (result.request.isCurrent()) {
                                                    stampCurrent(
                                                            result.request,
                                                            event,
                                                            observedAtBootMs);
                                                }
                                                sent &=
                                                        AgentEvents.emit(
                                                                        ID,
                                                                        "resource-probe",
                                                                        event.toString())
                                                                >= 0;
                                            }
                                        }
                                        // Fault callbacks can acquire the runtime-controller
                                        // monitor; never hold
                                        // observationFence across them (config delivery holds
                                        // controller first).
                                        if (stopped || cancelled || probeEpoch != epoch)
                                            return AgentScheduler.Decision.STOP;
                                        if (!sent) {
                                            if (!requests[0].isCurrent())
                                                context.reportRetryableFault(
                                                        "resource-probe",
                                                        "probe-send-pending",
                                                        new JSONObject());
                                            return AgentScheduler.Decision.RETRY;
                                        }
                                        if (!requests[0].isCurrent())
                                            context.clearFault("resource-probe");
                                        return AgentScheduler.Decision.STOP;
                                    }
                                },
                                new AgentScheduler.TaskRegistration() {
                                    @Override
                                    public void registered(AgentScheduler.Task task) {
                                        probeWorker = task;
                                        if (stopped || probeEpoch != epoch) task.cancel();
                                    }
                                },
                                new AgentScheduler.RetryCompletion() {
                                    @Override
                                    public void completed(
                                            AgentScheduler.Task task,
                                            AgentScheduler.CompletionReason reason) {
                                        if (reason == AgentScheduler.CompletionReason.FAILED
                                                && !requests[0].isCurrent()
                                                && !stopped
                                                && probeEpoch == epoch)
                                            failForEpoch(
                                                    "i18n-resource-probe-failed",
                                                    new IllegalStateException(
                                                            "capability-probe-failed"),
                                                    epoch);
                                    }
                                });
    }

    static JSONObject probeEvent(
            I18nRuAdmission request,
            int checked,
            JSONObject observed,
            String generation,
            long document)
            throws Exception {
        return probeEvent(request, checked, observed, generation, document, true);
    }

    static JSONObject probeEvent(
            I18nRuAdmission request,
            int checked,
            JSONObject observed,
            String generation,
            long document,
            boolean compatible)
            throws Exception {
        request.verifyCodeGeneration(generation);
        if (document < 0 || checked < 0 || compatible && checked == 0 || observed == null)
            throw new IllegalArgumentException("i18n-probe-event-invalid");
        boolean preflight = "preflight".equals(request.phase);
        JSONObject reference = null;
        if ("current-zh".equals(request.phase)) {
            if (observed.length() != 2)
                throw new IllegalArgumentException("i18n-chinese-event-shape");
            reference = observed.getJSONObject("reference");
            observed = observed.getJSONObject("values");
            if (reference.length() != observed.length())
                throw new IllegalArgumentException("i18n-chinese-event-mismatch");
            for (java.util.Iterator<String> keys = reference.keys(); keys.hasNext(); ) {
                String key = keys.next();
                if (!reference.getString(key).equals(observed.optString(key, null)))
                    throw new IllegalArgumentException("i18n-chinese-event-mismatch");
            }
        }

        if ((!compatible && !preflight)
                || (preflight && observed.length() != 0)
                || (!preflight && checked != observed.length()))
            throw new IllegalArgumentException("i18n-probe-event-phase-invalid");
        JSONObject event =
                new JSONObject()
                        .put("schema", 1)
                        .put("generation", generation)
                        .put("documentGeneration", document)
                        .put("probeRevision", request.probeRevision)
                        .put("profile", request.profile)
                        .put("targetPackage", request.targetPackage)
                        .put("phase", request.phase)
                        .put("checkedResourceCount", checked)
                        .put(
                                "contextKinds",
                                new org.json.JSONArray()
                                        .put(
                                                preflight
                                                        ? "en"
                                                        : request.isCurrent()
                                                                ? request.phase
                                                                : "ru"))
                        .put(
                                "outcome",
                                preflight
                                        ? (compatible ? "compatible" : "incompatible")
                                        : "applied")
                        .put("observedReadback", observed);
        if (reference != null) event.put("referenceReadback", reference);
        return event;
    }

    static void stampCurrent(I18nRuAdmission request, JSONObject event, long observedAtBootMs)
            throws Exception {
        if (request == null || !request.isCurrent() || event == null || observedAtBootMs <= 0)
            throw new IllegalArgumentException("i18n-current-clock-invalid");
        event.put("observedAtBootMs", observedAtBootMs);
    }

    private static void verifyLauncherCapabilities(ClassLoader loader) throws Exception {
        for (String name :
                new String[] {
                    "com.qinggan.app.launcher.activity.MainActivity",
                    "com.qinggan.secondlauncher.activity.SecondMainActivity"
                }) {
            Class<?> activity = Class.forName(name, false, loader);
            if (!android.app.Activity.class.isAssignableFrom(activity)
                    || activity.getMethod("onLocaleChanged").getReturnType() != Void.TYPE
                    || activity.getMethod("onConfigurationChanged", Configuration.class)
                                    .getReturnType()
                            != Void.TYPE)
                throw new IllegalStateException("i18n-launcher-locale-capability-unsupported");
        }
    }

    interface OwnerClasses {
        Class<?> type(String name) throws ClassNotFoundException;
    }

    private static void instanceVoid(Method method) {
        if (method.getReturnType() != Void.TYPE
                || java.lang.reflect.Modifier.isStatic(method.getModifiers())
                || !java.lang.reflect.Modifier.isPublic(method.getModifiers()))
            throw new IllegalStateException("i18n-vehicle-refresh-signature");
    }

    static void verifyVehicleSettingCapabilities(OwnerClasses classes) throws Exception {
        String owner = "com.qinggan.app.vehiclesetting.";
        Class<?> activity = classes.type(owner + "CarSettingActivity");
        if (!android.app.Activity.class.isAssignableFrom(activity))
            throw new IllegalStateException("i18n-vehicle-activity");
        instanceVoid(activity.getDeclaredMethod("onConfigurationChanged", Configuration.class));
        Field selected = activity.getDeclaredField("preCheckedId");
        if (java.lang.reflect.Modifier.isStatic(selected.getModifiers())
                || selected.getType() != Integer.TYPE && selected.getType() != Float.TYPE)
            throw new IllegalStateException("i18n-vehicle-fragment-routing");
        Class<?> fragment = classes.type("androidx.fragment.app.Fragment");
        Class<?> manager = classes.type("androidx.fragment.app.FragmentManager");
        Class<?> navigation = classes.type(owner + "utils.NoNavHostFragment");
        Field navigationField = activity.getDeclaredField("navHostFragment");
        Field bindingField = activity.getDeclaredField("carSettingBinding");
        Method childManager = navigation.getMethod("getChildFragmentManager");
        Method fragments = manager.getMethod("getFragments");
        if (!fragment.isAssignableFrom(navigation)
                || java.lang.reflect.Modifier.isStatic(navigationField.getModifiers())
                || java.lang.reflect.Modifier.isStatic(bindingField.getModifiers())
                || java.lang.reflect.Modifier.isStatic(childManager.getModifiers())
                || java.lang.reflect.Modifier.isStatic(fragments.getModifiers())
                || navigationField.getType() != navigation
                || bindingField.getType()
                        != classes.type(owner + "databinding.ActivityCarSettingBinding")
                || childManager.getReturnType() != manager
                || fragments.getReturnType() != java.util.List.class)
            throw new IllegalStateException("i18n-vehicle-active-fragment-capability");
        for (String name :
                new String[] {
                    "charge.ChargeFragment",
                    "quicksettings.QuickSettingsFragment",
                    "light.LightFragment",
                    "doorwindow.DoorAndWindowFragment",
                    "drivepreference.DrivePreferenceFragment",
                    "driveassistance.DriveAssistanceFragment",
                    "safetymaintenance.SafetyMaintenanceFragment",
                    "health.VehicleHealthFragment"
                }) {
            Class<?> child = classes.type(owner + "fragments." + name);
            if (!fragment.isAssignableFrom(child))
                throw new IllegalStateException("i18n-vehicle-fragment-type");
            instanceVoid(child.getMethod("onLanguageChange"));
        }
        if (selected.getType() == Float.TYPE) {
            Class<?> energy = classes.type(owner + "fragments.energy.EnergyFragment");
            if (!fragment.isAssignableFrom(energy))
                throw new IllegalStateException("i18n-vehicle-energy-type");
            instanceVoid(energy.getMethod("onLanguageChange"));
        }
        Class<?> dialog = classes.type("com.qinggan.scene.powerhold.dialog.PowerHoldDialog");
        if (!android.content.ComponentCallbacks.class.isAssignableFrom(dialog))
            throw new IllegalStateException("i18n-vehicle-dialog-type");
        instanceVoid(dialog.getMethod("onConfigurationChanged", Configuration.class));
        Class<?> duration = classes.type("com.qinggan.scene.powerhold.widget.DurationPickView");
        if (!View.class.isAssignableFrom(duration))
            throw new IllegalStateException("i18n-vehicle-duration-type");
        instanceVoid(duration.getMethod("updateUI"));
    }

    private void verifyControllerCapabilities() throws Exception {
        verifyOwnerCapabilities(
                context.androidContext().getPackageName(), context.targetClassLoader());
    }

    static boolean requiresSystemUiServices(String owner) {
        return "com.qinggan.systemui".equals(owner);
    }

    private void installResourceOwnerServices(final long requestEpoch) {
        if (!requiresSystemUiServices(context.androidContext().getPackageName())) return;
        context.scheduler()
                .runOnMainThreadAndWait(
                        new Runnable() {
                            @Override
                            public void run() {
                                synchronized (observationFence) {
                                    if (stopped || cancelled || requestEpoch != probeEpoch) return;
                                    try {
                                        if (systemUiLocale == null) {
                                            systemUiLocale = I18nRuSystemUiLocale.prepare(context);
                                            systemUiLocale.start();
                                        }
                                        if (systemUiPm25 == null) {
                                            systemUiPm25 = I18nRuSystemUiPm25.prepare(context);
                                            systemUiPm25.start();
                                        }
                                    } catch (Exception failure) {
                                        // A PM25 failure must not strand the started locale helper.
                                        if (systemUiLocale != null) {
                                            try {
                                                systemUiLocale.close();
                                            } catch (RuntimeException cleanup) {
                                                failure.addSuppressed(cleanup);
                                            }
                                            systemUiLocale = null;
                                        }
                                        throw new IllegalStateException(
                                                "i18n-systemui-owner-services-failed", failure);
                                    }
                                }
                            }
                        });
    }

    static void verifyOwnerCapabilities(String owner, ClassLoader loader) throws Exception {
        if ("com.qinggan.app.launcher".equals(owner)) {
            verifyLauncherCapabilities(loader);
            return;
        }
        if ("com.qinggan.app.vehiclesetting".equals(owner)) {
            final ClassLoader targetLoader = loader;
            verifyVehicleSettingCapabilities(
                    new OwnerClasses() {
                        @Override
                        public Class<?> type(String name) throws ClassNotFoundException {
                            return Class.forName(name, false, targetLoader);
                        }
                    });
            return;
        }
        if ("com.qinggan.app.settingnewwork".equals(owner)
                || "com.qinggan.systemui".equals(owner)
                || "com.qinggan.bluetoothphone".equals(owner)
                || "com.qinggan.media".equals(owner)) {
            final ClassLoader targetLoader = loader;
            I18nRuOwnerCapabilities.verify(
                    owner,
                    new OwnerClasses() {
                        @Override
                        public Class<?> type(String name) throws ClassNotFoundException {
                            return Class.forName(name, false, targetLoader);
                        }
                    });
            return;
        }
        if (!"com.qinggan.app.setting".equals(owner))
            throw new IllegalStateException("i18n-controller-owner-unsupported");
        Class<?> locales =
                Class.forName("com.qinggan.app.setting.utils.LocaleUtils", false, loader);
        Method update = locales.getDeclaredMethod("updateLanguageFor8155", Locale.class);
        if (!java.lang.reflect.Modifier.isStatic(update.getModifiers())
                || update.getReturnType() != Void.TYPE)
            throw new IllegalStateException("i18n-native-locale-controller-unsupported");
        Class<?> presenter =
                Class.forName(
                        "com.qinggan.app.setting.module.display.presenter.DisplayPresenter",
                        false,
                        loader);
        if (presenter.getDeclaredMethod("initLangaugeValues").getReturnType() != Void.TYPE)
            throw new IllegalStateException("i18n-native-presenter-unsupported");
        presenter.getDeclaredMethod("qGSettingsPutInt", String.class, String.class, Integer.TYPE);
        Class<?> fragment =
                Class.forName(
                        "com.qinggan.app.setting.module.display.DisplayFragment", false, loader);
        fragment.getDeclaredMethod("initListener");
        fragment.getDeclaredMethod("onDestroyView");
        Class<?> signalOwner =
                Class.forName("com.qinggan.app.setting.componement.SettingApp", false, loader);
        hasNativeMultiSignalContract(signalOwner);
        if (signalOwner.getDeclaredMethod("sendLanguageSignal", String.class).getReturnType()
                != Void.TYPE)
            throw new IllegalStateException("i18n-native-language-signal-return-unsupported");
        Class.forName("com.android.internal.app.LocalePicker", false, loader)
                .getDeclaredMethod("updateLocales", LocaleList.class);
        Class.forName("android.app.ActivityManager", false, loader).getDeclaredMethod("getService");
        if (Class.forName("android.app.IActivityManager", false, loader)
                        .getMethod("getConfiguration")
                        .getReturnType()
                != Configuration.class)
            throw new IllegalStateException("i18n-platform-readback-unsupported");
    }

    private void install(Method initListener, Method destroyView, Method signal, long requestEpoch)
            throws Exception {
        availability =
                SystemLanguage.registerAvailability(
                        admission.generation,
                        new SystemLanguage.Availability() {
                            @Override
                            public boolean supports(String language) {
                                return active && !stopped && "ru".equals(language);
                            }
                        });
        settingsLocale =
                I18nSettingsLocale.register(
                        context,
                        "ru",
                        new I18nSettingsLocale.RussianPresenter() {
                            public void before(Object presenter) throws Exception {
                                if (!active || stopped) return;
                                persistEnglishProjection(presenter);
                                Object fragment = field(presenter, "iDisplayView");
                                mount(fragment);
                                I18nRuLanguagePicker picker = pickers.get(fragment);
                                if (picker != null) picker.selectObservedRussian();
                            }

                            public void after(Object presenter) throws Exception {
                                if (!active || stopped) return;
                                try {
                                    mount(field(presenter, "iDisplayView"));
                                } catch (Throwable failure) {
                                    fail("i18n-picker-bind-failed", failure);
                                }
                            }
                        });
        own(
                context.hooker()
                        .hook(
                                initListener,
                                new HookMethod() {
                                    @Override
                                    protected void after(HookParam param) {
                                        if (!active || stopped) return;
                                        try {
                                            mount(param.thiz());
                                        } catch (Throwable failure) {
                                            fail("i18n-picker-bind-failed", failure);
                                        }
                                    }
                                }));
        own(
                context.hooker()
                        .hook(
                                destroyView,
                                new HookMethod() {
                                    @Override
                                    protected void after(HookParam param) {
                                        I18nRuLanguagePicker picker = pickers.remove(param.thiz());
                                        if (picker != null) picker.closeDestroyedView();
                                    }
                                }));
        configurationObserver =
                new ComponentCallbacks() {
                    @Override
                    public void onConfigurationChanged(Configuration value) {
                        String tags = value.getLocales().toLanguageTags();
                        if (tags.equals(lastConfiguration)) return;
                        lastConfiguration = tags;
                        requestObservation();
                    }

                    @Override
                    public void onLowMemory() {}
                };
        context.androidContext().registerComponentCallbacks(configurationObserver);
        synchronized (observationFence) {
            if (stopped || cancelled || requestEpoch != probeEpoch)
                throw new IllegalStateException("i18n-start-cancelled");
            active = true;
            ownsLanguage = true;
        }
        requestObservation();
        heartbeat =
                context.scheduler()
                        .retry(
                                new AgentScheduler.RetryPolicy(Integer.MAX_VALUE, 5000L),
                                new AgentScheduler.RetryStep() {
                                    @Override
                                    public AgentScheduler.Decision step() {
                                        if (stopped || !active) return AgentScheduler.Decision.STOP;
                                        requestObservation();
                                        return AgentScheduler.Decision.RETRY;
                                    }
                                },
                                new AgentScheduler.TaskRegistration() {
                                    @Override
                                    public void registered(AgentScheduler.Task task) {
                                        heartbeat = task;
                                        if (stopped) task.cancel();
                                    }
                                });
        AgentDiagnostics.info(
                ID, "controller.ready", "resources-verified", "generation", lifecycle);
        publishReadiness();
    }

    private void publishReadiness() {
        // The runtime controller may hold its monitor while waiting for main cleanup.
        // Lifecycle publication must never make the main thread wait for that monitor.
        context.scheduler()
                .submit(
                        new Runnable() {
                            @Override
                            public void run() {
                                if (stopped || cancelled || !active) return;
                                readiness.ready(new JSONObject());
                                initiallyReady = true;
                            }
                        });
    }

    /** A11 owns multiple signal destinations. Never rewrite its whole locale argument. */
    static boolean hasNativeMultiSignalContract(Class<?> settingApp)
            throws ReflectiveOperationException {
        java.lang.reflect.Field map = null;
        Method support = null;
        try {
            map = settingApp.getDeclaredField("languageSignalMap");
        } catch (NoSuchFieldException absent) {
        }
        try {
            support = settingApp.getDeclaredMethod("supportAPALanguageSignal");
        } catch (NoSuchMethodException absent) {
        }
        if (map == null && support == null) return false;
        if (map == null
                || support == null
                || !java.util.Map.class.isAssignableFrom(map.getType())
                || support.getReturnType() != Boolean.TYPE
                || java.lang.reflect.Modifier.isStatic(map.getModifiers())
                || java.lang.reflect.Modifier.isStatic(support.getModifiers()))
            throw new IllegalStateException("i18n-native-language-signal-contract-unsupported");
        return true;
    }

    /** LSPlant normalized args reserve index zero for the receiver, including static calls. */
    private HookMethod languageSignalHook() {
        return new HookMethod() {
            @Override
            protected void before(HookParam param) {
                // A9 keeps its legacy HUM projection; A11 retains OEM multi-signal values.
                if (active
                        && !stopped
                        && !preservesNativeLanguageSignals
                        && "ru".equals(param.arg(0))) param.args()[1] = "en";
            }
        };
    }

    private void mount(Object fragment) throws Exception {
        if (fragment == null || pickers.containsKey(fragment)) return;
        Object root = field(fragment, "rootView");
        if (!(root instanceof View)) throw new IllegalStateException("i18n-oem-root-missing");
        View actualRoot = (View) root;
        int groupId =
                actualRoot
                        .getResources()
                        .getIdentifier(
                                "display_language_radio_group",
                                "id",
                                context.androidContext().getPackageName());
        View candidate = groupId == 0 ? null : actualRoot.findViewById(groupId);
        if (!(candidate instanceof RadioGroup))
            throw new IllegalStateException("i18n-language-group-missing");
        RadioGroup nativeGroup = (RadioGroup) candidate;
        // The presenter may initialize before its view's OEM listener is installed.
        if (field(nativeGroup, "onCheckedChangeListener") == null) return;
        if (nativeGroup.getCheckedRadioButtonId() == View.NO_ID
                && !"ru".equals(Locale.getDefault().getLanguage())) return;
        final Object nativePresenter = field(fragment, "displayPresenter");
        I18nRuLanguagePicker picker =
                I18nRuLanguagePicker.attach(
                        actualRoot,
                        new I18nRuLanguagePicker.Controller() {
                            @Override
                            public boolean resourcesReady() {
                                return active
                                        && !stopped
                                        && admission != null
                                        && admission.mayPublishRussian();
                            }

                            @Override
                            public boolean requestEnglishFromRussian() {
                                if (!resourcesReady()) return false;
                                try {
                                    if (!I18nRuLocaleController.leaveRussian(englishController()))
                                        return false;
                                    requestObservation();
                                    return true;
                                } catch (Throwable failure) {
                                    fail("i18n-locale-request-failed", failure);
                                    return true;
                                }
                            }

                            @Override
                            public void requestRussian() {
                                if (!resourcesReady()) return;
                                try {
                                    persistEnglishProjection(nativePresenter);
                                    updateLocale.invoke(null, new Locale("ru", "RU"));
                                } catch (Throwable failure) {
                                    fail("i18n-locale-request-failed", failure);
                                }
                            }
                        });
        pickers.put(fragment, picker);
        if ("ru".equals(Locale.getDefault().getLanguage())) picker.selectObservedRussian();
    }

    private Locale platformLocale() throws Exception {
        Object service = activityManagerService.invoke(null);
        if (service == null) throw new IllegalStateException("i18n-platform-service-unavailable");
        Object value = readConfiguration.invoke(service);
        if (!(value instanceof Configuration) || ((Configuration) value).getLocales().isEmpty())
            throw new IllegalStateException("i18n-platform-locale-unavailable");
        return ((Configuration) value).getLocales().get(0);
    }

    private I18nRuLocaleController.Platform englishController() {
        return new I18nRuLocaleController.Platform() {
            @Override
            public String language() throws Exception {
                return platformLanguage();
            }

            @Override
            public void selectEnglish() throws Exception {
                if (updateLocale == null)
                    throw new IllegalStateException("i18n-english-controller-unavailable");
                updateLocale.invoke(null, Locale.ENGLISH);
            }
        };
    }

    private String platformLanguage() throws Exception {
        return platformLocale().getLanguage();
    }

    /**
     * Locale observer for resource-only owners: no platform setter exists in their process, but
     * the system still delivers configuration changes and the ACTUAL-English witness must follow
     * them. The Settings controller registers the same callbacks in {@link #install}.
     */
    private void registerOwnerLocaleObserver() {
        configurationObserver =
                new ComponentCallbacks() {
                    @Override
                    public void onConfigurationChanged(Configuration value) {
                        String tags = value.getLocales().toLanguageTags();
                        if (tags.equals(lastConfiguration)) return;
                        lastConfiguration = tags;
                        configurationRevision.incrementAndGet();
                        requestOwnerEnglishWitness();
                    }

                    @Override
                    public void onLowMemory() {}
                };
        context.androidContext().registerComponentCallbacks(configurationObserver);
    }

    /** Actual-owner English proof; non-English or not-yet-admitted states simply skip it. */
    private void requestOwnerEnglishWitness() {
        if (!active || stopped) return;
        context.scheduler()
                .submit(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    synchronized (observationFence) {
                                        if (active && !stopped) emitActualEnglishWitness();
                                    }
                                } catch (Throwable proof) {
                                    // The witness is pending, never an invented language state.
                                    context.reportRetryableFault(
                                            "actual-english",
                                            "owner-witness-pending",
                                            new JSONObject());
                                }
                            }
                        });
    }

    private void emitActualEnglishWitness() throws Exception {
        final I18nRuAdmission current = admission;
        if (current == null || !current.mayPublishRussian()) return;
        // ACTUAL owner resources decide; this is not a manufactured English Context.
        Locale actual =
                context.androidContext().getResources().getConfiguration().getLocales().get(0);
        if (actual == null || !"en".equals(actual.getLanguage())) return;
        long revision = configurationRevision.get();
        if (englishWitnessRevision == revision) return;
        JSONObject witness =
                I18nRuResourceProbe.verifyActualEnglish(context.androidContext(), current);
        String generation = AgentEntry.codeGenerationId();
        long document = AgentEntry.codeDocumentGeneration();
        JSONObject event = actualEnglishEvent(current, witness, generation, document);
        if (AgentEvents.emit(ID, "actual-english", event.toString()) < 0)
            throw new IllegalStateException("i18n-english-witness-send-failed");
        englishWitnessRevision = revision;
    }

    static JSONObject actualEnglishEvent(
            I18nRuAdmission request, JSONObject observed, String generation, long document)
            throws Exception {
        if (!request.mayPublishRussian())
            throw new IllegalStateException("i18n-english-witness-admission-incomplete");
        request.verifyCodeGeneration(generation);
        if (document < 0 || observed == null || observed.length() == 0)
            throw new IllegalArgumentException("i18n-english-witness-event-invalid");
        return new JSONObject()
                .put("schema", 1)
                .put("generation", generation)
                .put("documentGeneration", document)
                .put("profile", request.profile)
                .put("targetPackage", request.targetPackage)
                .put("locale", "en")
                .put("observedReadback", observed);
    }

    private void requestObservation() {
        if (!active || stopped) return;
        configurationRevision.incrementAndGet();
        scheduleObservation();
    }

    private void scheduleObservation() {
        if (!active || stopped || !observationPending.compareAndSet(false, true)) return;
        context.scheduler()
                .submit(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    for (int attempt = 0;
                                            attempt < 4 && active && !stopped;
                                            attempt++) {
                                        long revision = configurationRevision.get();
                                        if (stopped || !active) return;
                                        emitPlatformObservation(false);
                                        observedRevision = revision;
                                        context.clearFault("locale-observation");
                                        if (configurationRevision.get() == revision) return;
                                    }
                                } catch (Throwable failure) {
                                    // A lost observation is pending, never an invented language
                                    // application.
                                    observedRevision = configurationRevision.get();
                                    context.reportRetryableFault(
                                            "locale-observation",
                                            "platform-observation-unavailable",
                                            new JSONObject());
                                    AgentDiagnostics.error(
                                            ID,
                                            "locale.observation",
                                            "unavailable",
                                            "exception",
                                            AgentDiagnostics.failureClass(failure));
                                } finally {
                                    observationPending.set(false);
                                    if (active
                                            && !stopped
                                            && configurationRevision.get() != observedRevision)
                                        scheduleObservation();
                                }
                            }
                        });
    }

    private void emitPlatformObservation(boolean retiring) throws Exception {
        final JSONObject observation;
        final boolean attachWitness;
        synchronized (observationFence) {
            if (!retiring && (stopped || !active)) return;
            String language = platformLanguage();
            if (!"en".equals(language) && !"zh".equals(language) && !"ru".equals(language))
                throw new IllegalStateException("i18n-platform-locale-unsupported");
            if (retiring && "ru".equals(language))
                throw new IllegalStateException("i18n-retirement-russian-not-cleared");
            String generation = AgentEntry.codeGenerationId();
            long document = AgentEntry.codeDocumentGeneration();
            if (generation == null || !generation.matches("[0-9a-f]{64}") || document < 0)
                throw new IllegalStateException("i18n-observation-binding-unavailable");
            // Binder EN alone is not owner admission; attach the actual-resources witness.
            attachWitness = !retiring && "en".equals(language) && ownsLanguage;
            observation = new JSONObject();
            observation.put("schema", 1);
            observation.put("generation", generation);
            observation.put("documentGeneration", document);
            observation.put("locale", language);
            observation.put("observedAtBootMs", SystemClock.elapsedRealtime());
        }
        // A blocked status pipe must never stall fence users (epoch bumps behind it).
        if (AgentEvents.emit(ID, "global-locale", observation.toString()) < 0)
            throw new IllegalStateException("i18n-observation-send-failed");
        if (attachWitness) emitActualEnglishWitness();
    }

    private void persistEnglishProjection(Object presenter) throws Exception {
        qgLanguage.invoke(presenter, languageKey, "System", 1);
        Object value = preferences.invoke(null);
        if (!(value instanceof SharedPreferences))
            throw new IllegalStateException("i18n-native-preferences-unavailable");
        ((SharedPreferences) value).edit().putInt(languageKey, 1).apply();
    }

    private void own(HookHandle handle) {
        if (handle == null || !handle.installed())
            throw new IllegalStateException("i18n-hook-not-installed");
        hooks.add(handle);
    }

    private static RuntimeException cleanupCollect(RuntimeException first, RuntimeException next) {
        if (first == null) return next;
        first.addSuppressed(next);
        return first;
    }

    private static Object field(Object object, String name) throws Exception {
        Field value = object.getClass().getDeclaredField(name);
        value.setAccessible(true);
        return value.get(object);
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        boolean queued = false;
        synchronized (observationFence) {
            if (!active && !stopped && !cancelled) {
                probeEpoch++;
                if (probeWorker != null) probeWorker.cancel();
                queued = true;
            }
        }
        if (queued) {
            worker =
                    context.scheduler()
                            .submit(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            prepare();
                                        }
                                    });
            return;
        }
        if (stopped || cancelled) return;
        try {
            JSONObject document = new JSONObject(config.raw());
            JSONObject raw = document.getJSONObject("resourceAdmission");
            I18nRuAdmission current = I18nRuAdmission.parse(raw);
            current.verifyCodeGeneration(AgentEntry.codeGenerationId());
            if (rawAdmission == null
                    || !rawAdmission.equals(raw.toString())
                    || !current.generation.equals(admission.generation))
                throw new IllegalStateException("i18n-admission-changed-restart-required");
            if (document.length() == 1) {
                synchronized (observationFence) {
                    currentProbeRevision = 0;
                    if (probeWorker != null) probeWorker.cancel();
                }
                return;
            }
            if (document.length() != 2 || !(document.opt("resourceProbe") instanceof JSONObject))
                throw new IllegalArgumentException("i18n-live-probe-shape");
            I18nRuAdmission probe =
                    I18nRuAdmission.currentProbe(current, document.getJSONObject("resourceProbe"));
            synchronized (observationFence) {
                if (!active || stopped || cancelled || probe.probeRevision <= currentProbeRevision)
                    return;
                currentProbeRevision = probe.probeRevision;
                if (probeWorker != null) probeWorker.cancel();
                beginProbe(new I18nRuAdmission[] {probe}, probeEpoch);
            }
            if (current.isSettingOwner()) requestObservation();
        } catch (final Throwable failure) {
            // Config delivery owns the runtime-controller monitor. Revoke immediately, but do
            // not synchronously wait for main cleanup while holding that monitor.
            synchronized (observationFence) {
                active = false;
                stopped = true;
                probeEpoch++;
            }
            context.scheduler()
                    .submit(
                            new Runnable() {
                                @Override
                                public void run() {
                                    fail("i18n-admission-withdrawn", failure);
                                }
                            });
        }
    }

    private void failForEpoch(String reason, Throwable failure, long expectedEpoch) {
        synchronized (observationFence) {
            if (stopped
                    || cancelled
                    || probeEpoch != expectedEpoch
                    || !terminalReported.compareAndSet(false, true)) return;
            // Linearize the failure against config supersession before doing cleanup outside
            // the fence. A stale worker must never terminate its replacement's STARTING slot.
            stopped = true;
            active = false;
        }
        finishFailure(reason, failure);
    }

    private void fail(String reason, Throwable failure) {
        if (cancelled || !terminalReported.compareAndSet(false, true)) return;
        finishFailure(reason, failure);
    }

    private void finishFailure(String reason, Throwable failure) {
        AgentDiagnostics.error(
                ID,
                "controller.failure",
                reason,
                "exception",
                AgentDiagnostics.failureClass(failure));
        try {
            cleanup();
        } catch (Throwable cleanup) {
            AgentDiagnostics.error(
                    ID,
                    "controller.cleanup",
                    "restart-required",
                    "exception",
                    AgentDiagnostics.failureClass(cleanup));
        }
        if (cancelled) return;
        final String failureReason = reason;
        context.scheduler()
                .submit(
                        new Runnable() {
                            @Override
                            public void run() {
                                if (cancelled) return;
                                if (initiallyReady)
                                    context.reportTerminalFault(
                                            "translation", failureReason, new JSONObject());
                                else readiness.failed(failureReason, new JSONObject());
                            }
                        });
    }

    @Override
    public void stop() {
        cancelled = true;
        cleanup();
    }

    private void cleanup() {
        stopped = true;
        active = false;
        if (worker != null) worker.cancel();
        if (heartbeat != null) heartbeat.cancel();
        if (probeWorker != null) probeWorker.cancel();
        if (context == null) return;
        context.scheduler()
                .runOnMainThreadAndWait(
                        new Runnable() {
                            @Override
                            public void run() {
                                synchronized (observationFence) {
                                    try {
                                        RuntimeException servicesFailure = null;
                                        if (systemUiPm25 != null) {
                                            try {
                                                systemUiPm25.close();
                                                systemUiPm25 = null;
                                            } catch (RuntimeException failure) {
                                                servicesFailure = failure;
                                            }
                                        }
                                        if (systemUiLocale != null) {
                                            try {
                                                systemUiLocale.close();
                                                systemUiLocale = null;
                                            } catch (RuntimeException failure) {
                                                if (servicesFailure == null)
                                                    servicesFailure = failure;
                                                else servicesFailure.addSuppressed(failure);
                                            }
                                        }
                                        if (servicesFailure != null) throw servicesFailure;
                                        if (ownsLanguage && "ru".equals(platformLanguage())) {
                                            if (updateLocale == null)
                                                throw new IllegalStateException(
                                                        "i18n-english-controller-unavailable");
                                            updateLocale.invoke(null, Locale.ENGLISH);
                                            if (!"en".equals(platformLanguage())
                                                    || !"en"
                                                            .equals(
                                                                    Locale.getDefault()
                                                                            .getLanguage()))
                                                throw new IllegalStateException(
                                                        "i18n-english-not-observed");
                                        }
                                        if (ownsLanguage && activityManagerService != null)
                                            emitPlatformObservation(true);
                                        // Per-picker best effort: one refusing or raced picker
                                        // must not wedge the remaining hook release.
                                        RuntimeException pickersFailure = null;
                                        for (I18nRuLanguagePicker picker : pickers.values()) {
                                            try {
                                                if ("en".equals(Locale.getDefault().getLanguage()))
                                                    picker.selectObservedEnglish();
                                                picker.close();
                                            } catch (RuntimeException problem) {
                                                pickersFailure =
                                                        cleanupCollect(pickersFailure, problem);
                                            }
                                        }
                                        pickers.clear();
                                        if (pickersFailure != null)
                                            throw new IllegalStateException(
                                                    "i18n-picker-cleanup-restart-required",
                                                    pickersFailure);
                                        if (configurationObserver != null) {
                                            context.androidContext()
                                                    .unregisterComponentCallbacks(
                                                            configurationObserver);
                                            configurationObserver = null;
                                        }
                                        for (int i = hooks.size() - 1; i >= 0; i--) {
                                            HookHandle handle = hooks.get(i);
                                            handle.unhook();
                                            if (handle.installed())
                                                throw new IllegalStateException(
                                                        "i18n-hook-release-incomplete");
                                            hooks.remove(i);
                                        }
                                        if (availability != null) {
                                            availability.close();
                                            availability = null;
                                        }
                                        if (settingsLocale != null) {
                                            settingsLocale.close();
                                            settingsLocale = null;
                                        }
                                    } catch (Exception failure) {
                                        throw new IllegalStateException(
                                                "i18n-cleanup-restart-required", failure);
                                    }
                                }
                            }
                        });
    }
}
