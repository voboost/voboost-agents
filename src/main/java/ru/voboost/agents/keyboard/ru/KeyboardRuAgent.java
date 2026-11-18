package ru.voboost.agents.keyboard.ru;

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
import ru.voboost.agents.keyboard.KeyboardLayoutPolicy;
import ru.voboost.agents.keyboard.KeyboardMainThreadReadiness;
import ru.voboost.agents.keyboard.KeyboardModeUtils;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.agents.keyboard.KeyboardResources;
import ru.voboost.agents.keyboard.KeyboardViewRefresh;
import ru.voboost.reflect.Reflect;

/**
 * keyboard-ru: adds a Russian (JCUKEN) layout to the Qinggan IME
 * ({@code com.qinggan.app.qgime}) alongside the default English QWERTY layout,
 * with seamless EN&harr;RU switching, theme-aware language icons, and voice
 * input disabled.
 *
 * <h2>Mechanics</h2>
 * The agent installs LSPlant before/after hooks on the IME's keyboard-building,
 * mode-switching, key-processing, and icon-rendering entry points. In Russian
 * mode ({@code currentLayout == "ru"}) it serves a synthesized keyboard built
 * by {@link KeyboardRuBuilder} (cached by {@link KeyboardConstants#KEYBOARD_CACHE_ID}),
 * translates QWERTY keycodes to JCUKEN glyphs via {@link KeyboardRuLayoutMapping}, keeps
 * Russian letter keys' case in sync with the English ones, and swaps the
 * language-switch / shift icons for theme-aware EN/RU drawables. In English
 * mode every hook forwards to the original implementation. A terminal callback
 * failure disables semantic mutation and is published through the lifecycle-fenced
 * runtime fault channel. If Russian construction cannot return a keyboard, the
 * agent atomically restores English layout/icon state before the OEM QWERTY result runs.
 *
 * <h2>AgentConfig</h2>
 * Layout and icons are compiled into this agent's DEX. The desired-state
 * document only controls whether the independent agent is enabled.
 *
 * <p>Anonymous inner classes are used throughout (the :agents module is compiled
 * against android.jar as the bootstrap classpath, so {@code LambdaMetafactory}
 * is unavailable at bytecode target 1.8). Every OEM member access is reflective;
 * activation fails closed before publishing readiness when the required OEM
 * contract is incomplete.
 */
public final class KeyboardRuAgent implements AgentAsync {
    interface HostActivationBoundary {
        void initialize();

        boolean current();
    }

    private static final String AGENT_ID = "keyboard-ru";
    private static final int REQUIRED_HOOK_COUNT = 10;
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
    private volatile boolean running;
    private volatile boolean enabled;
    private boolean cleanupComplete;
    private boolean cacheResetPending;
    private final ThreadLocal<Boolean> activationLanguageSwitchBypass = new ThreadLocal<>();
    private final Object layoutLock = new Object();

    // --- resolved OEM singletons / constants (set in init) ---
    private Reflect reflect;
    private Object skbPoolInstance;
    private Object inputModeSwitcherInstance;
    private Class<?> softKeyClass;
    private Class<?> softKeyboardClass;
    private Class<?> keyRowClass;
    private Class<?> softKeyToggleClass;
    private Class<?> toggleStateClass;
    private int qwertyXmlId;
    private Object whiteThemeTitle;
    private Object[] englishModes;
    private Object[] languageNeutralModes;
    private Object[] chineseLanguageModes;
    private Object[] blockedStockModes;
    private Object enModeFirst;
    private Object enModeSymbol1;
    private Object enModeSymbol2;
    private Object englishIcon;
    private Object russianIcon;
    private KeyboardViewRefresh.OemContract viewRefreshContract;
    private KeyboardOemContract.RussianProfile oemProfile;
    private String keyboardContractId;
    private KeyboardContractRuntime.Selected keyboardContract;

    // --- agent state ---
    private volatile String currentLayout = KeyboardConstants.LAYOUT_EN;
    private volatile boolean needUpdateLayout = false;
    private KeyboardRuLayoutDefinition.ObjectNode template;
    private Map<String, android.graphics.drawable.Drawable> icons;
    private Map<Integer, String> qwertyToJcuken;
    private RussianKeyboardBuilder builder;

    interface RussianKeyboardBuilder {
        Object buildRussianKeyboard(
                int xmlId,
                Context context,
                int width,
                int height,
                KeyboardRuLayoutDefinition.ObjectNode template);
    }

    // --- hooks (torn down in stop()) ---
    private final List<HookHandle> hooks = new ArrayList<>();

    public KeyboardRuAgent() {
        this(null);
    }

    KeyboardRuAgent(HostActivationBoundary hostActivationBoundary) {
        this.hostActivationBoundary = hostActivationBoundary;
    }

