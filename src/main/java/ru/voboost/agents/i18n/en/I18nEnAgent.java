package ru.voboost.agents.i18n.en;

import android.content.ComponentCallbacks;
import android.content.res.Configuration;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.i18n.I18nSettingsLocale;
import ru.voboost.agents.i18n.ru.I18nRuAdmission;
import ru.voboost.agents.i18n.ru.I18nRuResourceProbe;

/** Root-admitted English resources; activation never selects a system language. */
public final class I18nEnAgent implements AgentAsync {
    private static final String ID = "i18n-en";
    private final Object fence = new Object();
    private AgentContext context;
    private AgentReadinessCallback readiness;
    private AgentScheduler.Task worker;
    private AgentScheduler.Task probe;
    private AgentScheduler.Task heartbeat;
    private AutoCloseable settings;
    private ComponentCallbacks observer;
    private String rawAdmission;
    private long epoch;
    private long currentRevision;
    private volatile boolean stopped;
    private volatile boolean active;
    private volatile boolean ready;
    private boolean publishingReadiness;
    private boolean failed;

    public synchronized AgentStartHandle startAsync(
            AgentContext ctx, long generation, AgentReadinessCallback callback) {
        if (ctx == null || callback == null || generation < 0 || context != null)
            throw new IllegalArgumentException("i18n-en-start-input-invalid");
        context = ctx;
        readiness = callback;
        queuePrepare();
        return new AgentStartHandle() {
            public void cancel() {
                stop();
            }
        };
    }

    public boolean acceptsConfigDuringStartup() {
        return true;
    }

    private void queuePrepare() {
        worker =
                context.scheduler()
                        .submit(
                                new Runnable() {
                                    public void run() {
                                        prepare();
                                    }
                                });
    }

    private void prepare() {
        final long revision;
        synchronized (fence) {
            if (stopped) return;
            revision = epoch;
        }
        try {
            JSONObject document = new JSONObject(context.config().raw());
            if (document.length() == 0) return;
            if (document.length() == 1 && Boolean.TRUE.equals(document.opt("handlerOnly"))) {
                if (!"com.qinggan.app.setting".equals(context.androidContext().getPackageName()))
                    throw new IllegalArgumentException("i18n-en-handler-owner");
                activate(null, null, revision);
                return;
            }
            if (document.length() == 1 && document.opt("resourceProbes") instanceof JSONArray) {
                beginProbe(
                        I18nRuAdmission.parseBatchFor(ID, document.getJSONArray("resourceProbes")),
                        revision);
                return;
            }
            if (document.length() == 1 && document.opt("resourceProbe") instanceof JSONObject) {
                beginProbe(
                        new I18nRuAdmission[] {
                            I18nRuAdmission.parseFor(
                                    ID, document.getJSONObject("resourceProbe"), true)
                        },
                        revision);
                return;
            }
            if (document.length() != 1
                    || !(document.opt("resourceAdmission") instanceof JSONObject))
                throw new IllegalArgumentException("i18n-en-admission-required");
            final JSONObject raw = document.getJSONObject("resourceAdmission");
            final I18nRuAdmission value = I18nRuAdmission.parseFor(ID, raw, false);
            validate(value);
            if (!value.isComplete()) throw new IllegalStateException("i18n-en-incomplete-owner");
            I18nRuResourceProbe.verify(context.androidContext(), value);
            activate(value, raw.toString(), revision);
        } catch (Throwable failure) {
            fail(failure, revision);
        }
    }

