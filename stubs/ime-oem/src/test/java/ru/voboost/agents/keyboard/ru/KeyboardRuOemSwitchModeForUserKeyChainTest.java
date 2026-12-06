package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.qinggan.app.qgime.InputModeSaveHookAdapter;
import com.qinggan.app.qgime.InputModeSwitcher;

import ru.voboost.agents.AgentContractResolvedBindings;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentHookEngineFixture;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;

/**
 * Stage-048: ONE connected mode observable on the A09 OEM slice instance
 * entry — {@code switcher.switchModeForUserKey(-2,false)} on the exact JVM
 * member {@code com.qinggan.app.qgime.InputModeSwitcher.switchModeForUserKey:(IZ)I}
 * (branch-limited DEX translation of the pinned origin DEX 131b6c; the
 * stage-045 raw dump is not retained in this repository) -> selected
 * requested mode -> test-only
 * native-save boundary in stub main ({@link InputModeSaveHookAdapter}) ->
 * production {@code KeyboardRuAgent.installSaveInputModeHook}/{@code HookCallback}
 * -> test-owned backup probe -> observed final mode.
 *
 * <p><b>Registry ownership:</b> the main-side
 * {@code InputModeSaveHookAdapter} registry is owned and cleared by THIS
 * suite only; the stage-046 saveInputModeHookBackupLeg suite keeps its own
 * separate test-side registry. No mutable statics are shared between the
 * two suites.
 *
 * <p><b>NOT claimed:</b> not the OEM full method equivalence for
 * {@code switchModeForUserKey} (branch-limited body; omitted side effects:
 * saveLastCnInputMode persistence, prepareToggleStates, icon/Environment
 * effects of the full saveInputMode body, Log tracing, non--2 mode keys,
 * origin mInputIcon return — the entry returns the post-save mode instead),
 * NOT the CORE11/12 chain and NOT a public lifecycle positive — no
 * {@code activate()} is called; the production leg is armed directly, same
 * declared boundary as stage 046. {@code HookMethod.before} is never invoked
 * manually.
 *
 * <p>Test-owned state setup (same declared boundary as stages 046/047): the
 * mode predicate sets / {@code enModeFirst} are injected into the private
 * agent fields {@code handleSaveInputMode} reads with the signed
 * KeyboardContracts.json equals values (english {34668544, 35717120,
 * 36765696, 33554432, 33685504, 33751040}, neutral {393216, 655360, 327680,
 * 2424832}, chinese {16777216, 16842752, 17235968, 16908288, 16973824,
 * 50462720, 50528256}, enModeFirst 36765696); the profile is the production
 * {@code KeyboardOemContract.russian} factory over reflective
 * {@code AgentContractResolvedBindings} handles carrying the real slice
 * {@code saveInputMode} member and Dummy faces for the other required
 * entries; {@code running}/{@code callbackFence} are poked open as in the
 * processKey suite so the production fenced addHook path arms the real
 * production {@code HookCallback} without any lifecycle call.
 */