    @Override
    public AgentStartHandle startAsync(
            final AgentContext ctx,
            final long lifecycleGeneration,
            final AgentReadinessCallback callback) {
        if (ctx == null || callback == null || lifecycleGeneration < 0) {
            throw new IllegalArgumentException("keyboard-ru-start-input-required");
        }
        synchronized (lifecycleLock) {
            if (this.ctx != null) throw new IllegalStateException("keyboard-ru-already-started");
            this.ctx = ctx;
            this.reflect = ctx.reflect();
            stopped = false;
            readinessOutcomeClaimed = false;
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
                                    return AgentScheduler.Decision.RETRY;
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    publishReadinessOutcome(
                                            callback,
                                            false,
                                            "keyboard-ru-contract-selection-failed",
                                            failureDetails(failure));
                                    return AgentScheduler.Decision.STOP;
                                }
                                synchronized (lifecycleLock) {
                                    if (stopped) return AgentScheduler.Decision.STOP;
                                    startupInFlight = true;
                                }
                                Throwable failure = null;
                                try {
                                    activate();
                                } catch (Throwable caught) {
                                    failure = caught;
                                }
                                finishStartup(callback, failure);
                                return AgentScheduler.Decision.STOP;
                            }
                        },
                        new AgentScheduler.TaskRegistration() {
                            @Override
                            public void registered(AgentScheduler.Task task) {
                                synchronized (lifecycleLock) {
                                    if (stopped) task.cancel();
                                    else readinessTask = task;
                                }
                            }
                        },
                        new AgentScheduler.RetryCompletion() {
                            @Override
                            public void completed(
                                    AgentScheduler.Task task,
                                    AgentScheduler.CompletionReason reason) {
                                boolean timeout = false;
                                synchronized (lifecycleLock) {
                                    if (readinessTask == task) readinessTask = null;
                                    if (!stopped
                                            && !readinessOutcomeClaimed
                                            && reason
                                                    == AgentScheduler.CompletionReason.EXHAUSTED) {
                                        readinessOutcomeClaimed = true;
                                        timeout = true;
                                    }
                                }
                                if (timeout)
                                    callback.failed(
                                            "keyboard-ru-readiness-timeout", new JSONObject());
                            }
                        });
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                KeyboardRuAgent.this.stop();
            }
        };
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
        publishReadinessOutcome(
                callback,
                activationFailure == null,
                activationFailure == null ? "ready" : "keyboard-ru-start-failed",
                activationFailure == null ? new JSONObject() : failureDetails(activationFailure));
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
                    AGENT_ID, "agent.start", "initialized", "hook_count", hookCount());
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
                AgentContractFailures.rethrowIfFatal(cleanupFailure);
                failure.addSuppressed(cleanupFailure);
                cleanupComplete = false;
            }
            logFailure("agent.start", failure);
            throw failure;
        }
    }

    @Override
    public void stop() {
        AgentDiagnostics.debug(AGENT_ID, "agent.stop", "requested", "hook_count", hookCount());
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
        // Reset to English so the IME is in a consistent state without our hooks.
        synchronized (layoutLock) {
            currentLayout = KeyboardConstants.LAYOUT_EN;
            needUpdateLayout = false;
        }
        if (cacheResetPending) {
            refreshVisibleKeyboardRequired();
            cacheResetPending = false;
        }
        releaseResolvedState();
        cleanupComplete = true;
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "stopped");
    }

    private void awaitStartupDrain() {
        long deadline = System.currentTimeMillis() + 5000L;
        synchronized (lifecycleLock) {
            while (startupInFlight) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0)
                    throw new IllegalStateException("keyboard-ru-startup-cleanup-pending");
                try {
                    lifecycleLock.wait(remaining);
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(
                            "keyboard-ru-startup-cleanup-interrupted", failure);
                }
            }
        }
    }

    // --- init: resolve OEM classes, constants, template, icons ---

    private void init() {
        AgentDiagnostics.debug(AGENT_ID, "agent.initialize", "requested");
        keyboardContract = KeyboardContractRuntime.select(ctx, AGENT_ID);
        keyboardContractId = keyboardContract.id;
        oemProfile = KeyboardOemContract.russian(keyboardContract.bindings);
        KeyboardModeUtils.requireCacheResetContract(oemProfile);
        skbPoolInstance = oemProfile.invoke("pool-get-instance", null);
        inputModeSwitcherInstance =
                KeyboardContractRuntime.resolveInputModeSwitcher(keyboardContract);
        viewRefreshContract =
                KeyboardViewRefresh.resolveRequired(
                        oemProfile, inputModeSwitcherInstance, AGENT_ID);
        softKeyClass = oemProfile.type("soft-key-class");
        softKeyboardClass = oemProfile.type("soft-keyboard-class");
        keyRowClass = oemProfile.type("key-row-class");
        softKeyToggleClass = oemProfile.type("soft-key-toggle-class");
        toggleStateClass = oemProfile.type("toggle-state-class");
        whiteThemeTitle = oemProfile.staticValue("theme-white-title");

        // Stage-064 fix (discovered by the 059d positive lifecycle): the
        // completeness gate requires SIX english modes (see
        // KeyboardModeUtils.hasCompleteEnglishModes and
        // resolveEnglishModes — lower/upper/first/hkb-english plus the two
        // english symbol modes), but init() only resolved four, making the
        // gate unpassable for every lifecycle.
        englishModes =
                values(
                        "mode-english-lower",
                        "mode-english-upper",
                        "mode-english-first",
                        "mode-hkb-english",
                        "mode-symbol1-en",
                        "mode-symbol2-en");
        // Stage-064 fix (the second half of the same completeness-gate bug):
        // mode-symbol1-en/mode-symbol2-en belong to the ENGLISH set (see
        // resolveEnglishModes / hasCompleteEnglishModes=6); the neutral set
        // is the four language-unchanged modes the gate expects.
        languageNeutralModes =
                values("mode-num", "mode-number", "mode-phone-num", "mode-phone-symbol");
        chineseLanguageModes =
                values(
                        "mode-hkb-chinese",
                        "mode-chinese",
                        "mode-handwrite",
                        "mode-symbol1-cn",
                        "mode-symbol2-cn",
                        "mode-symbol1-hw",
                        "mode-symbol2-hw");
        // Remediation 2026-10-04 (R14): the stock Smiley/IVOka modes are
        // blocked explicitly — a preserved Smiley mode made getSkbLayout
        // resolve skb_smiley so the stock pool guard served the stock object
        // while the agent already declared the RU layout. Coercing them to
        // English-first at save and startup matches the working reference
        // script; the numeric/phone language-neutral modes stay allowed.
        blockedStockModes = values("mode-smiley", "mode-ivoka");
        enModeFirst = oemProfile.staticValue("mode-english-first");
        enModeSymbol1 = oemProfile.staticValue("mode-symbol1-en");
        enModeSymbol2 = oemProfile.staticValue("mode-symbol2-en");
        Context androidContext = ctx.androidContext();
        qwertyXmlId = KeyboardResources.required(androidContext, "xml", "skb_qwerty");
        englishIcon = KeyboardResources.required(androidContext, "drawable", "ime_en");
        russianIcon = KeyboardResources.required(androidContext, "drawable", "ime_pinyin");

        loadAssets();
        if (skbPoolInstance == null
                || inputModeSwitcherInstance == null
                || softKeyClass == null
                || softKeyboardClass == null
                || keyRowClass == null
                || softKeyToggleClass == null
                || toggleStateClass == null
                || qwertyXmlId == 0
                || !KeyboardModeUtils.hasCompleteEnglishModes(englishModes)
                || !KeyboardModeUtils.hasCompleteLanguageNeutralModes(languageNeutralModes)
                || !KeyboardModeUtils.hasCompleteChineseLanguageModes(chineseLanguageModes)
                || !KeyboardModeUtils.hasCompleteBlockedStockModes(blockedStockModes)
                || enModeFirst == null
                || enModeSymbol1 == null
                || enModeSymbol2 == null
                || englishIcon == null
                || russianIcon == null
                || template == null
                || qwertyToJcuken == null
                || qwertyToJcuken.isEmpty()
                || icons == null
                || icons.size() < 4
                || builder == null) {
            throw new IllegalStateException("keyboard-ru-oem-contract-incomplete");
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "agent.initialize",
                "resolved",
                "skb_pool",
                skbPoolInstance != null,
                "input_mode_switcher",
                inputModeSwitcherInstance != null,
                "soft_key",
                softKeyClass != null,
                "soft_keyboard",
                softKeyboardClass != null,
                "r_drawable",
                englishIcon != null && russianIcon != null,
                "r_xml",
                qwertyXmlId != 0);
    }

    /** Load this agent's immutable layout and icons embedded in the bundle DEX. */
    private void loadAssets() {
        AgentDiagnostics.debug(AGENT_ID, "keyboard.assets", "loading");
        template = KeyboardRuAssets.LAYOUT.root();
        qwertyToJcuken = KeyboardRuLayoutMapping.createQwertyToJcuken(template);

        JSONObject iconConfig = parseEmbeddedJson(KeyboardRuAssets.ICONS_JSON, "icons");
        Context androidContext = ctx.androidContext();
        icons =
                new KeyboardDrawableFactory(reflect, AGENT_ID)
                        .createDrawableIcons(
                                iconConfig,
                                androidContext,
                                new String[] {
                                    KeyboardConstants.EN_INPUT_METHOD_NAME,
                                    KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME,
                                    KeyboardConstants.RU_INPUT_METHOD_NAME,
                                    KeyboardConstants.RU_INPUT_METHOD_WHITE_NAME,
                                });

        Object themeManagerInstance = null;
        if (themeManagerCls() != null && androidContext != null) {
            themeManagerInstance = oemProfile.invoke("theme-get-instance", null, androidContext);
        }
        builder =
                new KeyboardRuBuilder(
                        oemProfile,
                        AGENT_ID,
                        skbPoolInstance,
                        inputModeSwitcherInstance,
                        icons,
                        whiteThemeTitle,
                        themeManagerInstance);
        AgentDiagnostics.debug(
                AGENT_ID,
                "keyboard.assets",
                "loaded",
                "mapping_size",
                qwertyToJcuken == null ? 0 : qwertyToJcuken.size(),
                "icon_count",
                icons == null ? 0 : icons.size(),
                "theme_manager",
                themeManagerInstance != null);
    }

    private static JSONObject parseEmbeddedJson(String json, String resourceName) {
        try {
            return new JSONObject(json);
        } catch (org.json.JSONException failure) {
            throw new IllegalStateException("invalid embedded keyboard " + resourceName, failure);
        }
    }

    private Class<?> themeManagerCls() {
        return oemProfile.type("theme-manager-class");
    }

    private Object[] values(String... keys) {
        Object[] values = new Object[keys.length];
        for (int i = 0; i < keys.length; i++) values[i] = oemProfile.staticValue(keys[i]);
        return values;
    }

    // --- hook installation ---

    private void installHooks() {
        if (hostActivationBoundary == null
                ? !keyboardContract.revalidateSameContract()
                : !hostActivationBoundary.current()) {
            throw new IllegalStateException("keyboard-ru-contract-changed-before-hooks");
        }
        HookEngine hooker = ctx.hooker();
        AgentDiagnostics.debug(AGENT_ID, "hook.install", "requested");
        installGetSoftKeyboardHook(hooker);
        installSwitchModeForUserKeyHook(hooker);
        installSaveInputModeHook(hooker);
        installResponseSoftKeyEventHook(hooker);
        installUpdateInputModeHook(hooker);
        installProcessKeyHook(hooker);
        installSwitchQwertyModeHook(hooker);
        installEnableToggleStatesHook(hooker);
        installLoadKeyboardHook(hooker);
        installGetKeyLabelHook(hooker);
        if (installedHookCount() != REQUIRED_HOOK_COUNT) {
            throw new IllegalStateException("keyboard-ru-required-hook-profile-incomplete");
        }
        AgentDiagnostics.debug(AGENT_ID, "hook.install", "complete", "hook_count", hookCount());
    }

    private void addHook(HookEngine hooker, Object method, HookMethod callback) {
        if (method == null) {
            throw new IllegalStateException("keyboard-ru-required-hook-target-missing");
        }
        AgentDiagnostics.debug(AGENT_ID, "hook.install", "attempting", "target", method.toString());
        HookHandle u = hooker.hook((Method) method, fenced(callback));
        if (!u.installed()) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "hook.install",
                    "not-installed",
                    "target",
                    method.toString(),
                    "error_type",
                    "hook-not-installed",
                    "error_message",
                    "Hook engine did not install the requested target",
                    "stack",
                    "no-frames");
        } else {
            AgentDiagnostics.debug(
                    AGENT_ID, "hook.install", "installed", "target", method.toString());
        }
        synchronized (hooks) {
            hooks.add(u);
        }
        if (!u.installed()) {
            throw new IllegalStateException("keyboard-ru-required-hook-not-installed");
        }
    }

    private HookMethod fenced(final HookMethod delegate) {
        return new HookMethod() {
            @Override
            protected void before(HookParam p) {
                AgentCallbackFence.Ticket ticket = callbackFence.enter();
                if (ticket == null) return;
                try {
                    delegate.dispatchBefore(p);
                } catch (Throwable failure) {
                    failTerminalCallback("hook.before", failure);
                } finally {
                    ticket.close();
                }
            }

            @Override
            protected void after(HookParam p) {
                AgentCallbackFence.Ticket ticket = callbackFence.enter();
                if (ticket == null) return;
                try {
                    delegate.dispatchAfter(p);
                } catch (Throwable failure) {
                    failTerminalCallback("hook.after", failure);
                } finally {
                    ticket.close();
                }
            }
        };
    }

    /** SkbPool.getSoftKeyboard(int,int,int,int,Context). */
    private void installGetSoftKeyboardHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.getSoftKeyboard,
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) {
                        try {
                            handleGetSoftKeyboard(p);
                        } catch (Throwable failure) {
                            failTerminalCallback("keyboard.resolve", failure);
                        }
                    }
                });
    }

    void handleGetSoftKeyboard(HookParam p) {
        synchronized (layoutLock) {
            if (!running) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.resolve", "skipped-stopped");
                return;
            }
            if (!KeyboardConstants.LAYOUT_RU.equals(currentLayout)) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "keyboard.resolve",
                        "stock-pass-through",
                        "layout",
                        currentLayout);
                return;
            }

            Integer cacheId = p.arg(0);
            Integer xmlId = p.arg(1);
            if (!isQwertyXml(xmlId)) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "keyboard.resolve",
                        "stock-pass-through-non-qwerty",
                        "xml_id",
                        xmlId);
                return;
            }
            Integer width = p.arg(2);
            Integer height = p.arg(3);
            Context context = p.arg(4);
            Object receiver = p.thiz();

            Object keyboard = getKeyboardFromCache(receiver, xmlId.intValue());
            if (keyboard == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "keyboard.resolve",
                        "building-russian",
                        "requested_cache_id",
                        cacheId,
                        "xml_id",
                        xmlId,
                        "width",
                        width,
                        "height",
                        height);
                keyboard =
                        builder.buildRussianKeyboard(
                                xmlId == null ? 0 : xmlId,
                                context,
                                width == null ? 0 : width,
                                height == null ? 0 : height,
                                template);
                if (keyboard != null) {
                    oemProfile.invoke(
                            "keyboard-set-cache-id", keyboard, KeyboardConstants.KEYBOARD_CACHE_ID);
                    Object softKeyboards = oemProfile.get("pool-soft-keyboards", receiver);
                    if (softKeyboards instanceof List) {
                        ((List<Object>) softKeyboards).add(keyboard);
                        AgentDiagnostics.debug(
                                AGENT_ID,
                                "keyboard.cache",
                                "stored",
                                "cache_id",
                                KeyboardConstants.KEYBOARD_CACHE_ID);
                    } else {
                        AgentDiagnostics.debug(AGENT_ID, "keyboard.cache", "skipped-missing-list");
                    }
                }
            } else {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "keyboard.cache",
                        "reused",
                        "cache_id",
                        KeyboardConstants.KEYBOARD_CACHE_ID,
                        "width",
                        width,
                        "height",
                        height);
                oemProfile.invoke(
                        "keyboard-set-core-size",
                        keyboard,
                        width == null ? 0 : width,
                        height == null ? 0 : height);
                oemProfile.invoke("keyboard-set-newly-loaded", keyboard, false);
            }

            if (keyboard == null) {
                rollbackRussianBuildFailure();
                return;
            }

            reconcileKeyboardToggleStates(keyboard);
            p.setResult(keyboard);
            AgentDiagnostics.debug(AGENT_ID, "keyboard.resolve", "russian-returned");
        }
    }

    /**
     * Fail atomically to stock English before the original SkbPool method may return QWERTY.
     * Holding layoutLock through build and rollback prevents processKey from observing RU while the
     * visible fallback keyboard is stock.
     */
    private void rollbackRussianBuildFailure() {
        currentLayout = KeyboardConstants.LAYOUT_EN;
        needUpdateLayout = false;
        oemProfile.set("switcher-input-icon", inputModeSwitcherInstance, englishIcon);
        AgentDiagnostics.error(
                AGENT_ID,
                "keyboard.resolve",
                "build-failed-stock-english",
                "layout",
                currentLayout,
                "english_icon",
                englishIcon != null);
        failTerminalCallback(
                "keyboard.resolve",
                new IllegalStateException("keyboard-ru-russian-build-unavailable"));
    }

    /** Find the cached Russian keyboard (cacheId = KEYBOARD_CACHE_ID) on the SkbPool. */
    @SuppressWarnings("unchecked")
    private Object getKeyboardFromCache(Object skbPool, int requestedXmlId) {
        Object softKeyboards = oemProfile.get("pool-soft-keyboards", skbPool);
        if (!(softKeyboards instanceof List)) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.cache", "unavailable");
            return null;
        }
        for (Object kb : (List<Object>) softKeyboards) {
            Integer cacheId = (Integer) oemProfile.invoke("keyboard-get-cache-id", kb);
            Integer xmlId = (Integer) oemProfile.invoke("keyboard-get-xml-id", kb);
            if (KeyboardLayoutPolicy.isMatchingRussianCache(cacheId, xmlId, requestedXmlId)) {
                return kb;
            }
        }
        return null;
    }

    private void reconcileKeyboardToggleStates(Object keyboard) {
        if (inputModeSwitcherInstance == null) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.toggle-state", "skipped-no-switcher");
            return;
        }
        Object cnCand = oemProfile.invoke("switcher-cn-candidate-state", inputModeSwitcherInstance);
        Object toggleStates =
                oemProfile.invoke("switcher-get-toggle-states", inputModeSwitcherInstance);
        if (cnCand != null) oemProfile.invoke("keyboard-disable-toggle", keyboard, cnCand, false);
        if (toggleStates != null)
            oemProfile.invoke("keyboard-enable-toggle", keyboard, toggleStates);
        AgentDiagnostics.debug(
                AGENT_ID,
                "keyboard.toggle-state",
                "reconciled",
                "cn_candidate",
                cnCand != null,
                "toggle_states",
                toggleStates != null);
    }

    /** InputModeSwitcher.switchModeForUserKey(int, boolean). */
    private void installSwitchModeForUserKeyHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.switchModeForUserKey,
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) {
                        try {
                            Object handled = handleSwitchModeForUserKey(p);
                            if (handled != null) p.setResult(handled);
                        } catch (Throwable failure) {
                            failTerminalCallback("layout.switch", failure);
                        }
                    }
                });
    }

    /** Returns the icon to short-circuit with, or null to let the OEM original run. */
    Object handleSwitchModeForUserKey(HookParam p) {
        synchronized (layoutLock) {
            if (!running) {
                AgentDiagnostics.debug(AGENT_ID, "layout.switch", "skipped-stopped");
                return null;
            }
            Integer code = p.arg(0);
            if (code == null) {
                AgentDiagnostics.debug(AGENT_ID, "layout.switch", "stock-pass-through-null-code");
                return null;
            }
            if (code.intValue() == KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH
                    && Boolean.TRUE.equals(activationLanguageSwitchBypass.get())) {
                AgentDiagnostics.debug(
                        AGENT_ID, "layout.switch", "activation-oem-pass-through", "key_code", code);
                return null;
            }
            Object receiver = p.thiz();
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "layout.switch",
                    "key-observed",
                    "key_code",
                    code,
                    "layout",
                    currentLayout);

            if (code == KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH) {
                Object inputMode = oemProfile.get("switcher-input-mode", receiver);
                if (inputMode != null
                        && (inputMode.equals(enModeSymbol1) || inputMode.equals(enModeSymbol2))) {
                    // In a symbol layout, the globe key returns to English (OEM behavior).
                    currentLayout = KeyboardConstants.LAYOUT_EN;
                    needUpdateLayout = true;
                    AgentDiagnostics.info(
                            AGENT_ID,
                            "layout.switch",
                            "symbol-to-english",
                            "layout",
                            currentLayout);
                    return null;
                }
                // Toggle EN <-> RU.
                String oldLayout = currentLayout;
                currentLayout =
                        KeyboardConstants.LAYOUT_EN.equals(currentLayout)
                                ? KeyboardConstants.LAYOUT_RU
                                : KeyboardConstants.LAYOUT_EN;
                Object newIcon =
                        KeyboardConstants.LAYOUT_RU.equals(currentLayout)
                                ? russianIcon
                                : englishIcon;
                oemProfile.set("switcher-input-icon", receiver, newIcon);
                needUpdateLayout = !currentLayout.equals(oldLayout);
                AgentDiagnostics.info(
                        AGENT_ID,
                        "layout.switch",
                        "selected",
                        "previous_layout",
                        oldLayout,
                        "layout",
                        currentLayout,
                        "icon_resolved",
                        newIcon != null,
                        "update_required",
                        needUpdateLayout);
                return newIcon;
            } else if (code == KeyboardConstants.KEY_CODE_SYMBOL_SWITCH) {
                String oldLayout = currentLayout;
                currentLayout = KeyboardConstants.LAYOUT_EN;
                // Remediation 2026-10-04: the working reference script
                // recomputes needUpdateLayout = oldLayout !== currentLayout
                // after every pass-through action; leaving the flag unset when
                // the -3 key moved an internal RU session back to EN kept the
                // pending layout update at false, so the response-after
                // refresh never ran when the OEM original did not change the
                // mode itself.
                needUpdateLayout = !currentLayout.equals(oldLayout);
                AgentDiagnostics.info(
                        AGENT_ID,
                        "layout.switch",
                        "symbol-selected",
                        "previous_layout",
                        oldLayout,
                        "layout",
                        currentLayout,
                        "update_required",
                        needUpdateLayout);
            } else if (code == KeyboardConstants.KEY_CODE_VOICE_INPUT) {
                AgentDiagnostics.info(
                        AGENT_ID, "voice.input", "unavailable", "layout", currentLayout);
                showVoiceUnavailableToast(receiver);
                return oemProfile.get("switcher-input-icon", receiver);
            } else {
                AgentDiagnostics.debug(
                        AGENT_ID, "layout.switch", "stock-pass-through", "key_code", code);
            }
            return null;
        }
    }

    private void showVoiceUnavailableToast(Object receiver) {
        try {
            Object imeService = oemProfile.get("switcher-ime-service", receiver);
            String message =
                    KeyboardConstants.LAYOUT_RU.equals(currentLayout)
                            ? "Голосовой ввод недоступен для русского языка."
                            : "Voice input is not available for English.";
            // QGToast.makeText(context, text, duration).show()
            Object toastObj =
                    oemProfile.invoke(
                            "toast-make-text", null, imeService, message, Integer.valueOf(2));
            if (toastObj != null) {
                oemProfile.invoke("dialog-show", toastObj);
                AgentDiagnostics.debug(AGENT_ID, "voice.toast", "shown", "layout", currentLayout);
            } else {
                AgentDiagnostics.debug(AGENT_ID, "voice.toast", "skipped-not-created");
            }
        } catch (Throwable failure) {
            failTerminalCallback("voice.toast", failure);
        }
    }

    /** InputModeSwitcher.saveInputMode(int). */
    private void installSaveInputModeHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.saveInputMode,
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) {
                        try {
                            handleSaveInputMode(p);
                        } catch (Throwable failure) {
                            failTerminalCallback("input-mode.save", failure);
                        }
                    }
                });
    }

    void handleSaveInputMode(HookParam p) {
        if (!running) return;
        Integer mode = p.arg(0);
        if (mode == null) {
            AgentDiagnostics.debug(AGENT_ID, "input-mode.save", "skipped-null-mode");
            return;
        }
        if (KeyboardModeUtils.isEnglishMode(mode, englishModes)) {
            AgentDiagnostics.debug(AGENT_ID, "input-mode.save", "english-preserved", "mode", mode);
            return;
        }
        if (KeyboardModeUtils.isLanguageNeutralMode(mode, languageNeutralModes)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "input-mode.save", "language-neutral-preserved", "mode", mode);
            return;
        }
        if (!KeyboardModeUtils.isChineseLanguageMode(mode, chineseLanguageModes)
                && !KeyboardModeUtils.isBlockedStockMode(mode, blockedStockModes)) {
            AgentDiagnostics.debug(AGENT_ID, "input-mode.save", "other-preserved", "mode", mode);
            return;
        }
        Object[] args = p.args();
        if (args == null || args.length <= 1) {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "input-mode.save",
                    "skipped-missing-arguments",
                    "requested_mode",
                    mode);
            return;
        }
        args[1] = enModeFirst;
        AgentDiagnostics.debug(
                AGENT_ID,
                "input-mode.save",
                "coerced-to-english",
                "requested_mode",
                mode,
                "saved_mode",
                enModeFirst);
    }

    void coerceCurrentModeToEnglish() {
        Object before = oemProfile.invoke("switcher-get-input-mode", inputModeSwitcherInstance);
        if (!KeyboardModeUtils.isChineseLanguageMode(before, chineseLanguageModes)
                && !KeyboardModeUtils.isBlockedStockMode(before, blockedStockModes)) return;
        // The already-installed -2 hook owns user EN/RU switching. Suppress it
        // only for this synchronous activation call so the OEM method runs and
        // reaches the installed saveInputMode hook. ThreadLocal avoids bypassing
        // a concurrent user event, and finally prevents retry-state leakage.
        activationLanguageSwitchBypass.set(Boolean.TRUE);
        try {
            oemProfile.invoke(
                    "switch-mode-for-user-key",
                    inputModeSwitcherInstance,
                    KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH,
                    false);
        } finally {
            activationLanguageSwitchBypass.remove();
        }
        Object after = oemProfile.invoke("switcher-get-input-mode", inputModeSwitcherInstance);
        if (KeyboardModeUtils.isBlockedStockMode(after, blockedStockModes)) {
            // Remediation review round 2 (R16): the retained OEM -2 branch
            // (DEX 003f..00b2) has no IVOka entry — it resolves requested=0
            // and the common tail (01fa..01fc) skips saveInputMode, so the
            // language key leaves IVOka untouched and the postcondition below
            // would abort activation. A blocked stock mode must not survive
            // startup, so drive the same OEM persistence tail the -2 dispatch
            // ends with (DEX 01fd): saveInputMode(enModeFirst). The installed
            // save hook keeps English modes untouched, and the numeric/phone
            // language-neutral policy is not involved here.
            oemProfile.invoke("save-input-mode", inputModeSwitcherInstance, enModeFirst);
            after = oemProfile.invoke("switcher-get-input-mode", inputModeSwitcherInstance);
        }
        if (!KeyboardModeUtils.isEnglishMode(after, englishModes)) {
            throw new IllegalStateException("keyboard-ru-current-mode-not-coerced");
        }
        AgentDiagnostics.info(AGENT_ID, "input-mode.current", "coerced-to-english");
    }

    /** QingganIME.responseSoftKeyEvent(SoftKey). */
    private void installResponseSoftKeyEventHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.responseSoftKeyEvent,
                new HookMethod() {
                    @Override
                    protected void after(HookParam p) {
                        try {
                            handleResponseSoftKeyEvent(p);
                        } catch (Throwable failure) {
                            failTerminalCallback("soft-key.response", failure);
                        }
                    }
                });
    }

    private void handleResponseSoftKeyEvent(HookParam p) {
        if (!running) {
            AgentDiagnostics.debug(AGENT_ID, "soft-key.response", "skipped-stopped");
            return;
        }
        if (needUpdateLayout) {
            Object skbContainer = oemProfile.get("ime-skb-container", p.thiz());
            oemProfile.invoke("container-update-input-mode", skbContainer);
            AgentDiagnostics.debug(AGENT_ID, "soft-key.response", "input-mode-update-requested");
            return;
        }
        if (!KeyboardConstants.LAYOUT_RU.equals(currentLayout)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "soft-key.response", "stock-pass-through", "layout", currentLayout);
            return;
        }
        Object softKey = p.arg(0);
        if (softKey == null) {
            AgentDiagnostics.debug(AGENT_ID, "soft-key.response", "skipped-null-key");
            return;
        }
        Integer keyCode = (Integer) oemProfile.invoke("soft-key-get-key-code", softKey);
        if (keyCode == null) {
            AgentDiagnostics.debug(AGENT_ID, "soft-key.response", "skipped-null-key-code");
            return;
        }
        Object inputModeSwitcher = oemProfile.get("ime-input-mode-switcher", p.thiz());
        Object isQwertyFirst = oemProfile.invoke("switcher-is-qwerty-first", inputModeSwitcher);
        if (!Boolean.TRUE.equals(isQwertyFirst)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "soft-key.response", "skipped-not-first-qwerty", "key_code", keyCode);
            return;
        }
        if (KeyboardConstants.isRussianKeyCode(keyCode)) {
            oemProfile.invoke("switch-mode-for-user-key", inputModeSwitcher, -1, true);
            oemProfile.invoke("ime-reset-idle", p.thiz(), false);
            Object skbContainer = oemProfile.get("ime-skb-container", p.thiz());
            oemProfile.invoke("container-update-input-mode", skbContainer);
            AgentDiagnostics.debug(
                    AGENT_ID, "soft-key.response", "russian-mode-reconciled", "key_code", keyCode);
        } else {
            AgentDiagnostics.debug(
                    AGENT_ID, "soft-key.response", "no-reconcile-required", "key_code", keyCode);
        }
    }

    /** SkbContainer.updateInputMode(). */
    private void installUpdateInputModeHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.updateInputMode,
                new HookMethod() {
                    @Override
                    protected void after(HookParam p) {
                        try {
                            if (running && needUpdateLayout) {
                                oemProfile.invoke("container-update-layout", p.thiz());
                                needUpdateLayout = false;
                                AgentDiagnostics.debug(AGENT_ID, "layout.update", "applied");
                            } else {
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "layout.update",
                                        "skipped",
                                        "running",
                                        running,
                                        "update_required",
                                        needUpdateLayout);
                            }
                        } catch (Throwable failure) {
                            failTerminalCallback("layout.update", failure);
                        }
                    }
                });
    }

    /** EnglishInputProcessor.processKey(ic, event, isShift, commit). */
    private void installProcessKeyHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.processKey,
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) {
                        try {
                            handleProcessKey(p);
                        } catch (Throwable failure) {
                            failTerminalCallback("key.process", failure);
                        }
                    }
                });
    }

    void handleProcessKey(HookParam p) {
        synchronized (layoutLock) {
            if (!running || !KeyboardConstants.LAYOUT_RU.equals(currentLayout)) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "key.process",
                        "stock-pass-through",
                        "running",
                        running,
                        "layout",
                        currentLayout);
                return;
            }
            Object[] args = p.args();
            Object ic = args.length > 1 ? args[1] : null;
            Object event = args.length > 2 ? args[2] : null;
            Boolean isShift = args.length > 3 ? (Boolean) args[3] : null;
            Boolean commit = args.length > 4 ? (Boolean) args[4] : null;
            if (ic == null) {
                // The OEM method returns false for a null InputConnection. Leave
                // the callback untouched so the stock method owns that result.
                AgentDiagnostics.debug(
                        AGENT_ID, "key.process", "stock-pass-through-null-input-connection");
                return;
            }
            if (event == null) {
                AgentDiagnostics.debug(AGENT_ID, "key.process", "stock-pass-through-null-event");
                return;
            }

            Integer keyCode = (Integer) reflect.call(event, "getKeyCode");
            if (keyCode == null) {
                AgentDiagnostics.debug(AGENT_ID, "key.process", "stock-pass-through-null-code");
                return;
            }
            if (KeyboardRuLayoutMapping.resolveKeyChar(keyCode.intValue(), qwertyToJcuken)
                    == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "key.process",
                        "stock-pass-through-unmapped",
                        "key_code",
                        keyCode);
                return;
            }
            // The OEM processor performs this query for mapped keys before it
            // commits text even though it does not consume the returned text.
            reflect.call(ic, "getTextBeforeCursor", Integer.valueOf(2), Integer.valueOf(0));
            Integer previousKeyCode = (Integer) oemProfile.get("processor-last-key-code", p.thiz());
            boolean softUpper = isShift != null && isShift.booleanValue();
            KeyboardRuKeyDecision.Result decision =
                    KeyboardRuKeyDecision.resolve(
                            qwertyToJcuken,
                            keyCode,
                            true,
                            softUpper,
                            previousKeyCode,
                            commit != null && commit.booleanValue());
            if (!decision.handled) {
                throw new IllegalStateException("mapped-key-decision-not-handled");
            }

            if (decision.commitText != null) {
                String text = decision.commitText;
                reflect.call(ic, "commitText", text, Integer.valueOf(text.length()));
                p.setResult(Boolean.TRUE);
                if (decision.updateLastKeyCode) {
                    oemProfile.set("processor-last-key-code", p.thiz(), keyCode);
                }
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "key.process",
                        "text-committed",
                        "key_code",
                        keyCode,
                        "upper",
                        softUpper || previousKeyCode != null && previousKeyCode.intValue() == 59);
            } else {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "key.process",
                        "handled-without-commit",
                        "key_code",
                        keyCode,
                        "upper",
                        softUpper || previousKeyCode != null && previousKeyCode.intValue() == 59);
                p.setResult(Boolean.TRUE);
            }
        }
    }

    /** SoftKeyboard.switchQwertyMode(int, boolean). */
    private void installSwitchQwertyModeHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.switchQwertyMode,
                new HookMethod() {
                    @Override
                    protected void after(HookParam p) {
                        try {
                            if (!running || !KeyboardConstants.LAYOUT_RU.equals(currentLayout)) {
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "keyboard.case",
                                        "skipped",
                                        "running",
                                        running,
                                        "layout",
                                        currentLayout);
                                return;
                            }
                            Boolean isUpper = p.arg(1);
                            Object keyRows = oemProfile.get("keyboard-key-rows", p.thiz());
                            switchSoftKeyMode(keyRows, isUpper != null && isUpper);
                            AgentDiagnostics.debug(
                                    AGENT_ID,
                                    "keyboard.case",
                                    "qwerty-mode-applied",
                                    "upper",
                                    isUpper != null && isUpper);
                        } catch (Throwable failure) {
                            failTerminalCallback("keyboard.case", failure);
                        }
                    }
                });
    }

    /** SoftKeyboard.enableToggleStates(...). */
    private void installEnableToggleStatesHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.enableToggleStates,
                new HookMethod() {
                    @Override
                    protected void after(HookParam p) {
                        try {
                            if (!running || !KeyboardConstants.LAYOUT_RU.equals(currentLayout)) {
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "keyboard.case",
                                        "toggle-state-skipped",
                                        "running",
                                        running,
                                        "layout",
                                        currentLayout);
                                return;
                            }
                            Object isUpperObj =
                                    oemProfile.get("keyboard-is-qwerty-upper", p.thiz());
                            boolean isUpper = Boolean.TRUE.equals(isUpperObj);
                            Object keyRows = oemProfile.get("keyboard-key-rows", p.thiz());
                            switchSoftKeyMode(keyRows, isUpper);
                            AgentDiagnostics.debug(
                                    AGENT_ID,
                                    "keyboard.case",
                                    "toggle-state-applied",
                                    "upper",
                                    isUpper);
                        } catch (Throwable failure) {
                            failTerminalCallback("keyboard.case", failure);
                        }
                    }
                });
    }

    /** Change case of every Russian/English letter key in the rows. */
    @SuppressWarnings("unchecked")
    private void switchSoftKeyMode(Object keyRows, boolean isUpper) {
        if (!(keyRows instanceof List)) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.case", "skipped-missing-rows");
            return;
        }
        int changed = 0;
        for (Object row : (List<Object>) keyRows) {
            Object softKeys = oemProfile.get("key-row-soft-keys", row);
            if (!(softKeys instanceof List)) continue;
            for (Object softKey : (List<Object>) softKeys) {
                Integer keyCode = (Integer) oemProfile.invoke("soft-key-get-key-code", softKey);
                if (keyCode == null || !KeyboardConstants.isLetterKeyCode(keyCode)) continue;
                oemProfile.invoke("soft-key-change-case", softKey, isUpper);
                changed++;
            }
        }
        AgentDiagnostics.debug(
                AGENT_ID, "keyboard.case", "keys-updated", "upper", isUpper, "key_count", changed);
    }

    /** XmlKeyboardLoader.loadKeyboard(int, int, int) — swap EN/RU language icons. */
    private void installLoadKeyboardHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.loadKeyboard,
                new HookMethod() {
                    @Override
                    protected void after(HookParam p) {
                        try {
                            handleLoadKeyboard(p);
                        } catch (Throwable failure) {
                            failTerminalCallback("keyboard.icons", failure);
                        }
                    }
                });
    }

    @SuppressWarnings("unchecked")
    private void handleLoadKeyboard(HookParam p) {
        if (!running) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.icons", "skipped-stopped");
            return;
        }
        Integer xmlId = p.arg(0);
        if (xmlId == null) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.icons", "skipped-null-xml");
            return;
        }
        // Only the QWERTY layouts are repainted.
        if (!isQwertyXml(xmlId)) {
            AgentDiagnostics.debug(
                    AGENT_ID, "keyboard.icons", "skipped-non-qwerty", "xml_id", xmlId);
            return;
        }
        Object softKeyboard = p.result();
        if (softKeyboard == null) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.icons", "skipped-null-keyboard");
            return;
        }
        Object keyRowsObj = oemProfile.get("keyboard-key-rows", softKeyboard);
        if (!(keyRowsObj instanceof List)) {
            AgentDiagnostics.debug(AGENT_ID, "keyboard.icons", "skipped-missing-rows");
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
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "keyboard.icons",
                    "skipped-missing-icon",
                    "white_theme",
                    isWhiteTheme);
            return;
        }

        int repainted = 0;
        for (Object row : (List<Object>) keyRowsObj) {
            Object softKeys = oemProfile.get("key-row-soft-keys", row);
            if (!(softKeys instanceof List)) continue;
            for (Object softKey : (List<Object>) softKeys) {
                if (softKey == null) continue;
                if (!isSoftKeyToggle(softKey)) continue;
                Integer keyCode = (Integer) oemProfile.invoke("soft-key-get-key-code", softKey);
                if (keyCode == null || keyCode != KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH)
                    continue;
                repaintToggleStates(softKey, keyIcon);
                repainted++;
            }
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "keyboard.icons",
                "repainted",
                "white_theme",
                isWhiteTheme,
                "key_count",
                repainted);
    }

    private boolean isSoftKeyToggle(Object softKey) {
        return softKeyToggleClass != null && softKeyToggleClass.isInstance(softKey);
    }

    private void repaintToggleStates(Object softKeyToggle, Object keyIcon) {
        Object state = oemProfile.get("toggle-state", softKeyToggle);
        IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();
        while (state != null && visited.size() < 32 && visited.put(state, Boolean.TRUE) == null) {
            oemProfile.set("toggle-state-key-icon", state, keyIcon);
            Object next = oemProfile.get("toggle-state-next", state);
            if (next == null || next == state) break;
            state = next;
        }
    }

    private boolean isQwertyXml(Integer xmlId) {
        return KeyboardLayoutPolicy.isQwerty(xmlId, qwertyXmlId, null);
    }

    private boolean isCurrentThemeWhite() {
        try {
            if (whiteThemeTitle == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "missing-white-title");
                return false;
            }
            Class<?> themeManager = themeManagerCls();
            if (themeManager == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "missing-manager");
                return false;
            }
            Context context = ctx.androidContext();
            if (context == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "missing-context");
                return false;
            }
            Object instance = oemProfile.invoke("theme-get-instance", null, context);
            if (instance == null) {
                AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "missing-instance");
                return false;
            }
            Object current = oemProfile.invoke("theme-current-title", instance);
            boolean white = whiteThemeTitle.equals(current);
            AgentDiagnostics.debug(AGENT_ID, "keyboard.theme", "resolved", "white_theme", white);
            return white;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            throw new IllegalStateException("keyboard-ru-theme-resolution-failed", failure);
        }
    }

    /** SoftKeyToggle.getKeyLabel() — fix the Enter label in Russian mode. */
    private void installGetKeyLabelHook(HookEngine hooker) {
        addHook(
                hooker,
                oemProfile.getKeyLabel,
                new HookMethod() {
                    @Override
                    protected void before(HookParam p) {
                        try {
                            if (!running || !KeyboardConstants.LAYOUT_RU.equals(currentLayout)) {
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "key-label.resolve",
                                        "stock-pass-through",
                                        "running",
                                        running,
                                        "layout",
                                        currentLayout);
                                return;
                            }
                            Integer keyCode =
                                    (Integer) oemProfile.get("soft-key-key-code", p.thiz());
                            if (keyCode == null || keyCode != KeyboardConstants.KEY_CODE_ENTER) {
                                AgentDiagnostics.debug(
                                        AGENT_ID,
                                        "key-label.resolve",
                                        "stock-pass-through",
                                        "key_code",
                                        keyCode);
                                return;
                            }
                            Object toggleState = oemProfile.invoke("toggle-get-state", p.thiz());
                            if (toggleState == null) {
                                AgentDiagnostics.debug(
                                        AGENT_ID, "key-label.resolve", "missing-toggle-state");
                                return;
                            }
                            Object label = oemProfile.get("toggle-state-key-label", toggleState);
                            if (label instanceof String) {
                                p.setResult(label);
                                AgentDiagnostics.debug(
                                        AGENT_ID, "key-label.resolve", "enter-label-returned");
                            } else {
                                AgentDiagnostics.debug(
                                        AGENT_ID, "key-label.resolve", "missing-enter-label");
                            }
                        } catch (Throwable failure) {
                            failTerminalCallback("key-label.resolve", failure);
                        }
                    }
                });
    }

    // --- helpers ---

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
        skbPoolInstance = null;
        inputModeSwitcherInstance = null;
        softKeyClass = null;
        softKeyboardClass = null;
        keyRowClass = null;
        softKeyToggleClass = null;
        toggleStateClass = null;
        qwertyXmlId = 0;
        whiteThemeTitle = null;
        englishModes = null;
        languageNeutralModes = null;
        chineseLanguageModes = null;
        blockedStockModes = null;
        enModeFirst = null;
        enModeSymbol1 = null;
        enModeSymbol2 = null;
        englishIcon = null;
        russianIcon = null;
        viewRefreshContract = null;
        oemProfile = null;
        keyboardContractId = null;
        if (keyboardContract != null) keyboardContract.close();
        keyboardContract = null;
        template = null;
        icons = null;
        qwertyToJcuken = null;
        builder = null;
        ctx = null;
        reflect = null;
    }

    private static void logFailure(String event, Throwable failure) {
        AgentDiagnostics.error(
                AGENT_ID,
                event,
                "failed",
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
            // Optional bounded diagnostics.
        }
        return details;
    }

    /** Disable semantic mutation before asynchronously publishing this lifecycle's terminal fault. */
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
        logFailure(event, failure);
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
        owner.reportTerminalFault("keyboard-ru-callback", "keyboard-ru-callback-failed", details);
    }
}
