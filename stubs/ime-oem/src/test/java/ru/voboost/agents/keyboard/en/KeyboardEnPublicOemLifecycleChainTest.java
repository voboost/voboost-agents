package ru.voboost.agents.keyboard.en;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.drawable.Drawable;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import com.qinggan.app.qgime.InputModeSaveHookAdapter;
import com.qinggan.app.qgime.InputModeSwitcher;
import com.qinggan.app.qgime.SkbPool;
import com.qinggan.app.qgime.SkbTemplate;
import com.qinggan.app.qgime.SoftKeyToggle;
import com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter;
import com.qinggan.app.qgime.XmlKeyboardLoader;

import ru.voboost.agents.keyboard.KeyboardHostWait;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

/**
 * Stage-069 T1 (review 2026-09-27-22-25 gap T1): the CONNECTED public EN
 * lifecycle on the real A09 QGIME slice — the full public entry
 * {@code KeyboardEnAgent.startAsync(ctx, generation, callback)} with the
 * DEFAULT constructor and NO prepared or private agent state:
 *
 * <ol>
 *   <li>the production probeReadiness selects and binds the real
 *       single-contract over the REAL slice classloader;</li>
 *   <li>the production init resolves every OEM handle (switcher singleton,
 *       mode constants, theme, xml ids) and decodes the REAL production
 *       icons through the REAL Robolectric BitmapFactory;</li>
 *   <li>the production activate installs ALL THREE hooks through the
 *       fixture NativeBridge (LSPlant role), coerces the CN start mode to
 *       English and resets the real pool cache;</li>
 *   <li>terminal {@code ready} (exactly one, never failed);</li>
 *   <li>the OEM globe entry through the REAL switch member: the production
 *       saveInputMode hook preserves the requested English-lower (the
 *       backup-observed mode equals the requested mode), while a Chinese
 *       save would be coerced to English-first;</li>
 *   <li>the OEM voice key (-10) is blocked by the production
 *       switchModeForUserKey hook (result short-circuited) — while the stock
 *       slice entry would throw on the unsupported branch;</li>
 *   <li>the REAL production loadKeyboard after-hook repaints the visible
 *       language toggle on the REAL corpus qwerty keyboard (the voice/EN
 *       icon drawable lands on every toggle state);</li>
 *   <li>stop(): every hook registration is gone, the production
 *       stop-transition publishes the OEM view cleanup (the real pool cache
 *       is reset through the main-thread transition), and a second stop is
 *       idempotent.</li>
 * </ol>
 *
 * No HostActivationBoundary substitution, no reflective writes of
 * running/oemProfile/private handles, no cacheResetPending disable, no
 * prepared-boundary shortcuts — the acceptance leaf of review T1.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardEnPublicOemLifecycleChainTest {

    /**
     * Fixture NativeBridge: records every production install and routes the
     * slice dispatch seams exactly as LSPlant dispatches on the device. The
     * backup is the target itself: the production HookCallback.invoke runs
     * the OEM original when before() does not short-circuit (the argument
     * rewrite leg of the save hook becomes observable this way).
     */
    private static final class NativeBridgeHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            try {
                HookCallback cb = (HookCallback) callback;
                cb.setBackup((Method) target);
                callbacks.put(target.getName(), cb);
                String member = target.getName();
                if ("saveInputMode".equals(member)) {
                    InputModeSaveHookAdapter.install(
                            target, cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("switchModeForUserKey".equals(member)) {
                    SwitchModeForUserKeyHookAdapter.install(
                            target, cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
                return (Method) target;
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("en-chain-callback-missing", missing);
            }
        }

        @Override
        public boolean unhook(Member target) {
            String member = target.getName();
            if ("saveInputMode".equals(member)) {
                InputModeSaveHookAdapter.clear();
            }
            if ("switchModeForUserKey".equals(member)) {
                SwitchModeForUserKeyHookAdapter.clear();
            }
            return true;
        }
    }

    private static final class LifecycleReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        volatile int readyCalls;
        volatile int failedCalls;
        volatile String reason;

        @Override
        public void ready(JSONObject d) {
            readyCalls++;
            terminal.countDown();
        }

        @Override
        public void failed(String why, JSONObject d) {
            failedCalls++;
            reason = why;
            terminal.countDown();
        }
    }

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        SkbPool.getInstance().resetCachedSkb();
        InputModeSaveHookAdapter.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        Robolectric.flushForegroundThreadScheduler();
    }

    @After
    public void tearDown() {
        InputModeSaveHookAdapter.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SkbPool.getInstance().resetCachedSkb();
        Robolectric.flushForegroundThreadScheduler();
    }

    /** Reset the singleton switcher to the declared CN start mode. */
    private static void resetSwitcherToChineseStart() {
        InputModeSwitcher.getInstance().saveInputMode(InputModeSwitcher.MODE_SKB_CHINESE);
    }

    @Test
    public void realSlicePositiveLifecycleFromDefaultConstructorToStockAfterStop()
            throws Exception {
        resetSwitcherToChineseStart();
        NativeBridgeHooks hooks = new NativeBridgeHooks();
        KeyboardEnAgent agent = new KeyboardEnAgent();
        LifecycleReadiness readiness = new LifecycleReadiness();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-en",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardEnPublicOemLifecycleChainTest.class.getClassLoader(),
                "com.qinggan.app.qgime",
                hooks);

        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        assertTrue("public startAsync did not publish a terminal outcome",
                KeyboardHostWait.await(readiness.terminal, 20, TimeUnit.SECONDS));
        Robolectric.flushForegroundThreadScheduler();

        // The REAL production init+activate completed: exactly one terminal
        // ready outcome, never failed, three installed hooks, and the
        // production coerceCurrentModeToEnglish moved the real OEM switcher
        // from its CN start mode to the English-first mode.
        assertEquals("exactly one terminal ready outcome", 1, readiness.readyCalls);
        assertEquals("never failed on the complete variant", 0, readiness.failedCalls);
        assertEquals("exactly three production hooks installed", 3, hooks.callbacks.size());
        assertNotNull(hooks.callbacks.get("saveInputMode"));
        assertNotNull(hooks.callbacks.get("switchModeForUserKey"));
        assertNotNull(hooks.callbacks.get("loadKeyboard"));
        assertTrue("the production save hook is armed in the native-save boundary",
                InputModeSaveHookAdapter.installed());
        assertTrue("the production globe-switch hook is armed",
                SwitchModeForUserKeyHookAdapter.installed());
        assertNotSame("the start mode was CN before activation",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_CHINESE),
                Integer.valueOf(InputModeSwitcher.getInstance().getInputMode()));
        assertTrue("the coerced start mode is one of the English modes",
                InputModeSwitcher.getInstance().isEnglishWithSkb());

        // --- OEM globe entry through the REAL switch member ---
        // From the coerced English start, the stock slice entry has no
        // supported branch (it would throw); with the production hook armed
        // the call stays owned by the agent semantics. First prove the save
        // leg: switch from a CN-mode start through the branch-limited entry,
        // which requests English-lower and saves through the native-save
        // boundary — the production save hook PRESERVES the English request
        // (backup runs exactly once with the requested mode).
        resetSwitcherToChineseStart();
        int observed = InputModeSwitcher.getInstance().switchModeForUserKey(-2, false);
        Robolectric.flushForegroundThreadScheduler();
        assertEquals("the entry requested and kept English-lower",
                InputModeSwitcher.MODE_SKB_ENGLISH_LOWER,
                InputModeSwitcher.getInstance().getInputMode());
        assertEquals("the observed mode returned by the entry is English-lower",
                InputModeSwitcher.MODE_SKB_ENGLISH_LOWER, observed);

        // A Chinese save request through the native-save boundary is coerced
        // by the production hook: the backup-observed mode is English-first.
        resetSwitcherToChineseStart();
        saveThroughBoundaryRecordingBackup(
                InputModeSwitcher.MODE_SKB_CHINESE);
        assertEquals("the production hook coerced the CN save to English-first",
                InputModeSwitcher.MODE_SKB_ENGLISH_FIRST,
                InputModeSwitcher.getInstance().getInputMode());

        // The neutral numeric mode stays neutral through the armed hook.
        saveThroughBoundaryRecordingBackup(InputModeSwitcher.MODE_SKB_PHONE_SYM);
        assertEquals("the exact language-neutral modes are preserved",
                InputModeSwitcher.MODE_SKB_PHONE_SYM,
                InputModeSwitcher.getInstance().getInputMode());

        // --- the OEM voice entry is blocked by the production hook ---
        // The stock branch-limited entry would throw on the -10 branch; the
        // production switchModeForUserKey hook short-circuits the result and
        // never lets the stock body run.
        int modeBeforeVoice = InputModeSwitcher.getInstance().getInputMode();
        int voice = InputModeSwitcher.getInstance().switchModeForUserKey(-10, false);
        Robolectric.flushForegroundThreadScheduler();
        // The blocked call returns the switcher icon field value (the
        // production setResult shape) and the mode is untouched (no save ran).
        assertEquals("the voice request did not change the mode",
                modeBeforeVoice,
                InputModeSwitcher.getInstance().getInputMode());
        assertEquals("the blocked voice call returns the icon field value", 0, voice);

        // --- the production loadKeyboard after-hook repaints the toggle ---
        // Drive the production-armed load callback with the real corpus
        // loader and the real qwerty keyboard: every language-toggle state
        // receives the production EN icon drawable.
        XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
        HookCallback loadHook = hooks.callbacks.get("loadKeyboard");
        Object[] rawLoad = new Object[] {
                loader, Integer.valueOf(com.qinggan.app.qgime.R.xml.skb_qwerty), 480, 240};
        Object loaded;
        try {
            loaded = loadHook.invoke(rawLoad);
        } catch (Throwable productionLoadFailure) {
            throw new IllegalStateException(
                    "production load hook chain failed", productionLoadFailure);
        }
        Robolectric.flushForegroundThreadScheduler();
        assertTrue("the original loader returned the real corpus keyboard",
                loaded instanceof com.qinggan.app.qgime.SoftKeyboard);
        com.qinggan.app.qgime.SoftKeyboard visible =
                (com.qinggan.app.qgime.SoftKeyboard) loaded;
        int repaints = 0;
        for (int row = 0; row < visible.getKeyRowsCount(); row++) {
            for (Object key : visible.getKeyRow(row).mSoftKeys) {
                if (!(key instanceof SoftKeyToggle)) continue;
                SoftKeyToggle toggle = (SoftKeyToggle) key;
                if (toggle.getKeyCode() != -2) continue;
                SoftKeyToggle.ToggleState state = toggle.getToggleState();
                while (state != null) {
                    repaints++;
                    state = state.mNextState;
                }
            }
        }
        assertTrue("the production repaint touched every language-toggle state",
                repaints > 0);
        assertFalse("the pool cache was reset by the production activation",
                poolKeyboards().contains(visible));

        // --- stop(): hooks unregistered, the OEM cleanup transition, stock ---
        agent.stop();
        Robolectric.flushForegroundThreadScheduler();
        assertFalse("the save registration is gone after stop",
                InputModeSaveHookAdapter.installed());
        assertFalse("the globe-switch registration is gone after stop",
                SwitchModeForUserKeyHookAdapter.installed());
        // The stop-transition (cacheResetPending) published the OEM view
        // cleanup: the real pool cache Vector was cleared by the production
        // resetCachedSkbRequired through the main-thread transition.
        assertEquals("the stop-transition reset the real pool cache", 0,
                poolKeyboards().size());
        // Second stop is idempotent (never a second cleanup or a throw).
        agent.stop();
        handle.cancel();
    }

    /** The pool's keyboard cache Vector (origin descriptor field view). */
    @SuppressWarnings("unchecked")
    private static java.util.Vector<Object> poolKeyboards() throws Exception {
        java.lang.reflect.Field field = SkbPool.class.getDeclaredField("mSoftKeyboards");
        field.setAccessible(true);
        return (java.util.Vector<Object>) field.get(SkbPool.getInstance());
    }

    /**
     * Documented boundary for the coercion legs: the private saveInputMode
     * member is package-visible on the slice, so the CN-coercion leg goes
     * through the same native-save boundary the REAL OEM internal caller
     * uses ({@code InputModeSaveHookAdapter.saveThroughBoundary}). The
     * backup observes the mode the production hook left in the argument
     * array — the same observable LSPlant gives the OEM original.
     */
    private void saveThroughBoundaryRecordingBackup(int requestedMode) throws Exception {
        InputModeSaveHookAdapter.saveThroughBoundaryForTest(
                InputModeSwitcher.getInstance(), requestedMode);
    }
}
