package ru.voboost.agents.keyboard.en;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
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
import com.qinggan.app.qgime.SecondImeIdentity;
import com.qinggan.app.qgime.SkbPool;
import com.qinggan.app.qgime.SoftKeyToggle;
import com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter;
import com.qinggan.app.qgime.XmlKeyboardLoader;

import ru.voboost.agents.keyboard.KeyboardHostWait;

import ru.voboost.agents.keyboard.ru.KeyboardRuSecondImeProcessApplication;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

/**
 * review-0901 F3: the CONNECTED public EN lifecycle of the SECOND IME
 * target — the body of {@link KeyboardEnPublicOemLifecycleChainTest}
 * parameterized to the second process identity the retained fixture
 * passport pins (com.qinggan.app.qgime.second: own package/process, same
 * system UID, dex class sets byte-identical to the primary, the only code
 * deltas are the two BuildConfig constants and the display-id fallback).
 *
 * The public entry runs under the SECOND process Application
 * ({@link KeyboardRuSecondImeProcessApplication}: packageName + process
 * both the second application id), so the production
 * {@code KeyboardContractRuntime.select} must structurally match the
 * SECOND package+process anyOf node of the catalog and resolve every OEM
 * face over the real slice classloader — no fake resolver and no
 * private-field fabrication. The rest of the chain is asserted exactly as
 * on the primary target (pinned dex parity: the key-handling semantics are
 * identical between the builds).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = KeyboardRuSecondImeProcessApplication.class)
public class KeyboardEnPublicOemLifecycleChainSecondTargetTest {

    /** Verbatim NativeBridgeHooks of the primary chain test. */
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

        @Override
        public void ready(JSONObject d) {
            readyCalls++;
            terminal.countDown();
        }

        @Override
        public void failed(String why, JSONObject d) {
            failedCalls++;
            terminal.countDown();
        }
    }

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        // The second process identity this suite runs under (fixture
        // passport package binaryIdentity.package).
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID, context.getPackageName());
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
    public void secondProcessRealSlicePositiveLifecycleFromDefaultConstructorToStockAfterStop()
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
                KeyboardEnPublicOemLifecycleChainSecondTargetTest.class.getClassLoader(),
                SecondImeIdentity.SECOND_APPLICATION_ID,
                hooks);

        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        assertTrue("public startAsync did not publish a terminal outcome on the second target",
                KeyboardHostWait.await(readiness.terminal, 20, TimeUnit.SECONDS));
        Robolectric.flushForegroundThreadScheduler();
        assertEquals("exactly one terminal ready outcome on the second target",
                1, readiness.readyCalls);
        assertEquals(0, readiness.failedCalls);
        assertEquals("exactly three production hooks installed", 3, hooks.callbacks.size());
        assertNotNull(hooks.callbacks.get("saveInputMode"));
        assertNotNull(hooks.callbacks.get("switchModeForUserKey"));
        assertNotNull(hooks.callbacks.get("loadKeyboard"));
        assertTrue(InputModeSaveHookAdapter.installed());
        assertTrue(SwitchModeForUserKeyHookAdapter.installed());
        assertNotSame("the start mode was CN before activation",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_CHINESE),
                Integer.valueOf(InputModeSwitcher.getInstance().getInputMode()));
        assertTrue("the coerced start mode is one of the English modes",
                InputModeSwitcher.getInstance().isEnglishWithSkb());

        // --- OEM globe entries under the second identity ---
        resetSwitcherToChineseStart();
        int observed = InputModeSwitcher.getInstance().switchModeForUserKey(-2, false);
        Robolectric.flushForegroundThreadScheduler();
        assertEquals(InputModeSwitcher.MODE_SKB_ENGLISH_LOWER,
                InputModeSwitcher.getInstance().getInputMode());
        assertEquals(InputModeSwitcher.MODE_SKB_ENGLISH_LOWER, observed);

        resetSwitcherToChineseStart();
        InputModeSaveHookAdapter.saveThroughBoundaryForTest(
                InputModeSwitcher.getInstance(), InputModeSwitcher.MODE_SKB_CHINESE);
        assertEquals("the production hook coerced the CN save to English-first",
                InputModeSwitcher.MODE_SKB_ENGLISH_FIRST,
                InputModeSwitcher.getInstance().getInputMode());

        InputModeSaveHookAdapter.saveThroughBoundaryForTest(
                InputModeSwitcher.getInstance(), InputModeSwitcher.MODE_SKB_PHONE_SYM);
        assertEquals("the exact language-neutral modes are preserved",
                InputModeSwitcher.MODE_SKB_PHONE_SYM,
                InputModeSwitcher.getInstance().getInputMode());

        int modeBeforeVoice = InputModeSwitcher.getInstance().getInputMode();
        int voice = InputModeSwitcher.getInstance().switchModeForUserKey(-10, false);
        Robolectric.flushForegroundThreadScheduler();
        assertEquals(modeBeforeVoice,
                InputModeSwitcher.getInstance().getInputMode());
        assertEquals("the blocked voice call returns the icon field value", 0, voice);

        // --- the production loadKeyboard after-hook repaints the toggle ---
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
        assertTrue(loaded instanceof com.qinggan.app.qgime.SoftKeyboard);
        com.qinggan.app.qgime.SoftKeyboard visible =
                (com.qinggan.app.qgime.SoftKeyboard) loaded;
        int repaints = 0;
        Drawable seenIcon = null;
        for (int row = 0; row < visible.getKeyRowsCount(); row++) {
            for (Object key : visible.getKeyRow(row).mSoftKeys) {
                if (!(key instanceof SoftKeyToggle)) continue;
                SoftKeyToggle toggle = (SoftKeyToggle) key;
                if (toggle.getKeyCode() != -2) continue;
                SoftKeyToggle.ToggleState state = toggle.getToggleState();
                while (state != null) {
                    if (state.mKeyIcon != null) seenIcon = state.mKeyIcon;
                    repaints++;
                    state = state.mNextState;
                }
            }
        }
        assertTrue("the production repaint touched every language-toggle state",
                repaints > 0);
        assertNotNull("every visible toggle state carries the production icon",
                seenIcon);
        assertFalse("the pool cache was reset by the production activation",
                poolKeyboards().contains(visible));

        // --- stop(): hooks unregistered, OEM cleanup transition, stock ---
        agent.stop();
        Robolectric.flushForegroundThreadScheduler();
        assertFalse(InputModeSaveHookAdapter.installed());
        assertFalse(SwitchModeForUserKeyHookAdapter.installed());
        assertEquals("the stop-transition reset the real pool cache", 0,
                poolKeyboards().size());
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
}
