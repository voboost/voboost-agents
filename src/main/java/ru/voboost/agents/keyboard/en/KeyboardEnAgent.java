package ru.voboost.agents.keyboard.en;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import android.content.Context;

import org.json.JSONObject;

import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentCallbackFence;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.KeyboardContractRuntime;
import ru.voboost.agents.keyboard.KeyboardDrawableFactory;
import ru.voboost.agents.keyboard.KeyboardMainThreadReadiness;
import ru.voboost.agents.keyboard.KeyboardModeUtils;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.agents.keyboard.KeyboardResources;
import ru.voboost.agents.keyboard.KeyboardViewRefresh;
import ru.voboost.reflect.Reflect;

/**
 * keyboard-en: locks the Qinggan IME ({@code com.qinggan.app.qgime}) to
 * English-only input by coercing saved Chinese language modes back to English,
 * swapping the language-switch icon to the Voboost EN drawable, and disabling
 * voice input.
 *
 * <h2>Mechanics</h2>
 * A focused subset of {@link KeyboardRuAgent}:
 * <ul>
 *   <li><b>Hook {@code InputModeSwitcher.saveInputMode(int)} (before).</b> Exact
 *       Chinese text, symbol, and handwriting modes are replaced with English
 *       first-letter mode. Numeric and phone modes remain language-neutral.
 *   <li><b>Hook {@code XmlKeyboardLoader.loadKeyboard(int,int,int)} (after).</b>
 *       For the QWERTY layouts, walk the key rows and replace the
 *       language-switch toggle's icon with the Voboost EN drawable (dark or
 *       white theme variant).
 *   <li><b>Hook {@code InputModeSwitcher.switchModeForUserKey(int,boolean)}.</b>
 *       The exact OEM voice key ({@code -10}) is consumed while the agent runs.
 *   <li><b>One-shot.</b> {@link KeyboardModeUtils#resetCachedSkbRequired(Reflect, String)}
 *       clears the keyboard cache so the IME rebuilds with the new icons on next access.
 * </ul>
 *
 * <h2>AgentConfig</h2>
 * Its EN-only icons are compiled into this agent's DEX; desired state only
 * controls whether the independent agent is enabled.
 *
 * <p>Anonymous inner classes throughout (bytecode target 1.8). All OEM access is
 * reflective; activation fails closed before publishing readiness when the
 * required OEM contract is incomplete. A terminal callback failure first disables
 * semantic mutation, then publishes a bounded failed status through the
 * lifecycle-fenced runtime fault channel; later callbacks remain stock pass-through.
 */
public final class KeyboardEnAgent implements AgentAsync {
    interface HostActivationBoundary {
        void initialize();

        boolean current();
    }

    private static final String AGENT_ID = "keyboard-en";
    private static final int REQUIRED_HOOK_COUNT = 3;
    private static final int READINESS_ATTEMPTS = 50;
    private static final long READINESS_DELAY_MS = 100L;
    private final Object lifecycleLock = new Object();
    private final HostActivationBoundary hostActivationBoundary;
    private final AgentCallbackFence callbackFence = new AgentCallbackFence();
    private volatile boolean stopped;
    private boolean startupInFlight;
    private boolean readinessOutcomeClaimed;
    private AgentScheduler.Task readinessTask;

    private AgentContext ctx;
    private Reflect reflect;
    private volatile boolean running;
    private volatile boolean enabled;
    private boolean cleanupComplete;
    private boolean cacheResetPending;

    // --- resolved OEM singletons / constants (set in init) ---
    private Class<?> inputModeSwitcherClass;
    private Object inputModeSwitcherInstance;
    private Class<?> softKeyToggleClass;
    private Object whiteThemeTitle;
    private Object enModeFirst;
    private int qwertyXmlId;
    private Object[] englishModes;
    private Object[] languageNeutralModes;
    private Object[] chineseLanguageModes;
    private Object[] blockedStockModes;
    private KeyboardViewRefresh.OemContract viewRefreshContract;
    private KeyboardOemContract.EnglishProfile oemProfile;
    private String keyboardContractId;
    private KeyboardContractRuntime.Selected keyboardContract;

