package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.inputmethod.BaseInputConnection;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Vector;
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

import com.qinggan.app.qgime.ImeHookAdapter;
import com.qinggan.app.qgime.SecondImeIdentity;
import com.qinggan.app.qgime.SkbPool;
import com.qinggan.app.qgime.SoftKey;
import com.qinggan.app.qgime.SoftKeyboard;
import com.qinggan.app.qgime.SoftKeyPoolHookAdapter;
import com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter;

import ru.voboost.agents.keyboard.KeyboardHostWait;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

/**
 * review-0901 F3: the visible-keyboard RU chain driven to terminal ready on
 * the SECOND IME identity — the full public lifecycle and pool/input
 * semantics of {@link KeyboardRuVisibleKeyboardChainTest}, re-run against
 * the second process contract target, with the identity pinned BOTH ways
 * this time:
 *
 * <ol>
 *   <li>fixture source: the public start runs under the ACTUAL second
 *       process identity (context packageName/processName BOTH = the
 *       second build's BuildConfig.APPLICATION_ID that the retained DEX
 *       pool pins) — changing the context to the primary process
 *       BREAKS the production contract chain (fail-closed RED control in
 *       {@code SecondTargetNegativeControlTest});</li>
 *   <li>fixture OWN BYTES: the retained second APK/dex passport
 *       (stubs/fixtures/free09-cn-603/ime-a09-second-slice-manifest.json,
 *       full binary identity + dex parity vs primary) that survives the
 *       thumbnails-clean;</li>
 *   <li>identity discriminators: the second build's
 *       ApplicationContext.APPLICATION_ID lives in the same system UID but a
 *       DIFFERENT process (no android:process anywhere: the process name
 *       defaults to the package); the fallbackDisplayId of the second
 *       identity is 1 where the primary's is 0.</li>
 * </ol>
 *
 * The OEM observable chain thereafter is exactly the primary-process
 * chain: production startReady (exactly one terminal ready under the real
 * selector paths with the real hooks) → real OEM globe entry drives RU →
 * real pool entry builds/caches the visible RU keyboard (JCUKEN) → the
 * same keyCode commits the RU glyph through a real InputConnection → stop
 * unhooks and resets the pool → stock reloads latin. Per the pinned dex
 * parity (fixture dexParity.classSetsIdentical), the key-handling pool
 * code is byte-identical between the two builds — this chain proves that
 * identity parametrization of the production front (context and selector)
 * does not touch the semantics.
 *
 * No fake resolver, no private-field fabrication: the agent is the default
 * constructor and the context is the public fixture seam.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = KeyboardRuSecondImeProcessApplication.class)
public class KeyboardRuSecondTargetVisibleKeyboardChainTest {

    /** Fixture pinned by this suite (relative to the checkout root). */
    private static final String FIXTURE_REL =
            "stubs/fixtures/free09-cn-603/ime-a09-second-slice-manifest.json";

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q
    private static final int DISPLAY_ID_FALLBACK = 1;  // second identity

    /** Verbatim mirror of the primary chain's NativeBridgeHooks. */
    private static final class NativeBridgeHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            try {
                HookCallback cb = (HookCallback) callback;
                cb.setBackup((Method) target);
                callbacks.put(target.getName(), cb);
                String member = target.getName();
                if ("processKey".equals(member)) {
                    ImeHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("switchModeForUserKey".equals(member)) {
                    SwitchModeForUserKeyHookAdapter.install(
                            target, cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("getSoftKeyboard".equals(member)) {
                    SoftKeyPoolHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                return (Method) target;
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("chain-callback-missing", missing);
            }
        }

        @Override
        public boolean unhook(Member target) {
            String member = target.getName();
            if ("processKey".equals(member)) {
                ImeHookAdapter.Registry.clear();
            }
            if ("switchModeForUserKey".equals(member)) {
                SwitchModeForUserKeyHookAdapter.clear();
            }
            if ("getSoftKeyboard".equals(member)) {
                SoftKeyPoolHookAdapter.Registry.clear();
            }
            return true;
        }
    }

    private static final class LifecycleReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        volatile int readyCalls;
        volatile int failedCalls;
        volatile String reason;
        volatile JSONObject details;

        @Override
        public void ready(JSONObject d) {
            readyCalls++;
            terminal.countDown();
        }

        @Override
        public void failed(String why, JSONObject d) {
            failedCalls++;
            reason = why;
            details = d;
            terminal.countDown();
        }
    }

    private Context context;
    private android.view.View editor;
    private com.qinggan.app.qgime.EnglishInputProcessor processor;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        assertEquals("the test application carries the second process identity",
                SecondImeIdentity.SECOND_APPLICATION_ID, context.getPackageName());
        SkbPool.getInstance().resetCachedSkb();
        ImeHookAdapter.Registry.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SoftKeyPoolHookAdapter.Registry.clear();
        editor = new android.view.View(context);
        editor.requestFocus();
        Robolectric.flushForegroundThreadScheduler();
        processor = new com.qinggan.app.qgime.EnglishInputProcessor();
    }

    @After
    public void tearDown() {
        ImeHookAdapter.Registry.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SoftKeyPoolHookAdapter.Registry.clear();
        SkbPool.getInstance().resetCachedSkb();
        Robolectric.flushForegroundThreadScheduler();
    }

    @SuppressWarnings("unchecked")
    private static Vector<Object> poolKeyboards(SkbPool pool) throws Exception {
        java.lang.reflect.Field field = SkbPool.class.getDeclaredField("mSoftKeyboards");
        field.setAccessible(true);
        return (Vector<Object>) field.get(pool);
    }

    private String pressKey(int keyCode, boolean upper) {
        BaseInputConnection connection =
                new BaseInputConnection(editor, true);
        android.view.KeyEvent event =
                new android.view.KeyEvent(
                        1000L, 1000L, android.view.KeyEvent.ACTION_DOWN, keyCode, 0);
        boolean consumed = processor.processKey(connection, event, upper, true);
        assertTrue("the OEM processKey member must consume the letter press", consumed);
        return String.valueOf(connection.getEditable());
    }

    private static String checkoutRoot() {
        String root = System.getProperty("voboostAgentsRoot");
        if (root == null || root.isEmpty()) {
            throw new IllegalStateException("voboostAgentsRoot-not-set");
        }
        return root;
    }

    private static JSONObject secondImeFixture() throws Exception {
        return new JSONObject(
                new String(
                        Files.readAllBytes(
                                Paths.get(checkoutRoot(), FIXTURE_REL)),
                        StandardCharsets.UTF_8));
    }

    @Test
    public void secondProcessStartsReadyBuildsTheVisibleRuKeyboardAndLeavesStockAfterStop()
            throws Exception {
        // fixture OWN BYTES: the retained second-build passport the chain
        // runs under — the binary identity and the three-point dex parity
        // that makes this parameterization evidence rather than a naming
        // exercise.
        JSONObject fixture = secondImeFixture();
        JSONObject binary = fixture.getJSONObject("binaryIdentity");
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID,
                binary.getString("package"));
        assertEquals("dEX class sets are byte-identical between the builds",
                true, fixture.getJSONObject("dexParity")
                        .getBoolean("classSetsIdentical"));
        assertEquals("the primary dex this suite's sibling chain runs on",
                fixture.getJSONObject("dexParity").getString("primaryDexSha256"),
                "e7ef2b90bf3530083ed9e39c5a7977c2ca00c2dd2d95544c9b81ec4bda4e0c02");

        // The identity discriminators of the SECOND build the context
        // carries below: it lives in its OWN process named after its own
        // package (same system UID as the primary), and its display-id
        // fallback is 1 where the primary's is 0.
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID,
                "com.qinggan.app.qgime.second");
        assertEquals(DISPLAY_ID_FALLBACK,
                SecondImeIdentity.fallbackDisplayId(
                        SecondImeIdentity.SECOND_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.PRIMARY_APPLICATION_ID));

        // The public lifecycle against the SECOND process contract target:
        // the context identity is the second build's application id — the
        // value the second APK's own classes would observe — and the
        // production selector must match the second process anyOf node.
        NativeBridgeHooks hooks = new NativeBridgeHooks();
        LifecycleReadiness readiness = new LifecycleReadiness();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardRuSecondTargetVisibleKeyboardChainTest.class.getClassLoader(),
                SecondImeIdentity.SECOND_APPLICATION_ID,
                hooks);
        // (process identity observable: the fixture seam received the
        // second application id as its process override — same value the
        // production selector matches against the second anyOf node.)
        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        assertTrue("public startAsync did not publish a terminal outcome on "
                + "the second identity",
                KeyboardHostWait.await(readiness.terminal, 20, TimeUnit.SECONDS));
        Robolectric.flushForegroundThreadScheduler();
        assertEquals("exactly one terminal ready on the second identity"
                + (readiness.reason == null ? "" : " reason=" + readiness.reason
                        + " details=" + readiness.details),
                1, readiness.readyCalls);
        assertEquals(0, readiness.failedCalls);
        assertTrue("the production processKey hook is armed",
                ImeHookAdapter.Registry.installed());
        assertTrue("the production getSoftKeyboard hook is armed",
                SoftKeyPoolHookAdapter.Registry.installed());
        assertTrue("the production globe-switch hook is armed",
                SwitchModeForUserKeyHookAdapter.installed());

        SkbPool pool = SkbPool.getInstance();

        // Globe RU through the REAL OEM switch member (the production
        // hook owns the result exactly as in the primary process).
        com.qinggan.app.qgime.InputModeSwitcher.getInstance()
                .switchModeForUserKey(-2, false);
        Robolectric.flushForegroundThreadScheduler();

        // The REAL pool entry builds/caches the visible RU keyboard via the
        // production hook — same semantics as the primary chain (the pinned
        // dex parity says the pool code is identical between the builds).
        SoftKeyboard visible = pool.getSoftKeyboard(
                7, com.qinggan.app.qgime.R.xml.skb_qwerty, 480, 240, context);
        assertNotNull("getSoftKeyboard must return the hook-built RU keyboard",
                visible);
        assertEquals(999999, visible.getCacheId());
        assertTrue("the RU keyboard must live in the real pool cache Vector",
                poolKeyboards(pool).contains(visible));
        SoftKey firstKey = visible.getKeyRow(0).mSoftKeys.get(0);
        assertEquals("й", firstKey.getKeyLabel());
        assertEquals(KEY_Q, firstKey.getKeyCode());
        assertEquals("the typed RU glyph matches the visible RU key label",
                "й", pressKey(KEY_Q, false));

        // stop(): dispatch registrations cleared, the pool reset, stock
        // corpus reload latin — the second process leaves stock semantics.
        agent.stop();
        Robolectric.flushForegroundThreadScheduler();
        assertFalse("the processKey dispatch registration must be gone after stop",
                ImeHookAdapter.Registry.installed());
        assertFalse("the getSoftKeyboard dispatch registration must be gone after stop",
                SoftKeyPoolHookAdapter.Registry.installed());
        assertFalse("the switchModeForUserKey registration must be gone after stop",
                SwitchModeForUserKeyHookAdapter.installed());
        assertFalse("the RU keyboard must be gone from the pool cache after stop",
                poolKeyboards(pool).contains(visible));
        SoftKeyboard stock = pool.getSoftKeyboard(
                7, com.qinggan.app.qgime.R.xml.skb_qwerty, 480, 240, context);
        assertNotNull(stock);
        assertFalse("the stock corpus keyboard is not the RU object",
                stock == visible);
        stock.switchQwertyMode(0, false);
        assertEquals("the stock qwerty corpus keyboard reloads with latin labels",
                "q", stock.getKeyRow(0).mSoftKeys.get(0).getKeyLabel());
        assertEquals("stock input semantics are English again", "q", pressKey(KEY_Q, false));
        handle.cancel();
    }
}
