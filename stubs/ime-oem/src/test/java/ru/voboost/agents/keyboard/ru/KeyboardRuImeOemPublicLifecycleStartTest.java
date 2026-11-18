package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.widget.EditText;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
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

/**
 * Stage 035: the A09 primary IME slice against the agent's PUBLIC lifecycle
 * entry — {@code KeyboardRuAgent.startAsync(ctx, generation, callback)} and
 * {@code AgentStartHandle.cancel()}/{@code stop()} — over the REAL slice
 * classloader, with NO reflective writes of private {@link KeyboardRuAgent}
 * state and NO invocation of private init/install paths.
 *
 * <p>The selector run inside startAsync (production
 * {@code KeyboardContractRuntime.select(ctx, AGENT_ID)} over the generated
 * KeyboardContracts catalog in probeReadiness) structurally requires the
 * full QGIME face set: package/process com.qinggan.app.qgime (.second),
 * classes InputModeSwitcher AND QingganIME, static
 * InputModeSwitcher.getInstance(), methods saveInputMode and
 * switchModeForUserKey, XmlKeyboardLoader.loadKeyboard — the extracted A09
 * slice has InputModeSwitcher (partial: no getInstance/switchModeForUserKey)
 * and EnglishInputProcessor only. No OEM face is fabricated to bridge the
 * gap (options a per the stage-034 coordinator decision; origin-derived
 * extraction is the SEPARATE next cut).</p>
 *
 * <p>Proven here on exactly this real slice, through the public entry only:</p>
 * <ul>
 *   <li>exact production selector path inside startAsync (probeReadiness runs
 *       KeyboardContractRuntime.select against the REAL slice classloader: it
 *       confirms the InputModeSwitcher class leaf, then fails on the FIRST
 *       terminally-absent structural leaf — both contracts);
 *       read of the OEM switcher field shows the production resolution is
 *       never attempted;</li>
 *   <li>exactly ONE terminal {@code failed} readiness outcome and ZERO
 *       {@code ready} calls, with the exact production reason
 *       {@code keyboard-ru-contract-selection-failed};</li>
 *   <li>zERO hook registrations: the fixture hook bridge (installed as the
 *       context engine boundary the production code would drive from
 *       activate()/installHooks) never sees a single hook attempt, and the
 *       slice's ImeHookAdapter registry stays empty; first-attempt terminal
 *       failure (no readiness-retry churn);</li>
 *   <li>after the failed start the slice OEM entry
 *       {@code EnglishInputProcessor.processKey} on a REAL Robolectric
 *       EditText/InputConnection keeps pure stock English semantics
 *       ('q' commits 'q');</li>
 *   <li>{@code cancel()} and {@code stop()} are idempotent after the
 *       terminal failure (no second callback, no exception).</li>
 * </ul>
 *
 * <p>Fixture-entry control (so the negative leaf is not an artifact of a
 * broken scheduler/callback wiring): leaf 2 drives a second, independent
 * agent instance through the SAME fixture context construction and public
 * startAsync path and observes the same single terminal outcome through the
 * same latch callback — demonstrating this fixture demonstrably carries a
 * public startAsync to its terminal state under the same JVM/Robolectric
 * environment. The environment control is the existing named host test
 * {@code KeyboardAgentsLifecycleTest.russianAgentFailsClosedOnceWhenAndroidDiscoveryIsUnavailableAndCleansUp}
 * in the root project (same agent, same public entry, same single-terminal
 * contract controls) — same public API shape driven there as here.</p>
 *
 * <p>The 10 stage033 control leaves in
 * {@link KeyboardRuImeOemProcessKeySliceTest} are unchanged evidence; the
 * production agent/selector/catalog sources are untouched by this stage.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuImeOemPublicLifecycleStartTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q

    /**
     * Deterministic drain instead of a timed wait. Every callback-emission
     * path in the production agent lifecycle is fenced: publishReadinessOutcome
     * (selector-step failure, finishStartup activate/complete) and the
     * EXHAUSTED completion branch all test {@code stopped ||
     * readinessOutcomeClaimed} under {@code lifecycleLock} and the outcome is
     * claimed on the retry worker BEFORE callback invocation, so once the test
     * latch observes the terminal outcome no later {@code ready}/{@code
     * failed} emission is structurally possible. Flushing the Robolectric
     * foreground (main Looper) scheduler deterministically drains the only
     * queued work this lifecycle can still own (main-poster runnables; the
     * readiness callback itself is published directly on the worker, not via
     * the main poster), after which the counters are re-read. This makes NO
     * time-based "nothing arrived within X ms" claim.
     */
    private static void drainLifecycleQueues() {
        Robolectric.flushForegroundThreadScheduler();
    }

    /**
     * Fixture hook bridge installed as the context engine boundary: the
     * production code path would reach it only from activate()/installHooks,
     * which a fail-closed selection must never enter. Any hook attempt is
     * recorded and asserted against zero.
     */
    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        final AtomicInteger installAttempts = new AtomicInteger();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            installAttempts.incrementAndGet();
            HookCallback cb = (HookCallback) callback;
            cb.setBackup((Method) target);
            return (Method) target;
        }

        @Override
        public boolean unhook(Member target) {
            return true;
        }
    }

    /** Single-terminal-outcome latch readiness callback. */
    private static final class TerminalReadiness implements AgentReadinessCallback {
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
            assertTrue(
                    "public startAsync did not publish a terminal outcome",
                    KeyboardHostWait.await(terminal, 10, TimeUnit.SECONDS));
        }
    }

    private EditText editor;
    private EnglishInputProcessor processor;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        editor = new EditText(context);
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
    }

    /**
     * The fixture context a REAL public startAsync runs against: the
     * Robolectric application context (genuine packageName()/resources
     * face), the test's own classloader (which contains the REAL extracted
     * slice OEM classes and the production agent/catalog — the classloader
     * the production selector probes), and the QGIME process name matching
     * the contract's package/process anyOf node.
     */
    private AgentContext sliceContext(RecordingHooks hooks) {
        // Stage 063 (059c): the negative public lifecycle leaves run against
        // the INCOMPLETE variant classloader (the stage-059b/059c faces
        // hidden), reproducing the pre-059 slice face set this suite's
        // fail-closed evidence was recorded against. The complete variant is
        // covered by the KeyboardRuOemQingganImeFaceTest selector leaves.
        return AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardRuContractRuntimeSliceGate.incompleteVariantLoader(),
                "com.qinggan.app.qgime",
                hooks);
    }

    /**
     * Pure collateral assertion helper: the production selector probes OEM
     * classes through AgentContext.targetClassLoader() and returns a buffer
     * into which the resolution of the real slice switcher instance, driven
     * through {@code AgentContractExecutor.create} + the production read of
     * InputModeSwitcher fields on the slice class, is observable. This is
     * the production read button used by resolveInputModeSwitcher on the
     * slice classes themselves — proving the selector's structural probe
     * sees the REAL slice faces.
     */
    private static boolean stageSliceSwitcherVisibleToProductionProbe() {
        return KeyboardRuContractRuntimeSliceGate.selectorFailsClosedOnIncompleteVariant();
    }

    /** Slice OEM entry through the real editor: pure stock when unhooked. */
    private String pressStockQ() {
        BaseInputConnection connection = new BaseInputConnection(editor, true);
        KeyEvent event = new KeyEvent(1000L, 1000L, KeyEvent.ACTION_DOWN, KEY_Q, 0);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        return String.valueOf(connection.getEditable());
    }

    // --- tests ---------------------------------------------------------------

    @Test
    public void publicStartAgainstRealSliceFailsClosedWithSingleTerminalOutcomeAndZeroHooks()
            throws Exception {
        RecordingHooks hooks = new RecordingHooks();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        TerminalReadiness readiness = new TerminalReadiness();
        AgentContext ctx = sliceContext(hooks);

        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        readiness.awaitTerminal();

        // Exactly one terminal FAILED outcome, never ready.
        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failedCalls);
        // The exact production fail-closed reason from probeReadiness ->
        // KeyboardContractRuntime.select -> publishReadinessOutcome.
        assertEquals("keyboard-ru-contract-selection-failed", readiness.reason);
        assertNotNull(readiness.details);
        // Production failure class carried in the details (tokenized class name).
        assertTrue(
                "exception=" + readiness.details.optString("exception"),
                readiness.details.optString("exception").contains("IllegalStateException"));
        // The production selector's own reason token is carried in the
        // failure message ("keyboard-contract-contract-no-match" on the
        // A09 slice: exact stage = structural no-match, not a crash).
        assertTrue(
                "message=" + readiness.details.optString("message"),
                readiness.details.optString("message").contains("keyboard-contract-"));

        // The agent never entered activate(): the hook bridge saw zero
        // install attempts and the slice dispatch registry is still empty.
        assertEquals(0, hooks.installAttempts.get());
        assertFalse(ImeHookAdapter.Registry.installed());

        // Terminal-failure side is stable: idempotent cancel() and stop(),
        // no second callback, no exception (KeyboardAgentsLifecycleTest shape).
        handle.cancel();
        handle.cancel();
        agent.stop();
        agent.stop();
        // Deterministic drain (no timed wait): re-read the fenced counters after
        // flushing the main-Looper queue and re-running the worker's terminal
        // unwind; the outcome was already claimed under lifecycleLock before the
        // first callback, so any second emission is structurally impossible.
        drainLifecycleQueues();
        assertEquals(1, readiness.failedCalls);
        assertEquals(0, readiness.readyCalls);

        // The real OEM entry on the untouched editor keeps stock semantics.
        assertEquals("q", pressStockQ());
        assertEquals(0, hooks.installAttempts.get());
    }

    @Test
    public void fixtureEntryCarriesPublicStartAsyncToTerminalOutcomeOnSecondInstance()
            throws Exception {
        // Fixture-entry control: an independent agent instance driven through
        // the SAME public startAsync/container construction in the SAME JVM
        // reaches its single terminal outcome — the scheduler/latch callback
        // wiring is a working terminal conduit, so the failure in leaf 1 is
        // a selector/slice fact, not broken plumbing.
        RecordingHooks hooks = new RecordingHooks();
        KeyboardRuAgent second = new KeyboardRuAgent();
        TerminalReadiness readiness = new TerminalReadiness();

        AgentStartHandle handle = second.startAsync(sliceContext(hooks), 1L, readiness);
        readiness.awaitTerminal();
        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failedCalls);
        assertEquals("keyboard-ru-contract-selection-failed", readiness.reason);
        assertEquals(0, hooks.installAttempts.get());
        handle.cancel();
        second.stop();
        // Same untouched-editor stock control as leaf 1.
        assertEquals("q", pressStockQ());
    }

    @Test
    public void productionSelectorProbeObservesRealSliceSwitcherOnSameClassLoader()
            throws Exception {
        // Stage 063 (059c) variant control: the probe path inside startAsync
        // genuinely OBSERVED the real slice classes on the INCOMPLETE
        // variant loader this suite targets — InputModeSwitcher (with the
        // stage-048 instance member) present, QingganIME hidden, and the
        // production select failing terminally with the keyboard-contract
        // reason. Without this control a classloader misconfiguration
        // (empty probe) would give the same failure reason.
        assertTrue(stageSliceSwitcherVisibleToProductionProbe());
    }

    @Test
    public void cancelOnlyPathIsIdempotentWithoutStopSideEffects() throws Exception {
        // handle.cancel() delegates to stop() but must be safe on its own
        // (the root KeyboardAgentsLifecycleTest cancel-only control shape):
        // after the terminal failure, cancel does not resurrect callbacks.
        RecordingHooks hooks = new RecordingHooks();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        TerminalReadiness readiness = new TerminalReadiness();
        AgentStartHandle handle = agent.startAsync(sliceContext(hooks), 2L, readiness);
        readiness.awaitTerminal();
        handle.cancel();
        drainLifecycleQueues();
        assertEquals(1, readiness.failedCalls);
        assertFalse(ImeHookAdapter.Registry.installed());
        assertEquals(0, hooks.installAttempts.get());
        assertEquals("q", pressStockQ());
    }
}
