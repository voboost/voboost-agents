package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.qinggan.app.qgime.InputModeSwitcher;

import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentHookEngineFixture;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;

/**
 * Stage-046 host regression: the production saveInputMode hook/backup leg.
 *
 * Scope named per the stage-045 review verdict - ONLY the hook/backup leg:
 * the production {@code KeyboardRuAgent.installSaveInputModeHook} arms the
 * production {@code HookCallback} through the production fenced addHook
 * path, and a test-owned native entry adapter
 * ({@link KeyboardRuSaveInputModeNativeEntryFixture}) hands it the LSPlant raw
 * instance layout {@code [switcher, requestedMode]}. The backup is a
 * test-owned ProbeSwitcher {@code saveInputMode(I)V} member - a declared
 * test boundary, NOT the OEM original method (origin private
 * {@code saveInputMode}; raw DEX evidence in the stage-045 dump, not
 * retained in this repository). This is NOT the OEM
 * {@code switchModeForUserKey(-2,false)} internal caller chain, NOT a
 * CORE11/12 claim and NOT a public positive: the real OEM entry does not
 * yet invoke this leg on the slice.
 *
 * Test-owned state setup (declared boundary): the mode predicate sets and
 * enModeFirst are injected into the SAME private agent fields
 * handleSaveInputMode reads (production init resolves them via
 * values()/staticValue against a real OEM class; the slice keeps them as
 * int literals, and AgentContractResolvedBindings.field requires a real
 * reflect Field, so the production resolver cannot run against the slice
 * static constants without a real OEM classload). The injected values are
 * the signed KeyboardContracts.json equals values: english
 * {34668544,35717120,36765696,33554432,33685504,33751040}, neutral
 * {393216,655360,327680,2424832}, chinese {16777216,16842752,17235968,
 * 16908288,16973824,50462720,50528256}, enModeFirst 36765696.
 *
 * Production path exercised: fenced before() gate (AgentCallbackFence open)
 * -> handleSaveInputMode coerces Chinese args[1] to enModeFirst -> production
 * HookCallback copies methodArgs AFTER before() -> backup executed exactly
 * once, no recursion (the backup is a plain reflective Method, never
 * re-hooked). Assertions are on observed args/mode/count only - the test
 * never calls HookMethod.before directly.
 */
public class KeyboardRuSaveInputModeHookBackupLegTest {

    // Slice constants carried verbatim from the origin InputModeSwitcher.
    private static final int MODE_SKB_CHINESE = 16842752;
    private static final int MODE_SKB_ENGLISH_FIRST = 36765696;
    private static final int MODE_SKB_ENGLISH_LOWER = 34668544;
    private static final int MODE_HKB_CHINESE = 16777216;

    /**
     * Recording NativeBridge double (AgentFixtureContexts.Hooks through the
     * AgentHookEngineFixture seam): hands the production HookCallback out to
     * the test; the backup it reports is the ProbeSwitcher override member
     * - the declared test-owned original-body substitute. The no-backup
     * bridge models the native side refusing/missing the backup.
     */
    private static class RecordingHooks implements AgentFixtureContexts.Hooks {
        final java.util.Map<String, HookCallback> callbacks =
                new java.util.LinkedHashMap<>();
        int installed;

        RecordingHooks() {}

        RecordingHooks(boolean withBackup) {
            this.withBackup = withBackup;
        }

        boolean withBackup = true;

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            installed++;
            HookCallback cb = (HookCallback) callback;
            lastRecordedCallback = cb;
            try {
                Method probe = KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher.class
                        .getMethod("saveInputMode", int.class);
                if (withBackup) {
                    cb.setBackup(probe);
                    return probe;
                }
                return null; // the native side reports no backup (HookEngine NOOP path)
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("probe-backup-missing", missing);
            } finally {
                callbacks.put(target.getName(), cb);
            }
        }