    private void activate(final I18nRuAdmission value, final String raw, final long revision) {
        try {
            context.scheduler()
                    .runOnMainThreadAndWait(
                            new Runnable() {
                                public void run() {
                                    synchronized (fence) {
                                        if (stopped || revision != epoch) return;
                                        try {
                                            if (settings == null
                                                    && "com.qinggan.app.setting"
                                                            .equals(
                                                                    context.androidContext()
                                                                            .getPackageName()))
                                                settings =
                                                        I18nSettingsLocale.register(
                                                                context, "en", null);
                                            rawAdmission = raw;
                                            if (observer == null) {
                                                observer =
                                                        new ComponentCallbacks() {
                                                            public void onConfigurationChanged(
                                                                    Configuration configuration) {
                                                                observeSoon();
                                                            }

                                                            public void onLowMemory() {}
                                                        };
                                                context.androidContext()
                                                        .registerComponentCallbacks(observer);
                                            }
                                            active = true;
                                        } catch (Exception failure) {
                                            throw new IllegalStateException(
                                                    "i18n-en-owner-install-failed", failure);
                                        }
                                    }
                                }
                            });
            synchronized (fence) {
                if (stopped || revision != epoch || !active) return;
            }
            if (heartbeat == null)
                heartbeat =
                        context.scheduler()
                                .retry(
                                        new AgentScheduler.RetryPolicy(Integer.MAX_VALUE, 5000L),
                                        new AgentScheduler.RetryStep() {
                                            public AgentScheduler.Decision step() {
                                                if (stopped || !active)
                                                    return AgentScheduler.Decision.STOP;
                                                observeSoon();
                                                return AgentScheduler.Decision.RETRY;
                                            }
                                        });
            observeSoon();
            context.scheduler()
                    .submit(
                            new Runnable() {
                                public void run() {
                                    synchronized (fence) {
                                        if (stopped
                                                || !active
                                                || revision != epoch
                                                || ready
                                                || publishingReadiness) return;
                                        publishingReadiness = true;
                                    }
                                    // The controller takes its monitor before delivering config.
                                    // Its generation-fenced callback must not invert that order.
                                    try {
                                        readiness.ready(
                                                new JSONObject()
                                                        .put(
                                                                "mode",
                                                                value == null
                                                                        ? "handler-only"
                                                                        : "english-delta"));
                                        ready = true;
                                    } catch (Exception failure) {
                                        fail(failure, revision);
                                    } finally {
                                        synchronized (fence) {
                                            publishingReadiness = false;
                                        }
                                    }
                                }
                            });
        } catch (Throwable failure) {
            fail(failure, revision);
        }
    }

    private void validate(I18nRuAdmission value) {
        value.verifyTargetProcess(context.androidContext().getPackageName());
        value.verifyCodeGeneration(AgentEntry.codeGenerationId());
        if (!ID.equals(value.agentId)) throw new IllegalArgumentException("i18n-en-owner-mismatch");
    }

    private boolean current(I18nRuAdmission request, long revision) {
        return !stopped
                && epoch == revision
                && (!request.isCurrent() || currentRevision == request.probeRevision);
    }

