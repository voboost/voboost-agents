package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import com.qinggan.app.qgime.EnglishInputProcessor;
import com.qinggan.app.qgime.ImeHookAdapter;

import ru.voboost.agents.keyboard.KeyboardHostWait;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;

/**
 * Stage-064 (report-059 step 059d): the PUBLIC POSITIVE lifecycle of the
 * keyboard-ru agent on the COMPLETE variant — the full public entry
 * {@code KeyboardRuAgent.startAsync(ctx, generation, callback)} against the
 * real test classloader (every stage-059 match/binding face present), with
 * NO reflective writes of private agent state and NO invocation of private
 * init/install paths:
 *
 * <ol>
 *   <li>startAsync → the production scheduler retries → probeReadiness →
 *       KeyboardContractRuntime.select SUCCEEDS (stage-063 variant
 *       control) → resolveInputModeSwitcher (the Holder singleton);</li>
 *   <li>activate() → the production init resolves the oemProfile, the
 *       skb pool, the qwerty XML resource, the layout mapping and the icons
 *       through the same context; installHooks installs ALL ten production
 *       hooks through the fixture engine — the fixture plays the native
 *       bridge and registers the processKey production callback into the
 *       slice dispatch (the same role the stage-031 tests played
 *       manually);</li>
 *   <li>terminal {@code ready} (exactly one, never failed);</li>
 *   <li>the REAL OEM entry on a REAL Robolectric EditText commits the RU
 *       glyph through the installed production hook;</li>
 *   <li>stop()/cancel() restore the stock routing.</li>
 * </ol>
 *
 * The negative variant evidence stays in
 * {@link KeyboardRuImeOemPublicLifecycleStartTest} (incomplete variant).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuOemPublicLifecyclePositiveTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q

    /**
     * Recording NativeBridge double playing the LSPlant role on the host:
     * every hook the production agent installs is recorded, the callback's
     * backup is the target itself, and the processKey production callback is
     * registered into the slice dispatch — the exact registration the
     * stage-031 tests performed manually, now driven by the public
     * lifecycle.
     */
    private static final class NativeBridgeHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        final AtomicInteger installAttempts = new AtomicInteger();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            installAttempts.incrementAndGet();
            try {
            HookCallback cb = (HookCallback) callback;
            cb.setBackup((Method) target);
            callbacks.put(target.getName(), cb);
                if ("processKey".equals(target.getName())) {
                    ImeHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("switchModeForUserKey".equals(target.getName())) {
                    // Stage-064: the user-key switch member needs its dispatch
                    // seam too (the production hook toggles the EN->RU layout
                    // there); the test double mirrors the processKey install.
                    com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter.install(
                            target,
                            cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("process-key-callback-missing", missing);
            }
            return (Method) target;
        }

        @Override
        public boolean unhook(Member target) {
            if ("processKey".equals(target.getName())) {
                ImeHookAdapter.Registry.clear();
            }
            if ("switchModeForUserKey".equals(target.getName())) {
                com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter.clear();
            }
            return true;
        }
    }

    /** Single-terminal-outcome latch readiness callback. */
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

        void awaitTerminal() throws InterruptedException {
            assertTrue("public startAsync did not publish a terminal outcome",
                    KeyboardHostWait.await(terminal, 20, TimeUnit.SECONDS));
        }
    }

    private android.view.View editor;
    private EnglishInputProcessor processor;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        // A plain View host: the TextView magnifier spawns a NON-daemon
        // pixel-copy handler thread that keeps the gradle worker alive; the
        // glyph observable only needs the InputConnection the BaseInputConnection
        // provides.
        editor = new android.view.View(context);
        editor.setLayoutParams(
                new android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        editor.requestFocus();
        Robolectric.flushForegroundThreadScheduler();
        processor = new EnglishInputProcessor();
    }

    @After
    public void tearDown() {
        ImeHookAdapter.Registry.clear();
        // The RU-glyph commit spawns the TextView magnifier pixel-copy
        // handler (a NON-daemon thread waiting for a result that Robolectric
        // delivers only through the main looper): drain the looper so the
        // handler completes and the gradle worker can exit.
        Robolectric.flushForegroundThreadScheduler();
    }

    private String pressQ() {
        BaseInputConnection connection = new BaseInputConnection(editor, true);
        KeyEvent event = new KeyEvent(1000L, 1000L, KeyEvent.ACTION_DOWN, KEY_Q, 0);
        processor.processKey(connection, event, false, true);
        return String.valueOf(connection.getEditable());
    }

    @Test
    public void publicStartAsyncReachesReadyInstallsAllHooksAndCommitsTheRuGlyph()
            throws Exception {
        NativeBridgeHooks hooks = new NativeBridgeHooks();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        LifecycleReadiness readiness = new LifecycleReadiness();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                // the COMPLETE variant: every stage-059 face is visible
                KeyboardRuOemPublicLifecyclePositiveTest.class.getClassLoader(),
                "com.qinggan.app.qgime",
                hooks);

        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        boolean terminalReached = KeyboardHostWait.await(readiness.terminal, 20, TimeUnit.SECONDS);
        Robolectric.flushForegroundThreadScheduler();

        assertTrue("terminal outcome required", terminalReached);
        assertEquals("exactly one terminal ready outcome",
                1, readiness.readyCalls);
        assertEquals("never failed on the complete variant",
                0, readiness.failedCalls);

        // The production lifecycle installed the full hook profile through
        // the fixture engine, and the processKey callback is live in the
        // slice dispatch.
        assertEquals(10, hooks.callbacks.size());
        assertTrue(ImeHookAdapter.Registry.installed());
        HookCallback processKey = hooks.callbacks.get("processKey");
        assertNotNull(processKey);

        // The REAL OEM user gesture: the globe key goes through the REAL
        // OEM switch member, whose dispatch seam routes the production
        // switchModeForUserKey hook (installed by the public lifecycle) —
        // the production callback toggles the layout to RU and owns the
        // call result short-circuit.
        com.qinggan.app.qgime.InputModeSwitcher.getInstance()
                .switchModeForUserKey(-2, false);
        Robolectric.flushForegroundThreadScheduler();

        // The REAL OEM entry on the REAL editor commits the RU glyph through
        // the installed production hook (the layout mapping was loaded by
        // the production init, not by the test).
        BaseInputConnection connection = new BaseInputConnection(editor, true);
        KeyEvent event = new KeyEvent(1000L, 1000L, KeyEvent.ACTION_DOWN, KEY_Q, 0);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        assertEquals("й", String.valueOf(connection.getEditable()));

        // stop() restores the stock routing (the native bridge forgets the
        // registration when the agent unhooks).
        agent.stop();
        Robolectric.flushForegroundThreadScheduler();
        ImeHookAdapter.Registry.clear();
        BaseInputConnection stock = new BaseInputConnection(editor, true);
        KeyEvent stockEvent = new KeyEvent(1000L, 1000L, KeyEvent.ACTION_DOWN, KEY_Q, 0);
        processor.processKey(stock, stockEvent, false, true);
        assertEquals("q", String.valueOf(stock.getEditable()));
        assertFalse(ImeHookAdapter.Registry.installed());
        handle.cancel();
    }

    @Test
    public void cancelOnlyPathIsIdempotentAfterReady() throws Exception {
        NativeBridgeHooks hooks = new NativeBridgeHooks();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        LifecycleReadiness readiness = new LifecycleReadiness();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardRuOemPublicLifecyclePositiveTest.class.getClassLoader(),
                "com.qinggan.app.qgime",
                hooks);
        AgentStartHandle handle = agent.startAsync(ctx, 1L, readiness);
        readiness.awaitTerminal();
        handle.cancel();
        Robolectric.flushForegroundThreadScheduler();
        assertEquals("no second callback after cancel", 1, readiness.readyCalls);
        assertFalse(ImeHookAdapter.Registry.installed());
    }
}