        @Override
        public boolean unhook(Member target) {
            return true;
        }
    }

    /** The most recent production HookCallback the bridge recorded. */
    private static HookCallback lastRecordedCallback;

    private KeyboardRuAgent agent;

    @Before
    public void setUp() {
        KeyboardRuSaveInputModeNativeEntryFixture.clear();
        agent = new KeyboardRuAgent();
    }

    @After
    public void tearDown() {
        KeyboardRuSaveInputModeNativeEntryFixture.clear();
    }

    private static final class Mount {
        final RecordingHooks hooks;
        final KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher;

        Mount(RecordingHooks hooks, KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher) {
            this.hooks = hooks;
            this.switcher = switcher;
        }
    }

    /**
     * Mounts the production save hook ALONE: injects the mode predicate sets
     * and enModeFirst into the members handleSaveInputMode reads, opens the
     * production AgentCallbackFence, marks the agent running, then invokes
     * the production private installSaveInputModeHook with the fixture
     * engine (production addHook/fencing arm), and registers the returned
     * production callback in the test-owned native entry. No lifecycle /
     * activate() is called - no public positive is claimed.
     */
    private Mount armSaveHook(boolean withBackup) throws Exception {
        set(agent, "englishModes", new Object[] {
                34668544, // mode-english-lower
                35717120, // mode-english-upper
                36765696, // mode-english-first
                33554432, // mode-hkb-english
                33685504, // mode-symbol1-en
                33751040 // mode-symbol2-en
        });
        set(agent, "languageNeutralModes", new Object[] {
                393216, // mode-num
                655360, // mode-number
                327680, // mode-phone-num
                2424832 // mode-phone-symbol
        });
        set(agent, "chineseLanguageModes", new Object[] {
                16777216, // mode-hkb-chinese
                16842752, // mode-chinese (MODE_SKB_CHINESE)
                17235968, // mode-handwrite
                16908288, // mode-symbol1-cn
                16973824, // mode-symbol2-cn
                50462720, // mode-symbol1-hw (signed contract equals)
                50528256 // mode-symbol2-hw
        });
        set(agent, "enModeFirst", 36765696);
        // The production addHook reads the resolved RussianProfile face.
        // Only save-input-mode is the real slice member the native entry
        // owns; the remaining required faces are test-owned Dummy
        // fallbacks (the KeyboardRuImeOemProcessKeySliceTest pattern),
        // never invoked on the save leg.
        Method dummy0 = Dummy.class.getDeclaredMethod("none");
        java.util.Map<String, Object> handles = new java.util.LinkedHashMap<>();
        handles.put("save-input-mode",
                InputModeSwitcher.class.getMethod("saveInputMode", int.class));
        handles.put("switch-mode-for-user-key",
                Dummy.class.getDeclaredMethod("switchMode", int.class, boolean.class));
        handles.put("load-keyboard",
                Dummy.class.getDeclaredMethod("load", int.class, int.class, int.class));
        handles.put("pool-get-keyboard", dummy0);
        handles.put("ime-response-soft-key", dummy0);
        handles.put("container-update-input-mode", dummy0);
        handles.put("processor-process-key", dummy0);
        handles.put("keyboard-switch-qwerty", dummy0);
        handles.put("keyboard-enable-toggle", dummy0);
        handles.put("toggle-get-label", dummy0);
        java.lang.reflect.Constructor<ru.voboost.agents.AgentContractResolvedBindings> ctor =
                ru.voboost.agents.AgentContractResolvedBindings.class
                        .getDeclaredConstructor(java.util.Map.class);
        ctor.setAccessible(true);
        set(agent, "oemProfile",
                ru.voboost.agents.keyboard.KeyboardOemContract.russian(ctor.newInstance(handles)));
        set(agent, "running", true);
        Object fence = get(agent, "callbackFence");
        fence.getClass().getMethod("open").invoke(fence);
        // The hook target must be the slice member the native entry owns.
        RecordingHooks bridge = new RecordingHooks();
        bridge.withBackup = withBackup;
        HookEngine engine = AgentHookEngineFixture.hookEngine(bridge);
        Method install =
                KeyboardRuAgent.class.getDeclaredMethod(
                        "installSaveInputModeHook", HookEngine.class);
        install.setAccessible(true);
        // Missing backup is a fail-closed installation state in production:
        // HookEngine returns NOOP and addHook throws
        // keyboard-ru-required-hook-not-installed. The no-backup control
        // below therefore reverses the arm: production addHook refuses the
        // install (recorded), and the recorded callback — what a mis-wired
        // native side would still hold — is dispatched without a backup.
        install.invoke(agent, engine);
        assertTrue("exactly one saveInputMode hook install attempted", bridge.installed == 1);
        HookCallback callback = bridge.callbacks.get("saveInputMode");
        assertNotNull("production saveInputMode callback was created", callback);
        KeyboardRuSaveInputModeNativeEntryFixture.install(
                callback, HookCallback.class.getMethod("invoke", Object[].class));
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                new KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher();
        assertEquals("probe starts in the stock slice mode", MODE_SKB_CHINESE,
                switcher.getInputMode());
        return new Mount(bridge, switcher);
    }

    private static Object get(Object target, String name) throws Exception {
        Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    // --- oracles --------------------------------------------------------

    @Test
    public void chineseRequestIsBackedUpOnceAsEnglishFirstOnSameReceiver() throws Exception {
        Mount mount = armSaveHook(true);
        KeyboardRuSaveInputModeNativeEntryFixture.LegOutcome outcome =
                KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(mount.switcher, MODE_SKB_CHINESE);
        assertFalse("hooked leg must not fail under the fence", outcome.threw);
        assertEquals("backup runs exactly once (no recursion, no double run)", 1,
                mount.switcher.calls);
        assertSame("backup receiver is the hooked switcher", mount.switcher,
                mount.switcher.lastReceiver);
        assertEquals("handleSaveInputMode rewrote args[1] to mode-english-first before "
                        + "the backup call read it",
                Integer.valueOf(MODE_SKB_ENGLISH_FIRST), mount.switcher.lastMode);
        assertEquals("probe applied the mutated mode to the slice field",
                MODE_SKB_ENGLISH_FIRST, mount.switcher.getInputMode());
        assertEquals("exactly one native entry dispatch", 1,
                KeyboardRuSaveInputModeNativeEntryFixture.dispatchCount);
        assertTrue("leg was NOT a stock passthrough", !outcome.stock);
    }

    @Test
    public void hkbChineseRequestIsAlsoCoercedToEnglishFirst() throws Exception {
        Mount mount = armSaveHook(true);
        KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(mount.switcher, MODE_HKB_CHINESE);
        assertEquals(1, mount.switcher.calls);
        assertEquals("the other chinese-language entry is coerced the same way",
                Integer.valueOf(MODE_SKB_ENGLISH_FIRST), mount.switcher.lastMode);
    }

    /**
     * The args[1] mutation happens BEFORE the backup call: production
     * HookCallback copies methodArgs AFTER before(); the pin is the probe's
     * observed mode - it saw the mutated value, never the raw Chinese
     * request.
     */
    @Test
    public void mutationOfArgsHappensBeforeBackupCallNotAfter() throws Exception {
        Mount mount = armSaveHook(true);
        KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(mount.switcher, MODE_SKB_CHINESE);
        assertEquals("the backup observed the mutated English mode",
                Integer.valueOf(MODE_SKB_ENGLISH_FIRST), mount.switcher.lastMode);
        assertNotEquals("the raw Chinese request never reached the backup unmutated",
                Integer.valueOf(MODE_SKB_CHINESE), mount.switcher.lastMode);
    }

    /** Control: an already-English request passes through unrewritten. */
    @Test
    public void englishRequestedModePassesThroughUnrewritten() throws Exception {
        Mount mount = armSaveHook(true);
        KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(mount.switcher, MODE_SKB_ENGLISH_FIRST);
        assertEquals("english-preserved: backup still runs exactly once", 1,
                mount.switcher.calls);
        assertEquals("the requested English mode itself reaches the backup",
                Integer.valueOf(MODE_SKB_ENGLISH_FIRST), mount.switcher.lastMode);
        assertEquals(MODE_SKB_ENGLISH_FIRST, mount.switcher.getInputMode());
    }

    /** Control: English-lower preserved (english-preserved path). */
    @Test
    public void englishLowerRequestedModeIsAlsoPreserved() throws Exception {
        Mount mount = armSaveHook(true);
        KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(mount.switcher, MODE_SKB_ENGLISH_LOWER);
        assertEquals("the requested English-lower mode reaches the backup unrewritten",
                Integer.valueOf(MODE_SKB_ENGLISH_LOWER), mount.switcher.lastMode);
        assertEquals(MODE_SKB_ENGLISH_LOWER, mount.switcher.getInputMode());
    }

    /**
     * Control: without registration (no hook armed / wrong target) the
     * native entry runs the STOCK member and the Chinese request is saved
     * unchanged - on this host leg the behavior is fail-open to stock, the
     * exact observed behavior recorded here: a wrong-target arm only shows
     * its mutation when the production registration matches.
     */
    @Test
    public void withoutRegistrationStockMemberSavesChineseModeUnchanged() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                new KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher();
        KeyboardRuSaveInputModeNativeEntryFixture.LegOutcome outcome =
                KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(switcher, MODE_SKB_CHINESE);
        assertTrue("un-hooked entry is a stock call", outcome.stock);
        assertFalse(outcome.threw);
        assertEquals("stock leg saves exactly once", 1, switcher.calls);
        assertEquals("the raw request reached the stock member unchanged",
                Integer.valueOf(MODE_SKB_CHINESE), switcher.lastMode);
        assertEquals("stock slice mode stays Chinese", MODE_SKB_CHINESE, switcher.getInputMode());
        assertEquals("no callback dispatch happened", 0,
                KeyboardRuSaveInputModeNativeEntryFixture.dispatchCount);
    }

    /** Negative wrong-target arm: SUT armed, the save entry isn't its target. */
    @Test
    public void clearedRegistrationRestoresStockChineseSave() throws Exception {
        armSaveHook(true);
        KeyboardRuSaveInputModeNativeEntryFixture.clear();
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher stockSwitcher =
                new KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher();
        KeyboardRuSaveInputModeNativeEntryFixture.LegOutcome outcome =
                KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(stockSwitcher, MODE_SKB_CHINESE);
        assertTrue(outcome.stock);
        assertEquals("stock save under a wrong-target arm keeps the Chinese mode",
                MODE_SKB_CHINESE, stockSwitcher.getInputMode());
    }

    /**
     * Negative fail-closed control: missing backup (the native side reports
     * no backup for the target). The production installer logs
     * not-installed (HookEngine NOOP) and the callback has NO backup, so a
     * later dispatch through the recorded callback must fail CLOSED inside
     * production HookCallback.invoke (IllegalStateException from
     * requireBackup) instead of a false green or a recursion/retry.
     */
    @Test
    public void missingBackupFailsTerminalInsteadOfFalseGreenOrRecursion() throws Exception {
        Mount mount = armSaveHookExpectingRefusedInstall();
        // Refused install observed first: production addHook threw
        // keyboard-ru-required-hook-not-installed (fail-closed install), and
        // the recorded production callback exists WITHOUT a backup - exactly
        // the saved handle a mis-wired native side would still dispatch.
        KeyboardRuSaveInputModeNativeEntryFixture.LegOutcome outcome =
                KeyboardRuSaveInputModeNativeEntryFixture.nativeEntry(mount.switcher, MODE_SKB_CHINESE);
        assertTrue("production HookCallback must fail closed without a backup",
                outcome.threwFailure());
        assertEquals("terminal failure is the missing-backup IllegalStateException",
                IllegalStateException.class, outcome.failure.getClass());
        assertTrue("must name the missing backup (requireBackup)",
                String.valueOf(outcome.failure.getMessage()).contains("backup"));
        assertEquals("probe never ran (no false green, no stray stock run)", 0,
                mount.switcher.calls);
        assertEquals("slice mode untouched by the failed leg", MODE_SKB_CHINESE,
                mount.switcher.getInputMode());
        assertEquals("exactly one dispatch, no retry/recursion", 1,
                KeyboardRuSaveInputModeNativeEntryFixture.dispatchCount);
    }

    /**
     * Missing-backup arm: production addHook must REFUSE the install
     * (HookEngine NOOP -> IllegalStateException
     * keyboard-ru-required-hook-not-installed); the recorded production
     * callback is kept without a backup for the fail-closed dispatch
     * control below.
     */
    private Mount armSaveHookExpectingRefusedInstall() throws Exception {
        // install.invoke wraps the production addHook throw in an
        // InvocationTargetException - unwrap and pin the production terminal.
        try {
            armSaveHook(false);
            fail("production addHook must refuse an install without a backup");
        } catch (java.lang.reflect.InvocationTargetException wrapper) {
            Throwable expected = wrapper.getCause();
            assertTrue("the production refusal is the addHook terminal",
                    expected instanceof IllegalStateException);
            assertEquals("keyboard-ru-required-hook-not-installed", expected.getMessage());
        }
        // armSaveHook already registered the callback in the native entry
        // BEFORE addHook threw (the bridge records it during hook()); keep
        // that saved mis-wired-state handle for the dispatch control.
        HookCallback callback = lastRecordedCallback;
        assertNotNull("recorded production callback retained after refused install", callback);
        // Re-register the saved handle: a mis-wired native side would still
        // dispatch it; the fixture.tearDown clears all state after the test.
        KeyboardRuSaveInputModeNativeEntryFixture.install(
                callback, HookCallback.class.getMethod("invoke", Object[].class));
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                new KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher();
        return new Mount(null, switcher);
    }

    /** Fallback faces for the contract ctor; never invoked on the save leg. */
    private static final class Dummy {
        int switchMode(int code, boolean longPress) {
            return 0;
        }

        Object load(int xml, int width, int height) {
            return null;
        }

        Object none() {
            return null;
        }
    }
}