    private void beginProbe(final I18nRuAdmission[] requests, final long revision)
            throws Exception {
        for (I18nRuAdmission value : requests) {
            validate(value);
            if (!value.complete) throw new IllegalStateException("i18n-en-probe-incomplete");
        }
        probe =
                context.scheduler()
                        .retry(
                                new AgentScheduler.RetryPolicy(Integer.MAX_VALUE, 1000L),
                                new AgentScheduler.RetryStep() {
                                    public AgentScheduler.Decision step() throws Throwable {
                                        synchronized (fence) {
                                            if (!current(requests[0], revision))
                                                return AgentScheduler.Decision.STOP;
                                        }
                                        // Complete signed contract validation for the batch before
                                        // emitting any ACK.
                                        for (I18nRuAdmission request : requests)
                                            if ("preflight".equals(request.phase))
                                                I18nRuResourceProbe.validatePreflight(
                                                        context.androidContext(), request);
                                        JSONObject[] events = new JSONObject[requests.length];
                                        int index = 0;
                                        for (I18nRuAdmission request : requests) {
                                            JSONObject observed = new JSONObject();
                                            int checked;
                                            boolean compatible = true;
                                            try {
                                                if ("preflight".equals(request.phase)) {
                                                    checked =
                                                            I18nRuResourceProbe.preflight(
                                                                    context.androidContext(),
                                                                    request);
                                                    observed =
                                                            I18nRuResourceProbe
                                                                    .nativeEnglishReadback(
                                                                            context
                                                                                    .androidContext(),
                                                                            request);
                                                } else {
                                                    if (requests.length != 1)
                                                        throw new IllegalArgumentException(
                                                                "i18n-en-readback-batch");
                                                    if ("current-en".equals(request.phase))
                                                        observed =
                                                                I18nRuResourceProbe
                                                                        .verifyActualEnglish(
                                                                                context
                                                                                        .androidContext(),
                                                                                request);
                                                    else if (request.isCurrent())
                                                        observed =
                                                                I18nRuResourceProbe.currentReadback(
                                                                        context.androidContext(),
                                                                        request);
                                                    else
                                                        observed =
                                                                I18nRuResourceProbe.readback(
                                                                        context.androidContext(),
                                                                        request);
                                                    checked = observed.length();
                                                }
                                            } catch (I18nRuResourceProbe.Incompatible mismatch) {
                                                checked = mismatch.checked;
                                                compatible = false;
                                            } catch (I18nRuResourceProbe.PendingNativeBaseline
                                                    | I18nRuResourceProbe.PendingDeltaReadback
                                                            cachePending) {
                                                return AgentScheduler.Decision.RETRY;
                                            } catch (Exception unavailable) {
                                                if (request.isCurrent())
                                                    return AgentScheduler.Decision.RETRY;
                                                throw unavailable;
                                            }
                                            events[index++] =
                                                    probeEvent(
                                                            request, checked, compatible, observed);
                                        }
                                        for (int i = 0; i < requests.length; i++) {
                                            synchronized (fence) {
                                                if (!current(requests[i], revision))
                                                    return AgentScheduler.Decision.STOP;
                                                if (AgentEvents.emit(
                                                                ID,
                                                                "resource-probe",
                                                                events[i].toString())
                                                        < 0) return AgentScheduler.Decision.RETRY;
                                            }
                                        }
                                        return AgentScheduler.Decision.STOP;
                                    }
                                },
                                new AgentScheduler.TaskRegistration() {
                                    public void registered(AgentScheduler.Task task) {
                                        synchronized (fence) {
                                            probe = task;
                                            if (!current(requests[0], revision)) task.cancel();
                                        }
                                    }
                                },
                                new AgentScheduler.RetryCompletion() {
                                    public void completed(
                                            AgentScheduler.Task task,
                                            AgentScheduler.CompletionReason reason) {
                                        if (reason == AgentScheduler.CompletionReason.FAILED
                                                && !requests[0].isCurrent())
                                            fail(
                                                    new IllegalStateException(
                                                            "i18n-en-probe-failed"),
                                                    revision);
                                    }
                                });
    }

    static JSONObject probeEvent(
            I18nRuAdmission request, int checked, boolean compatible, JSONObject observed)
            throws Exception {
        request.verifyCodeGeneration(AgentEntry.codeGenerationId());
        boolean preflight = "preflight".equals(request.phase);
        if (checked < 0
                || (compatible && checked == 0)
                || (preflight
                        && (compatible ? checked != observed.length() : observed.length() != 0))
                || (!preflight && (!compatible || checked != observed.length())))
            throw new IllegalArgumentException("i18n-en-probe-event-invalid");
        JSONObject event =
                new JSONObject()
                        .put("schema", 1)
                        .put("generation", AgentEntry.codeGenerationId())
                        .put("documentGeneration", AgentEntry.codeDocumentGeneration())
                        .put("probeRevision", request.probeRevision)
                        .put("profile", request.profile)
                        .put("targetPackage", request.targetPackage)
                        .put("phase", request.phase)
                        .put("checkedResourceCount", checked)
                        .put(
                                "contextKinds",
                                new JSONArray()
                                        .put(
                                                preflight
                                                        ? "en"
                                                        : request.isCurrent()
                                                                ? request.phase
                                                                : "en"))
                        .put(
                                "outcome",
                                preflight ? compatible ? "compatible" : "incompatible" : "applied")
                        .put("observedReadback", observed);
        if (request.isCurrent()) event.put("observedAtBootMs", SystemClock.elapsedRealtime());
        return event;
    }