    // --- agent state ---
    private Map<String, android.graphics.drawable.Drawable> icons;

    private final List<HookHandle> hooks = new ArrayList<>();

    public KeyboardEnAgent() {
        this(null);
    }

    KeyboardEnAgent(HostActivationBoundary hostActivationBoundary) {
        this.hostActivationBoundary = hostActivationBoundary;
    }

    @Override
    public AgentStartHandle startAsync(
            final AgentContext ctx,
            final long lifecycleGeneration,
            final AgentReadinessCallback callback) {
        if (ctx == null || callback == null || lifecycleGeneration < 0) {
            throw new IllegalArgumentException("keyboard-en-start-input-required");
        }
        synchronized (lifecycleLock) {
            if (this.ctx != null) throw new IllegalStateException("keyboard-en-already-started");
            this.ctx = ctx;
            this.reflect = ctx.reflect();
            this.stopped = false;
            this.readinessOutcomeClaimed = false;
        }
        // A checkbox agent is enabled by presence in the desired document;
        // the per-agent config object contains options only.
        enabled = true;
        AgentDiagnostics.debug(AGENT_ID, "agent.start", "requested");
        ctx.scheduler()
                .retry(
                        new AgentScheduler.RetryPolicy(READINESS_ATTEMPTS, READINESS_DELAY_MS),
                        new AgentScheduler.RetryStep() {
                            @Override
                            public AgentScheduler.Decision step() throws Throwable {
                                synchronized (lifecycleLock) {
                                    if (stopped) return AgentScheduler.Decision.STOP;
                                }
                                try {
                                    probeReadiness(ctx);
                                } catch (
                                        KeyboardContractRuntime.ReadinessUnavailableException
                                                pending) {
                                    AgentDiagnostics.debug(
                                            AGENT_ID,
                                            "agent.readiness",
                                            "pending",
                                            "reason",
                                            pending.getMessage());
                                    return AgentScheduler.Decision.RETRY;
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    publishReadinessOutcome(
                                            callback,
                                            false,
                                            "keyboard-en-contract-selection-failed",
                                            failureDetails(failure));
                                    return AgentScheduler.Decision.STOP;
                                }
                                synchronized (lifecycleLock) {
                                    if (stopped) return AgentScheduler.Decision.STOP;
                                    startupInFlight = true;
                                }
                                Throwable activationFailure = null;
                                try {
                                    activate();
                                } catch (Throwable failure) {
                                    activationFailure = failure;
                                }
                                finishStartup(callback, activationFailure);
                                return AgentScheduler.Decision.STOP;
                            }
                        },
                        new AgentScheduler.TaskRegistration() {
                            @Override
                            public void registered(AgentScheduler.Task task) {
                                boolean cancel;
                                synchronized (lifecycleLock) {
                                    cancel = stopped;
                                    if (!cancel) readinessTask = task;
                                }
                                if (cancel) task.cancel();
                            }
                        },
                        new AgentScheduler.RetryCompletion() {
                            @Override
                            public void completed(
                                    AgentScheduler.Task task,
                                    AgentScheduler.CompletionReason reason) {
                                completeReadinessRetry(task, reason, callback);
                            }
                        });
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                KeyboardEnAgent.this.stop();
            }
        };
    }

    private void publishReadinessOutcome(
            AgentReadinessCallback callback, boolean ready, String reason, JSONObject details) {
        synchronized (lifecycleLock) {
            if (stopped || readinessOutcomeClaimed) return;
            readinessOutcomeClaimed = true;
            readinessTask = null;
        }
        if (ready) callback.ready(details);
        else callback.failed(reason, details);
    }

    private void finishStartup(AgentReadinessCallback callback, Throwable activationFailure) {
        synchronized (lifecycleLock) {
            startupInFlight = false;
            lifecycleLock.notifyAll();
        }
        if (activationFailure != null) {
            AgentContractFailures.rethrowIfFatal(activationFailure);
        }
        if (activationFailure == null) {
            publishReadinessOutcome(callback, true, "ready", new JSONObject());
        } else {
            publishReadinessOutcome(
                    callback, false, "keyboard-en-start-failed", failureDetails(activationFailure));
        }
    }

    private void completeReadinessRetry(
            AgentScheduler.Task task,
            AgentScheduler.CompletionReason reason,
            AgentReadinessCallback callback) {
        boolean publishTimeout = false;
        synchronized (lifecycleLock) {
            if (readinessTask == task) readinessTask = null;
            if (!stopped
                    && !readinessOutcomeClaimed
                    && reason == AgentScheduler.CompletionReason.EXHAUSTED) {
                readinessOutcomeClaimed = true;
                publishTimeout = true;
            }
        }
        if (publishTimeout) {
            callback.failed("keyboard-en-readiness-timeout", new JSONObject());
        }
    }

    private final KeyboardMainThreadReadiness mainReadiness = new KeyboardMainThreadReadiness();

    private void probeReadiness(final AgentContext context) {
        if (hostActivationBoundary != null) return;
        mainReadiness.probe(
                context.scheduler(),
                new Runnable() {
                    @Override
                    public void run() {
                        KeyboardContractRuntime.Selected selected =
                                KeyboardContractRuntime.select(context, AGENT_ID);
                        try {
                            KeyboardContractRuntime.resolveInputModeSwitcher(selected);
                        } finally {
                            selected.close();
                        }
                    }
                });
    }

    @Override
    public void onConfigChanged(AgentConfig cfg) {
        // No typed options are cataloged. Removal, not config.enabled=false,
        // is the disable transition and the runtime then invokes stop().
        AgentDiagnostics.debug(AGENT_ID, "agent.config", "unchanged-no-options");
    }

    private void activate() throws Throwable {
        cleanupComplete = false;
        running = false;
        try {
            if (hostActivationBoundary == null) init();
            else hostActivationBoundary.initialize();
            installHooks();
            cacheResetPending = true;
            callbackFence.open();
            running = true;
            coerceCurrentModeToEnglish();
            KeyboardModeUtils.resetCachedSkbRequired(oemProfile, AGENT_ID);
            AgentDiagnostics.info(
                    AGENT_ID,
                    "agent.start",
                    "initialized",
                    "installed_hooks",
                    installedHookCount(),
                    "icons",
                    icons == null ? 0 : icons.size());
        } catch (Throwable failure) {
            running = false;
            enabled = false;
            try {
                callbackFence.close();
                callbackFence.drain();
                synchronized (hooks) {
                    AgentCleanup.unhookAllReverse(hooks);
                }
                if (cacheResetPending) {
                    refreshVisibleKeyboardRequired();
                    cacheResetPending = false;
                }
                releaseResolvedState();
                cleanupComplete = true;
            } catch (Throwable cleanupFailure) {
                failure = aggregateActivationFailure(failure, cleanupFailure);
                cleanupComplete = false;
            }
            logFailure("agent.start", "failed", failure);
            throw failure;
        }
    }

    private static Throwable aggregateActivationFailure(
            Throwable activationFailure, Throwable cleanupFailure) {
        boolean activationFatal =
                activationFailure instanceof VirtualMachineError
                        || activationFailure instanceof ThreadDeath;
        boolean cleanupFatal =
                cleanupFailure instanceof VirtualMachineError
                        || cleanupFailure instanceof ThreadDeath;
        Throwable primary = !activationFatal && cleanupFatal ? cleanupFailure : activationFailure;
        Throwable secondary = primary == activationFailure ? cleanupFailure : activationFailure;
        if (secondary != primary) primary.addSuppressed(secondary);
        return primary;
    }

    @Override
    public void stop() {
        AgentDiagnostics.debug(AGENT_ID, "agent.stop", "requested");
        final AgentScheduler.Task pending;
        synchronized (lifecycleLock) {
            enabled = false;
            stopped = true;
            pending = readinessTask;
            readinessTask = null;
        }
        mainReadiness.close();
        if (pending != null) pending.cancel();
        awaitStartupDrain();
        if (cleanupComplete) {
            AgentDiagnostics.debug(AGENT_ID, "agent.stop", "already-stopped");
            return;
        }
        running = false;
        callbackFence.close();
        callbackFence.drain();
        synchronized (hooks) {
            AgentCleanup.unhookAllReverse(hooks);
        }
        if (cacheResetPending) {
            refreshVisibleKeyboardRequired();
            cacheResetPending = false;
        }
        releaseResolvedState();
        cleanupComplete = true;
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "complete");
    }

    private void awaitStartupDrain() {
        long deadline = System.currentTimeMillis() + 5000L;
        synchronized (lifecycleLock) {
            while (startupInFlight) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    throw new IllegalStateException("keyboard-en-startup-cleanup-pending");
                }
                try {
                    lifecycleLock.wait(remaining);
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(
                            "keyboard-en-startup-cleanup-interrupted", failure);
                }
            }
        }
    }

    // --- init ---

    private void init() {
        AgentDiagnostics.debug(AGENT_ID, "agent.initialize", "started");
        keyboardContract = KeyboardContractRuntime.select(ctx, AGENT_ID);
        keyboardContractId = keyboardContract.id;
        oemProfile = KeyboardOemContract.english(keyboardContract.bindings);
        KeyboardModeUtils.requireCacheResetContract(oemProfile);
        inputModeSwitcherClass = oemProfile.type("input-mode-switcher-class");
        inputModeSwitcherInstance =
                KeyboardContractRuntime.resolveInputModeSwitcher(keyboardContract);
        viewRefreshContract =
                KeyboardViewRefresh.resolveRequired(
                        oemProfile, inputModeSwitcherInstance, AGENT_ID);
        softKeyToggleClass = oemProfile.type("soft-key-toggle-class");
        whiteThemeTitle = oemProfile.staticValue("theme-white-title");

        englishModes = KeyboardModeUtils.resolveEnglishModes(oemProfile);
        languageNeutralModes = KeyboardModeUtils.resolveLanguageNeutralModes(oemProfile);
        chineseLanguageModes = KeyboardModeUtils.resolveChineseLanguageModes(oemProfile);
        // Remediation 2026-10-04 (R14): block the stock Smiley/IVOka modes
        // exactly like the RU agent — a preserved Smiley mode resolved the
        // skb_smiley stock layout while the agent declared English.
        blockedStockModes = KeyboardModeUtils.resolveBlockedStockModes(oemProfile);
        enModeFirst = oemProfile.staticValue("mode-english-first");
        qwertyXmlId = KeyboardResources.required(ctx.androidContext(), "xml", "skb_qwerty");
        AgentDiagnostics.debug(
                AGENT_ID,
                "agent.initialize",
                "oem-contract-resolved",
                "has_input_mode_switcher",
                inputModeSwitcherClass != null,
                "has_soft_key_toggle",
                softKeyToggleClass != null,
                "has_xml_resources",
                qwertyXmlId != 0,
                "english_modes",
                englishModes == null ? 0 : englishModes.length,
                "has_default_english_mode",
                enModeFirst != null);
        loadIcons();
        if (inputModeSwitcherClass == null
                || inputModeSwitcherInstance == null
                || softKeyToggleClass == null
                || qwertyXmlId == 0
                || !KeyboardModeUtils.hasCompleteEnglishModes(englishModes)
                || !KeyboardModeUtils.hasCompleteLanguageNeutralModes(languageNeutralModes)
                || !KeyboardModeUtils.hasCompleteChineseLanguageModes(chineseLanguageModes)
                || !KeyboardModeUtils.hasCompleteBlockedStockModes(blockedStockModes)
                || enModeFirst == null
                || viewRefreshContract == null
                || icons == null
                || icons.size() < 2) {
            throw new IllegalStateException("keyboard-en-oem-contract-incomplete");
        }
    }

    private void loadIcons() {
        JSONObject iconConfig;
        try {
            iconConfig = new JSONObject(KeyboardEnAssets.ICONS_JSON);
        } catch (org.json.JSONException failure) {
            throw new IllegalStateException("invalid embedded keyboard icons", failure);
        }
        Context androidContext = ctx.androidContext();
        icons =
                new KeyboardDrawableFactory(reflect, AGENT_ID)
                        .createDrawableIcons(
                                iconConfig,
                                androidContext,
                                new String[] {
                                    KeyboardConstants.EN_INPUT_METHOD_NAME,
                                    KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME,
                                });
        AgentDiagnostics.debug(
                AGENT_ID, "keyboard.icons", "loaded", "count", icons == null ? 0 : icons.size());
    }

    // --- hooks ---

    private void installHooks() {
        if (hostActivationBoundary == null
                ? !keyboardContract.revalidateSameContract()
                : !hostActivationBoundary.current()) {
            throw new IllegalStateException("keyboard-en-contract-changed-before-hooks");
        }
        AgentDiagnostics.debug(AGENT_ID, "hooks.install", "started");
        HookEngine hooker = ctx.hooker();
        installSaveInputModeHook(hooker);
        installVoiceInputHook(hooker);
        installLoadKeyboardHook(hooker);
        if (installedHookCount() != REQUIRED_HOOK_COUNT) {
            throw new IllegalStateException("keyboard-en-required-hook-profile-incomplete");
        }
        AgentDiagnostics.debug(AGENT_ID, "hooks.install", "complete", "handles", hookCount());
    }

    void coerceCurrentModeToEnglish() {
        Object before = oemProfile.invoke("switcher-get-input-mode", inputModeSwitcherInstance);
        if (!KeyboardModeUtils.isChineseLanguageMode(before, chineseLanguageModes)
                && !KeyboardModeUtils.isBlockedStockMode(before, blockedStockModes)) return;
        oemProfile.invoke("switch-mode-for-user-key", inputModeSwitcherInstance, -2, false);
        Object after = oemProfile.invoke("switcher-get-input-mode", inputModeSwitcherInstance);
        if (KeyboardModeUtils.isBlockedStockMode(after, blockedStockModes)) {
            // Remediation review round 2 (R16): the retained OEM -2 branch
            // (DEX 003f..00b2) has no IVOka entry — requested=0 skips the
            // saveInputMode tail (01fa..01fd), leaving the mode untouched.
            // A blocked stock mode must not survive activation, so persist
            // the English-first mode through the same OEM saveInputMode tail;
            // the installed save hook keeps English modes untouched.
            oemProfile.invoke("save-input-mode", inputModeSwitcherInstance, enModeFirst);
            after = oemProfile.invoke("switcher-get-input-mode", inputModeSwitcherInstance);
        }
        if (!KeyboardModeUtils.isEnglishMode(after, englishModes)) {
            throw new IllegalStateException("keyboard-en-current-mode-not-coerced");
        }
        AgentDiagnostics.info(AGENT_ID, "input-mode.current", "coerced-to-english");
    }

    private void addHook(HookEngine hooker, Object method, HookMethod callback, String hookName) {
        if (method == null) {
            AgentDiagnostics.error(AGENT_ID, "hook.install", "missing-target", "hook", hookName);
            throw new IllegalStateException("keyboard-en-required-hook-target-missing:" + hookName);
        }
        AgentDiagnostics.debug(AGENT_ID, "hook.install", "requested", "hook", hookName);
        HookHandle u = hooker.hook((Method) method, callback);
        if (!u.installed()) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "hook.install",
                    "failed",
                    "hook",
                    hookName,
                    "target",
                    method.toString());
        } else {
            AgentDiagnostics.info(AGENT_ID, "hook.install", "installed", "hook", hookName);
        }
        synchronized (hooks) {
            hooks.add(u);
        }
        if (!u.installed()) {
            throw new IllegalStateException("keyboard-en-required-hook-not-installed:" + hookName);
        }
    }

    /** InputModeSwitcher.saveInputMode(int) — coerce only Chinese language modes. */
    private void installSaveInputModeHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.saveInputMode,
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) {
                        AgentCallbackFence.Ticket ticket = enterCallback();
                        if (ticket == null) return;
                        try {
                            handleSaveInputMode(p);
                        } catch (Throwable t) {
                            failTerminalCallback("input-mode.save", t);
                        } finally {
                            ticket.close();
                        }
                    }
                },
                "save-input-mode");
    }

    void handleSaveInputMode(HookParam p) {
        if (!running) return;
        Integer mode = p.arg(0);
        if (mode == null) {
            AgentDiagnostics.debug(AGENT_ID, "input-mode.save", "ignored-null-mode");
            return;
        }
        if (KeyboardModeUtils.isEnglishMode(mode, englishModes)) {
            AgentDiagnostics.debug(AGENT_ID, "input-mode.save", "kept-english", "mode", mode);
            return;
        }
        if (KeyboardModeUtils.isLanguageNeutralMode(mode, languageNeutralModes)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "input-mode.save", "kept-language-neutral", "mode", mode);
            return;
        }
        if (!KeyboardModeUtils.isChineseLanguageMode(mode, chineseLanguageModes)
                && !KeyboardModeUtils.isBlockedStockMode(mode, blockedStockModes)) {
            AgentDiagnostics.debug(AGENT_ID, "input-mode.save", "kept-other", "mode", mode);
            return;
        }
        Object[] args = p.args();
        if (args == null || args.length <= 1) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "input-mode.save",
                    "missing-argument-slot",
                    "from_mode",
                    mode,
                    "argument_count",
                    args == null ? 0 : args.length);
            failTerminalCallback(
                    "input-mode.save",
                    new IllegalStateException("keyboard-en-hook-argument-slot-missing"));
            return;
        }
        args[1] = enModeFirst;
        AgentDiagnostics.info(
                AGENT_ID,
                "input-mode.save",
                "forced-english",
                "from_mode",
                mode,
                "to_mode",
                enModeFirst);
    }

    private AgentCallbackFence.Ticket enterCallback() {
        return callbackFence.enter();
    }

    /** Consume the exact OEM voice-input key while English-only mode owns the keyboard. */
    private void installVoiceInputHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.switchModeForUserKey,
                new HookMethod() {
                    @Override
                    protected void before(HookParam param) {
                        AgentCallbackFence.Ticket ticket = enterCallback();
                        if (ticket == null) return;
                        try {
                            if (!running) return;
                            Integer code = param.arg(0);
                            if (code != null
                                    && code.intValue() == KeyboardConstants.KEY_CODE_VOICE_INPUT) {
                                param.setResult(
                                        oemProfile.get("switcher-input-icon", param.thiz()));
                                AgentDiagnostics.info(AGENT_ID, "voice.input", "blocked");
                            }
                        } catch (Throwable failure) {
                            failTerminalCallback("voice.input", failure);
                        } finally {
                            ticket.close();
                        }
                    }
                },
                "switch-mode-for-user-key");
    }

    /** XmlKeyboardLoader.loadKeyboard(int,int,int) — swap the language-switch icon to EN. */
    private void installLoadKeyboardHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.loadKeyboard,
                new HookMethod() {
                    @Override
                    protected void after(HookParam p) {
                        AgentCallbackFence.Ticket ticket = enterCallback();
                        if (ticket == null) return;
                        try {
                            handleLoadKeyboard(p);
                        } catch (Throwable t) {
                            failTerminalCallback("keyboard.load", t);
                        } finally {
                            ticket.close();
                        }
                    }
                },
                "load-keyboard");
    }

    @SuppressWarnings("unchecked")
    private void handleLoadKeyboard(HookParam p) {
        if (!running) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.load", "ignored-not-running");
            return;
        }
        Integer xmlId = p.arg(0);
        if (xmlId == null) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.load", "ignored-null-layout");
            return;
        }
        if (!isQwertyXml(xmlId)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "keyboard.load", "ignored-non-qwerty", "xml_id", xmlId);
            return;
        }
        Object softKeyboard = p.result();
        if (softKeyboard == null) {
            AgentDiagnostics.debug(
                    AGENT_ID, "keyboard.load", "ignored-null-keyboard", "xml_id", xmlId);
            return;
        }
        Object keyRowsObj = oemProfile.get("keyboard-key-rows", softKeyboard);
        if (!(keyRowsObj instanceof List)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "keyboard.load", "ignored-missing-key-rows", "xml_id", xmlId);
            failTerminalCallback(
                    "keyboard.load", new IllegalStateException("keyboard-en-key-rows-unavailable"));
            return;
        }

        boolean isWhiteTheme = isCurrentThemeWhite();
        Object keyIcon =
                isWhiteTheme
                        ? (icons != null
                                ? icons.get(KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME)
                                : null)
                        : (icons != null
                                ? icons.get(KeyboardConstants.EN_INPUT_METHOD_NAME)
                                : null);
        if (keyIcon == null) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "keyboard.icon",
                    "missing-drawable",
                    "theme",
                    isWhiteTheme ? "white" : "default");
            failTerminalCallback(
                    "keyboard.icon",
                    new IllegalStateException("keyboard-en-language-icon-unavailable"));
            return;
        }

        int toggleCount = 0;
        int stateCount = 0;
        for (Object row : (List<Object>) keyRowsObj) {
            Object softKeys = oemProfile.get("key-row-soft-keys", row);
            if (!(softKeys instanceof List)) continue;
            for (Object softKey : (List<Object>) softKeys) {
                if (!isSoftKeyToggle(softKey)) continue;
                Integer keyCode = (Integer) oemProfile.invoke("soft-key-get-key-code", softKey);
                if (keyCode == null || keyCode != KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH)
                    continue;
                toggleCount++;
                stateCount += repaintToggleStates(softKey, keyIcon);
            }
        }
        if (toggleCount == 0) {
            AgentDiagnostics.debug(
                    AGENT_ID, "keyboard.icon", "language-switch-not-found", "xml_id", xmlId);
            failTerminalCallback(
                    "keyboard.icon",
                    new IllegalStateException("keyboard-en-language-toggle-unavailable"));
            return;
        }
        if (stateCount == 0) {
            failTerminalCallback(
                    "keyboard.icon",
                    new IllegalStateException("keyboard-en-language-toggle-state-unavailable"));
            return;
        }
        AgentDiagnostics.info(
                AGENT_ID,
                "keyboard.icon",
                "replaced",
                "xml_id",
                xmlId,
                "theme",
                isWhiteTheme ? "white" : "default",
                "toggles",
                toggleCount,
                "states",
                stateCount);
    }

    private boolean isSoftKeyToggle(Object softKey) {
        if (softKey == null) return false;
        return softKeyToggleClass != null && softKeyToggleClass.isInstance(softKey);
    }

    private int repaintToggleStates(Object softKeyToggle, Object keyIcon) {
        int stateCount = 0;
        Object state = oemProfile.get("toggle-state", softKeyToggle);
        IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();
        while (state != null && visited.size() < 32 && visited.put(state, Boolean.TRUE) == null) {
            oemProfile.set("toggle-state-key-icon", state, keyIcon);
            stateCount++;
            Object next = oemProfile.get("toggle-state-next", state);
            if (next == null || next == state) break;
            state = next;
        }
        return stateCount;
    }

    private boolean isQwertyXml(int xmlId) {
        return qwertyXmlId != 0 && qwertyXmlId == xmlId;
    }

    private boolean isCurrentThemeWhite() {
        try {
            if (whiteThemeTitle == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "default-missing-white-title");
                return false;
            }
            Context context = ctx.androidContext();
            if (context == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "default-missing-context");
                return false;
            }
            Object instance = oemProfile.invoke("theme-get-instance", null, context);
            if (instance == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "default-missing-instance");
                return false;
            }
            Object current = oemProfile.invoke("theme-current-title", instance);
            boolean white = whiteThemeTitle.equals(current);
            AgentDiagnostics.debug(
                    AGENT_ID, "keyboard.theme", "resolved", "theme", white ? "white" : "default");
            return white;
        } catch (Throwable t) {
            AgentContractFailures.rethrowIfFatal(t);
            throw new IllegalStateException("keyboard-en-theme-resolution-failed", t);
        }
    }

    private int hookCount() {
        synchronized (hooks) {
            return hooks.size();
        }
    }

    private int installedHookCount() {
        int count = 0;
        synchronized (hooks) {
            for (HookHandle hook : hooks) {
                if (hook != null && hook.installed()) count++;
            }
        }
        return count;
    }

    private void refreshVisibleKeyboardRequired() {
        final AgentContext activeContext = ctx;
        KeyboardViewRefresh.publishRequired(
                new KeyboardViewRefresh.MainThreadRunner() {
                    @Override
                    public void runAndWait(Runnable action) {
                        activeContext.scheduler().runOnMainThreadAndWait(action);
                    }
                },
                viewRefreshContract);
    }

    private void releaseResolvedState() {
        inputModeSwitcherClass = null;
        inputModeSwitcherInstance = null;
        softKeyToggleClass = null;
        whiteThemeTitle = null;
        enModeFirst = null;
        englishModes = null;
        languageNeutralModes = null;
        chineseLanguageModes = null;
        blockedStockModes = null;
        viewRefreshContract = null;
        oemProfile = null;
        keyboardContractId = null;
        if (keyboardContract != null) keyboardContract.close();
        keyboardContract = null;
        icons = null;
        ctx = null;
        reflect = null;
    }

    private static void logFailure(String event, String outcome, Throwable failure) {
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

    private static JSONObject failureDetails(Throwable failure) {
        JSONObject details = new JSONObject();
        try {
            details.put("exception", AgentDiagnostics.failureClass(failure));
            details.put("message", AgentDiagnostics.failureMessage(failure));
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // Exception class remains best-effort bounded diagnostics.
        }
        return details;
    }

    /** Logical pass-through is immediate; the controller publishes the terminal fault off-thread. */
    private void failTerminalCallback(String event, Throwable failure) {
        AgentContractFailures.rethrowIfFatal(failure);
        final AgentContext owner;
        synchronized (lifecycleLock) {
            if (!running || stopped) return;
            running = false;
            enabled = false;
            callbackFence.close();
            owner = ctx;
        }
        logFailure(event, "failed", failure);
        if (owner == null) return;
        JSONObject details = new JSONObject();
        try {
            details.put("event", event);
            details.put("exception", AgentDiagnostics.failureClass(failure));
            details.put("message", AgentDiagnostics.failureMessage(failure));
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // The bounded reason remains publishable without optional details.
        }
        owner.reportTerminalFault("keyboard-en-callback", "keyboard-en-callback-failed", details);
    }
}