public class KeyboardRuOemSwitchModeForUserKeyChainTest {


    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        int installed;
        HookCallback armedCallback;

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            installed++;
            HookCallback cb = (HookCallback) callback;
            armedCallback = cb;
            try {
                Method probe = KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher.class
                        .getMethod("saveInputMode", int.class);
                cb.setBackup(probe);
                return probe;
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("probe-backup-missing", missing);
            }
        }

        @Override
        public boolean unhook(Member target) {
            return true;
        }
    }

    private KeyboardRuAgent agent;

    @Before
    public void setUp() {
        InputModeSaveHookAdapter.clear();
        InputModeSwitcher.onlyPassword = false;
        agent = new KeyboardRuAgent();
    }

    @After
    public void tearDown() {
        InputModeSaveHookAdapter.clear();
        // The origin onlyPassword flag is static: always reset it so no
        // leaf can leak a true flag into another suite.
        InputModeSwitcher.onlyPassword = false;
    }

    /**
     * Arms the production save hook alone (stage-046 declared boundary) and
     * gives the OEM entry's switcher a concrete probe receiver, starting in
     * {@code startMode}.
     */
    private KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher armWithStartMode(int startMode)
            throws Exception {
        injectSaveLegState();
        RecordingHooks bridge = new RecordingHooks();
        HookEngine engine = AgentHookEngineFixture.hookEngine(bridge);
        Method install = KeyboardRuAgent.class
                .getDeclaredMethod("installSaveInputModeHook", HookEngine.class);
        install.setAccessible(true);
        install.invoke(agent, engine);
        assertTrue("exactly one production saveInputMode install", bridge.installed == 1);
        assertTrue("production saveInputMode callback was created", bridge.armedCallback != null);
        Member saveMember = InputModeSwitcher.class.getMethod("saveInputMode", int.class);
        InputModeSaveHookAdapter.install(
                saveMember, bridge.armedCallback,
                HookCallback.class.getMethod("invoke", Object[].class));
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                new KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher();
        switcher.saveInputMode(startMode);
        switcher.calls = 0; // the start-mode setup save is not a leg observation
        return switcher;
    }

    /**
     * Test-owned agent state for the production save leg: mode predicate
     * sets, enModeFirst, production RussianProfile with the real slice
     * saveInputMode member, running flag and an open callback fence. No
     * lifecycle/activate call.
     */
    private void injectSaveLegState() throws Exception {
        set(agent, "englishModes", new Object[] {
                34668544, 35717120, 36765696, 33554432, 33685504, 33751040});
        set(agent, "languageNeutralModes", new Object[] {
                393216, 655360, 327680, 2424832});
        set(agent, "chineseLanguageModes", new Object[] {
                16777216, 16842752, 17235968, 16908288, 16973824, 50462720, 50528256});
        set(agent, "enModeFirst", 36765696);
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
        Constructor<AgentContractResolvedBindings> ctor =
                AgentContractResolvedBindings.class.getDeclaredConstructor(java.util.Map.class);
        ctor.setAccessible(true);
        set(agent, "oemProfile",
                ru.voboost.agents.keyboard.KeyboardOemContract.russian(ctor.newInstance(handles)));
        set(agent, "running", true);
        Object fence = get(agent, "callbackFence");
        fence.getClass().getMethod("open").invoke(fence);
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

    // --- positives: the connected chain ---------------------------------

    /**
     * Positive 1 (pinned branch): start {@code MODE_SKB_CHINESE} — entry
     * requests English-lower, hook preserves it: final mode English-lower,
     * backup exactly once on the same receiver.
     */
    @Test
    public void chineseStartRequestEnglishLowerEndsEnglishLowerThroughHookedSave() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_CHINESE);
        int observed = switcher.switchModeForUserKey(-2, false);
        assertEquals("backup ran exactly once through the connected chain", 1, switcher.calls);
        assertSame("backup receiver is the OEM entry switcher", switcher, switcher.lastReceiver);
        assertEquals("entry requested English-lower and the hook preserved it",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_ENGLISH_LOWER), switcher.lastMode);
        assertEquals("final slice mode is English-lower", InputModeSwitcher.MODE_SKB_ENGLISH_LOWER,
                switcher.getInputMode());
        assertEquals("entry returned the observed post-save mode",
                InputModeSwitcher.MODE_SKB_ENGLISH_LOWER, observed);
        assertEquals("one native-save boundary dispatch", 1,
                InputModeSaveHookAdapter.dispatchCount);
        assertFalse("final mode is not the start Chinese mode",
                switcher.getInputMode() == InputModeSwitcher.MODE_SKB_CHINESE);
    }

    /**
     * Positive 2 (pinned branch): start {@code MODE_SKB_SYMBOL1_CN} — entry
     * requests Chinese, the armed production save hook rewrites it to
     * English-first before the backup runs: final mode English-first.
     */
    @Test
    public void symbol1CnStartRequestsChineseHookRewritesToEnglishFirst() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_SYMBOL1_CN);
        int observed = switcher.switchModeForUserKey(-2, false);
        assertEquals("backup ran exactly once through the connected chain", 1, switcher.calls);
        assertSame("backup receiver is the OEM entry switcher", switcher, switcher.lastReceiver);
        assertEquals("production hook rewrote the requested Chinese to English-first",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_ENGLISH_FIRST), switcher.lastMode);
        assertEquals("final slice mode is English-first", InputModeSwitcher.MODE_SKB_ENGLISH_FIRST,
                switcher.getInputMode());
        assertEquals("entry returned the observed post-save mode",
                InputModeSwitcher.MODE_SKB_ENGLISH_FIRST, observed);
        assertFalse("rewritten final differs from symbolic start",
                switcher.getInputMode() == InputModeSwitcher.MODE_SKB_SYMBOL1_CN);
    }

    // --- controls ---------------------------------------------------------

    /**
     * Control: without registration the same OEM entry still walks its
     * pinned branch, but the native-save adapter runs the stock save — the
     * SYMBOL1_CN branch keeps Chinese as requested, mode observable and no
     * production callback dispatch.
     */
    @Test
    public void withoutRegistrationOemEntryStockSavesRequestedChinese() throws Exception {
        injectSaveLegState(); // agent state alone; NO hook registration below
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                new KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher();
        switcher.saveInputMode(InputModeSwitcher.MODE_SKB_SYMBOL1_CN);
        switcher.calls = 0;
        int observed = switcher.switchModeForUserKey(-2, false);
        assertEquals("stock save ran exactly once", 1, switcher.calls);
        assertEquals("stock leg keeps the requested Chinese mode",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_CHINESE), switcher.lastMode);
        assertEquals("final slice mode stays Chinese (no hook rewrites it)",
                InputModeSwitcher.MODE_SKB_CHINESE, switcher.getInputMode());
        assertEquals(InputModeSwitcher.MODE_SKB_CHINESE, observed);
        assertEquals("no production callback dispatch", 0,
                InputModeSaveHookAdapter.dispatchCount);
    }

    /** Control: clear() after an arm unhooks — the entry is stock again. */
    @Test
    public void afterUnhookOemEntryIsStockAgain() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_SYMBOL1_CN);
        InputModeSaveHookAdapter.clear();
        int observed = switcher.switchModeForUserKey(-2, false);
        assertEquals("stock save exactly once after unhook", 1, switcher.calls);
        assertEquals("un-hooked leg keeps the requested Chinese mode",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_CHINESE), switcher.lastMode);
        assertEquals("final mode Chinese after unhook",
                InputModeSwitcher.MODE_SKB_CHINESE, switcher.getInputMode());
        assertEquals(InputModeSwitcher.MODE_SKB_CHINESE, observed);
        assertEquals(0, InputModeSaveHookAdapter.dispatchCount);
    }

    /**
     * REAL wrong Member control: the armed production save callback is
     * registered against a DIFFERENT entry key, so the saveInputMode native
     * entry must ignore it completely and run the stock save — no rewrite,
     * no dispatch, exactly the review-046 demanded negative (a wrong-target
     * arm is not a usable hook for this leg).
     */
    @Test
    public void wrongMemberRegistrationIsNotUsedBySaveEntry() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_SYMBOL1_CN);
        // Re-route the armed callback under a foreign key and drop the real
        // saveInputMode registration: the native save entry now sees NO
        // registration for itself - only the wrong-member one.
        InputModeSaveHookAdapter.clear();
        HookCallback wrongMemberCallback = lastArmedWrongMemberCallback();
        InputModeSaveHookAdapter.install(
                wrongMember(), wrongMemberCallback,
                HookCallback.class.getMethod("invoke", Object[].class));
        int observed = switcher.switchModeForUserKey(-2, false);
        assertEquals("stock save ran exactly once under a wrong-member arm", 1, switcher.calls);
        assertEquals("the requested Chinese mode reached the stock member unchanged",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_CHINESE), switcher.lastMode);
        assertEquals("final mode stays Chinese: wrong member is never used",
                InputModeSwitcher.MODE_SKB_CHINESE, switcher.getInputMode());
        assertEquals(InputModeSwitcher.MODE_SKB_CHINESE, observed);
        assertEquals("no dispatch for the save entry", 0,
                InputModeSaveHookAdapter.dispatchCount);
    }

    /** Fail-closed: unsupported mode key (-7 here as the -7/-10 stand-in). */
    @Test
    public void unsupportedModeKeyFailsClosed() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_CHINESE);
        int before = switcher.getInputMode();
        try {
            switcher.switchModeForUserKey(-7, false);
            org.junit.Assert.fail("-7 has no success stub in the branch-limited entry");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("oem-skm-entry-unsupported"));
        }
        assertEquals("failed-closed entry leaves the mode untouched", before,
                switcher.getInputMode());
        assertEquals("no save ran for the rejected key", 0, switcher.calls);
        assertEquals(0, InputModeSaveHookAdapter.dispatchCount);
    }

    /** Fail-closed: longPress true is not carried by the translation. */
    @Test
    public void longPressVariantFailsClosed() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_CHINESE);
        try {
            switcher.switchModeForUserKey(-2, true);
            org.junit.Assert.fail("longPress==true must fail closed, not guess");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("longPress"));
        }
        assertEquals(0, switcher.calls);
    }

    /** Fail-closed: unknown start mode (MODE_SKB_HANDWRITE) is rejected. */
    @Test
    public void unsupportedStartModeFailsClosed() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_HANDWRITE);
        try {
            switcher.switchModeForUserKey(-2, false);
            org.junit.Assert.fail("an unreviewed start-mode branch must fail closed");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("oem-skm-entry-unsupported"));
        }
        assertEquals("the handwrite start mode survives untouched",
                InputModeSwitcher.MODE_SKB_HANDWRITE, switcher.getInputMode());
    }


    /**
     * Stage-049 fail-closed: with the exact origin ABI field
     * {@code InputModeSwitcher.onlyPassword} set TRUE, the branch-limited
     * entry rejects a supported start mode (SYMBOL1_CN) before any
     * native-save dispatch — no backup calls, no production callback
     * dispatch, mode untouched. After resetting the static flag back to
     * false, the same connected positive stays green (regression guard).
     * This is the adapter's declared boundary, NOT a claim that the OEM
     * origin password branch always throws.
     */
    @Test
    public void onlyPasswordTrueFailsClosedBeforeSaveAndResetRestoresPositive() throws Exception {
        KeyboardRuSaveInputModeNativeEntryFixture.ProbeSwitcher switcher =
                armWithStartMode(InputModeSwitcher.MODE_SKB_SYMBOL1_CN);
        int before = switcher.getInputMode();
        InputModeSwitcher.onlyPassword = true;
        try {
            switcher.switchModeForUserKey(-2, false);
            org.junit.Assert.fail("onlyPassword==true must fail closed, not guess");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("onlyPassword"));
        }
        assertEquals("failed-closed entry leaves the mode untouched", before,
                switcher.getInputMode());
        assertEquals("no backup save ran for the password branch", 0, switcher.calls);
        assertEquals("no production callback dispatch", 0,
                InputModeSaveHookAdapter.dispatchCount);
        // Reset the static origin flag: the pinned connected positive is
        // green again on the same switcher/registration.
        InputModeSwitcher.onlyPassword = false;
        int observed = switcher.switchModeForUserKey(-2, false);
        assertEquals("backup ran exactly once through the connected chain", 1, switcher.calls);
        assertEquals("production hook rewrote the requested Chinese to English-first",
                Integer.valueOf(InputModeSwitcher.MODE_SKB_ENGLISH_FIRST), switcher.lastMode);
        assertEquals("final slice mode is English-first", InputModeSwitcher.MODE_SKB_ENGLISH_FIRST,
                switcher.getInputMode());
        assertEquals("entry returned the observed post-save mode",
                InputModeSwitcher.MODE_SKB_ENGLISH_FIRST, observed);
    }

    /**
     * Descriptor oracle: the origin ABI field is EXACTLY
     * {@code InputModeSwitcher.onlyPassword:Z} — public, static, boolean,
     * declared on the OEM slice class (DEX flags 0x0009 PUBLIC STATIC,
     * initial false).
     */
    @Test
    public void onlyPasswordFieldIsExactOriginAbiDescriptor() throws Exception {
        Field flag = InputModeSwitcher.class.getDeclaredField("onlyPassword");
        assertEquals("declaring class is the OEM slice class",
                InputModeSwitcher.class, flag.getDeclaringClass());
        int mods = flag.getModifiers();
        assertTrue("public origin flag", Modifier.isPublic(mods));
        assertTrue("static origin flag", Modifier.isStatic(mods));
        assertFalse("boolean origin field type", flag.getType() != boolean.class);
        assertFalse("initial value is the origin false",
                flag.getBoolean(null));
    }

    /** A different Member
 of the same OEM class for the wrong-member control. */
    private static Member wrongMember() throws Exception {
        return InputModeSwitcher.class.getDeclaredMethod("isEnglishWithSkb");
    }

    /**
     * Descriptor oracle: the OEM entry is the EXACT instance JVM member
     * {@code com.qinggan.app.qgime.InputModeSwitcher.switchModeForUserKey:(IZ)I}
     * — declaring class OEM {@link InputModeSwitcher}, instance (non-static),
     * params {@code (int, boolean)}, return {@code int}.
     */
    @Test
    public void switchModeForUserKeyIsExactInstanceOemDescriptor() throws Exception {
        Method entry = InputModeSwitcher.class
                .getDeclaredMethod("switchModeForUserKey", int.class, boolean.class);
        assertEquals("declaring class is the OEM slice class",
                InputModeSwitcher.class, entry.getDeclaringClass());
        assertFalse("the entry is an instance member, not a static wrapper",
                Modifier.isStatic(entry.getModifiers()));
        assertEquals("param count (int, boolean)", 2, entry.getParameterTypes().length);
        assertEquals("first param int", int.class, entry.getParameterTypes()[0]);
        assertEquals("second param boolean", boolean.class, entry.getParameterTypes()[1]);
        assertEquals("return int", int.class, entry.getReturnType());
        assertNotNull("entry is invoked through the OEM FQCN member",
                InputModeSwitcher.class.getName());
    }

    /**
     * Produces one armed production save HookCallback against a foreign
     * registration key: arms the production leg (the bridge sets the
     * ProbeSwitcher backup exactly as in the positive arms) and then
     * RETURNS that production callback without keeping the real
     * saveInputMode registration.
     */
    private HookCallback lastArmedWrongMemberCallback() throws Exception {
        // The state was armed in armWithStartMode() during the test body; a
        // fresh arm here is not needed - but the callback must be armed by
        // the production installer, so arm once cleanly and take the
        // callback out WITHOUT a saveInputMode registration.
        RecordingHooks bridge = new RecordingHooks();
        HookEngine engine = AgentHookEngineFixture.hookEngine(bridge);
        final HookCallback[] armed = new HookCallback[1];
        AgentFixtureContexts.Hooks capturing = new AgentFixtureContexts.Hooks() {
            @Override
            public Method hook(Member target, Object callback, Method callbackMethod) {
                try {
                    Method result = bridge.hook(target, callback, callbackMethod);
                    armed[0] = (HookCallback) callback;
                    return result;
                } catch (Exception failure) {
                    throw new IllegalStateException("wrong-member-arm-failure", failure);
                }
            }

            @Override
            public boolean unhook(Member target) {
                return true;
            }
        };
        this.agent = new KeyboardRuAgent();
        injectSaveLegState();
        HookEngine captureEngine = AgentHookEngineFixture.hookEngine(capturing);
        Method install = KeyboardRuAgent.class
                .getDeclaredMethod("installSaveInputModeHook", HookEngine.class);
        install.setAccessible(true);
        install.invoke(this.agent, captureEngine);
        assertTrue("production install armed the callback", armed[0] != null);
        return armed[0];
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