    private void observeSoon() {
        if (stopped
                || !active
                || !"com.qinggan.app.setting".equals(context.androidContext().getPackageName()))
            return;
        context.scheduler()
                .submit(
                        new Runnable() {
                            public void run() {
                                try {
                                    Configuration actual =
                                            I18nSettingsLocale.systemConfiguration(
                                                    context.targetClassLoader());
                                    String language = actual.getLocales().get(0).getLanguage();
                                    if (!"ru".equals(language)
                                            && !"en".equals(language)
                                            && !"zh".equals(language)) return;
                                    JSONObject event =
                                            new JSONObject()
                                                    .put("schema", 1)
                                                    .put(
                                                            "generation",
                                                            AgentEntry.codeGenerationId())
                                                    .put(
                                                            "documentGeneration",
                                                            AgentEntry.codeDocumentGeneration())
                                                    .put("locale", language)
                                                    .put(
                                                            "observedAtBootMs",
                                                            SystemClock.elapsedRealtime());
                                    synchronized (fence) {
                                        if (!stopped && active)
                                            AgentEvents.emit(ID, "global-locale", event.toString());
                                    }
                                } catch (Exception unavailable) {
                                    // A missing observation remains pending; activation does not
                                    // invent a language.
                                }
                            }
                        });
    }

    public void onConfigChanged(AgentConfig config) {
        final long revision;
        synchronized (fence) {
            if (stopped) return;
            if (!active) {
                epoch++;
                if (probe != null) probe.cancel();
                queuePrepare();
                return;
            }
            revision = epoch;
        }
        try {
            JSONObject document = new JSONObject(config.raw());
            if (document.length() == 1
                    && (Boolean.TRUE.equals(document.opt("handlerOnly"))
                            || document.opt("resourceProbes") instanceof JSONArray
                            || document.opt("resourceProbe") instanceof JSONObject)) {
                synchronized (fence) {
                    epoch++;
                    currentRevision = 0;
                    rawAdmission = null;
                    if (probe != null) probe.cancel();
                    queuePrepare();
                }
                return;
            }
            JSONObject raw = document.getJSONObject("resourceAdmission");
            I18nRuAdmission value = I18nRuAdmission.parseFor(ID, raw, false);
            validate(value);
            if (rawAdmission == null) {
                synchronized (fence) {
                    epoch++;
                    if (probe != null) probe.cancel();
                    queuePrepare();
                }
                return;
            }
            if (!raw.toString().equals(rawAdmission))
                throw new IllegalStateException("i18n-en-admission-changed");
            synchronized (fence) {
                if (document.length() == 1) {
                    currentRevision = 0;
                    if (probe != null) probe.cancel();
                    return;
                }
                if (document.length() != 2)
                    throw new IllegalArgumentException("i18n-en-current-shape");
                I18nRuAdmission request =
                        I18nRuAdmission.currentProbe(
                                value, document.getJSONObject("resourceProbe"));
                if (request.probeRevision <= currentRevision) return;
                currentRevision = request.probeRevision;
                if (probe != null) probe.cancel();
                beginProbe(new I18nRuAdmission[] {request}, revision);
            }
        } catch (final Throwable failure) {
            // Revoke live publication before the asynchronous failure/cleanup worker can run.
            synchronized (fence) {
                if (stopped || revision != epoch) return;
                active = false;
                currentRevision = 0;
                if (probe != null) probe.cancel();
            }
            context.scheduler()
                    .submit(
                            new Runnable() {
                                public void run() {
                                    fail(failure, revision);
                                }
                            });
        }
    }

    private void fail(Throwable failure, long revision) {
        synchronized (fence) {
            if (stopped || epoch != revision || failed) return;
            failed = true;
        }
        try {
            stop();
        } catch (RuntimeException cleanup) {
            failure.addSuppressed(cleanup);
        }
        if (ready)
            context.reportTerminalFault("translation", "i18n-en-owner-failed", new JSONObject());
        else readiness.failed("i18n-en-owner-failed", new JSONObject());
    }

    public void stop() {
        synchronized (fence) {
            stopped = true;
            active = false;
            epoch++;
        }
        if (worker != null) worker.cancel();
        if (probe != null) probe.cancel();
        if (heartbeat != null) heartbeat.cancel();
        if (context == null) return;
        context.scheduler()
                .runOnMainThreadAndWait(
                        new Runnable() {
                            public void run() {
                                try {
                                    if (observer != null) {
                                        context.androidContext()
                                                .unregisterComponentCallbacks(observer);
                                        observer = null;
                                    }
                                    if (settings != null) {
                                        settings.close();
                                        settings = null;
                                    }
                                } catch (Exception failure) {
                                    throw new IllegalStateException(
                                            "i18n-en-cleanup-restart-required", failure);
                                }
                            }
                        });
    }
}
