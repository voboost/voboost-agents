package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONArray;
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
import com.qinggan.app.qgime.SecondImeIdentity;

import ru.voboost.agents.AgentContractResolvedBindings;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutMapping;

/**
 * Stage-056 A11 CN IME identity slice (profile free11-cn-720, SDK30).
 *
 * Stage 054 proved on the retained A11 CN originals (primary
 * b77b3bbb... / second f64c1346...) that the A11 CN builds differ from
 * each other EXACTLY like the A09 pair (stage 052): identical 4541-class
 * DEX, only the two BuildConfig constants and the QingganIME
 * getCurrentDisplayId fallback branch (source line 3710), 632/638 zip
 * entries byte-identical. Stage 056 additionally proved the CHAIN REUSE
 * prerequisite: the A11 primary's {@code EnglishInputProcessor} — the
 * class whose verbatim {@code processKeyOriginal} body the stage-031
 * slice carries — is SEMANTICALLY IDENTICAL to the A09 build's
 * (instruction-level diff zero after stripping dex symbol-table indices;
 * stage-056 EnglishInputProcessor-semantic.diff, 0 lines).
 *
 * This suite binds that evidence at the A11 PROFILE SDK (30 — the A11 head
 * unit's device API, the same axis the settings-oem A11 suites run):
 *
 *  - identity: the A11 fixture pins both APK/DEX identities, the within-
 *    pair parity, the chain parity and the fallback pair (0/1) carried by
 *    the SAME test-owned {@code SecondImeIdentity} carrier (its strings
 *    were re-verified on the A11 binaries);
 *  - chain: the four InputConnection states (stock / hooked RU positive /
 *    wrong-target negative / cleanup) re-run under the A11 identity;
 *  - negative: a throwing hook fails CLOSED (IllegalStateException
 *    ime-hook-dispatch-failed), never a silent stock degrade.
 *
 * The raw stage-054/056 dex dumps are OEM evidence and are not retained in
 * this repository: the fixture carries their measured records, and the
 * suite checks that every path the fixture cites resolves and that the
 * recorded chain-parity diff stays empty.
 *
 * The arming fixture mirrors the stage-031/053 fixtures on purpose; the
 * pinned A09 test classes are left untouched. The A11 profile suite runs
 * ONLY this class (gradle --tests filter) — the A09 leaves are not A11
 * evidence. Evidence: stubs/fixtures/free11-cn-720/ime-a11cn-slice-manifest.json
 * + the profile binding in stubs/oem-evidence/test-matrix.json.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class KeyboardRuA11CnImeIdentitySliceTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q
    private static final int KEY_DIGIT_1 = 8;

    /** Fixture pinned by this suite (relative to the checkout root). */
    private static final String FIXTURE_REL =
            "stubs/fixtures/free11-cn-720/ime-a11cn-slice-manifest.json";

    /**
     * Recording NativeBridge double — verbatim mirror of the stage-031
     * fixture: the production HookCallback the agent installed is handed to
     * the test and the backup is the verbatim processKeyOriginal body.
     */
    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        int installed;

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            installed++;
            HookCallback cb = (HookCallback) callback;
            Method backup;
            if ("processKey".equals(target.getName())) {
                try {
                    backup =
                            EnglishInputProcessor.class.getDeclaredMethod(
                                    "processKeyOriginal",
                                    InputConnection.class,
                                    KeyEvent.class,
                                    boolean.class,
                                    boolean.class);
                } catch (NoSuchMethodException missing) {
                    throw new IllegalStateException("process-key-original-missing", missing);
                }
            } else {
                backup = (Method) target;
            }
            cb.setBackup(backup);
            callbacks.put(target.getName(), cb);
            return backup;
        }

        @Override
        public boolean unhook(Member target) {
            return true;
        }
    }

    /** Callback double whose dispatch always throws (fail-closed control). */
    public static final class ThrowingCallback {
        public void invoke(Object[] args) {
            throw new IllegalArgumentException("hook-boom");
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

    private static KeyEvent down(int code) {
        return new KeyEvent(1000L, 1000L, KeyEvent.ACTION_DOWN, code, 0);
    }

    private BaseInputConnection connection() {
        return new BaseInputConnection(editor, true);
    }

    private String bufferText(BaseInputConnection connection) {
        return String.valueOf(connection.getEditable());
    }

    private static final class PressResult {
        final boolean consumed;
        final String buffer;

        PressResult(boolean consumed, String buffer) {
            this.consumed = consumed;
            this.buffer = buffer;
        }
    }

    private PressResult press(int code, boolean upper, boolean realAction) {
        BaseInputConnection connection = connection();
        KeyEvent event = down(code);
        boolean consumed = processor.processKey(connection, event, upper, realAction);
        return new PressResult(consumed, bufferText(connection));
    }

    private PressResult press(int code) {
        return press(code, false, true);
    }

    private static String checkoutRoot() {
        String root = System.getProperty("voboostAgentsRoot");
        if (root == null || root.isEmpty()) {
            throw new IllegalStateException("voboostAgentsRoot-not-set");
        }
        return root;
    }

    private static JSONObject a11CnFixture() throws Exception {
        return new JSONObject(
                new String(
                        Files.readAllBytes(
                                Paths.get(checkoutRoot(), FIXTURE_REL)),
                        StandardCharsets.UTF_8));
    }

    /**
     * Arms the production processKey hook with the RU layout active — the
     * same production chain the stage-031/053 fixtures arm, at the A11
     * profile SDK (30).
     */
    private RecordingHooks armRuProcessKeyHook() throws Exception {
        ImeHookAdapter.Registry.clear();
        RecordingHooks hooks = new RecordingHooks();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "processor-process-key",
                EnglishInputProcessor.class.getMethod(
                        "processKey",
                        InputConnection.class,
                        KeyEvent.class,
                        boolean.class,
                        boolean.class));
        java.lang.reflect.Field lastKeyCode =
                EnglishInputProcessor.class.getDeclaredField("mLastKeyCode");
        lastKeyCode.setAccessible(true);
        handles.put("processor-last-key-code", lastKeyCode);
        handles.put("save-input-mode", Dummy.class.getDeclaredMethod("save", int.class));
        handles.put(
                "switch-mode-for-user-key",
                Dummy.class.getDeclaredMethod("switchMode", int.class, boolean.class));
        handles.put(
                "load-keyboard",
                Dummy.class.getDeclaredMethod("load", int.class, int.class, int.class));
        handles.put("pool-get-keyboard", Dummy.class.getDeclaredMethod("none"));
        handles.put("ime-response-soft-key", Dummy.class.getDeclaredMethod("none"));
        handles.put("container-update-input-mode", Dummy.class.getDeclaredMethod("none"));
        handles.put("keyboard-switch-qwerty", Dummy.class.getDeclaredMethod("none"));
        handles.put("keyboard-enable-toggle", Dummy.class.getDeclaredMethod("none"));
        handles.put("toggle-get-label", Dummy.class.getDeclaredMethod("none"));
        java.lang.reflect.Constructor<AgentContractResolvedBindings> ctor =
                AgentContractResolvedBindings.class.getDeclaredConstructor(Map.class);
        ctor.setAccessible(true);
        set(agent, "oemProfile", KeyboardOemContract.russian(ctor.newInstance(handles)));
        set(agent, "qwertyToJcuken", ruMapping());
        set(agent, "reflect", new ru.voboost.reflect.Reflect());
        Field fenceField = KeyboardRuAgent.class.getDeclaredField("callbackFence");
        fenceField.setAccessible(true);
        Object fence = fenceField.get(agent);
        fence.getClass().getMethod("open").invoke(fence);
        set(agent, "running", true);
        set(agent, "enabled", true);
        set(agent, "currentLayout", "ru");
        HookEngine engine = ru.voboost.agents.AgentHookEngineFixture.hookEngine(hooks);
        Method install =
                KeyboardRuAgent.class.getDeclaredMethod(
                        "installProcessKeyHook", HookEngine.class);
        install.setAccessible(true);
        install.invoke(agent, engine);
        HookCallback callback = hooks.callbacks.get("processKey");
        assertNotNull("production processKey callback installed", callback);
        ImeHookAdapter.Registry.install(
                callback, HookCallback.class.getMethod("invoke", Object[].class));
        return hooks;
    }

    private static Map<Integer, String> ruMapping() throws Exception {
        JSONObject template =
                new JSONObject(
                        new String(
                                Files.readAllBytes(
                                        Paths.get(
                                                checkoutRoot(),
                                                "src/main/java/ru/voboost/agents/keyboard/ru/"
                                                        + "KeyboardRuLayout.json")),
                                StandardCharsets.UTF_8));
        return KeyboardRuLayoutMapping.createQwertyToJcuken(template);
    }

    /** Fallback faces for the contract ctor; never invoked on the slice chain. */
    private static final class Dummy {
        void save(int mode) {}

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

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    // --- identity leaves -----------------------------------------------------

    @Test
    public void a11CnFixturePinsBinaryDexChainParityAndEvidence() throws Exception {
        JSONObject fixture = a11CnFixture();
        assertEquals("a11cn-ime-identity-slice", fixture.getString("sliceId"));
        assertEquals("free11-cn-720", fixture.getString("profile"));

        JSONObject binary = fixture.getJSONObject("binaryIdentity");
        assertEquals(
                "b77b3bbb192663568912cdabf2577edc1c2ce4ce3ceb942880d10ffa9c338a84",
                binary.getString("primaryApkSha256"));
        assertEquals(
                "f64c1346884d31415ebc5085bc820eee3b12d26f8bbf907e3937e49af69e3f7c",
                binary.getString("secondApkSha256"));
        assertEquals(15230043, binary.getInt("primaryApkSizeBytes"));
        assertEquals(15230047, binary.getInt("secondApkSizeBytes"));
        assertEquals(
                "3a04dd8e59c0502befe515cf15c766238622914d80060d7dd6a6da9623f07455",
                binary.getString("primaryDexSha256"));
        assertEquals(
                "a6a25235f8b03e7b26ceb68333d47121196156906a08a52b4fd41f4d52ea84f3",
                binary.getString("secondDexSha256"));
        assertEquals("com.qinggan.app.qgime", binary.getString("primaryPackage"));
        assertEquals("com.qinggan.app.qgime.second", binary.getString("secondPackage"));
        assertEquals("android.uid.system", binary.getString("sharedUserId"));
        assertEquals(30, binary.getInt("hostAndroidApi"));

        JSONObject parity = fixture.getJSONObject("dexParity");
        assertEquals(4541, parity.getInt("classCount"));
        assertTrue(parity.getBoolean("classSetsIdentical"));
        assertEquals("the A11 pair differs in exactly three pinned points",
                3, parity.getJSONArray("onlyCodeDifferences").length());

        JSONObject chain = fixture.getJSONObject("chainParity");
        assertTrue("chain parity must claim semantic identity",
                chain.getString("claim").contains("SEMANTICALLY IDENTICAL"));
        assertEquals("com.qinggan.app.qgime.EnglishInputProcessor (including the verbatim "
                + "processKeyOriginal body the stage-031 slice carries)",
                chain.getString("member"));

        JSONObject identity = fixture.getJSONObject("identitySlice");
        JSONObject ids = identity.getJSONObject("fallbackDisplayIds");
        assertEquals(0, ids.getInt("primary"));
        assertEquals(1, ids.getInt("second"));
        assertEquals(3710, identity.getInt("fallbackSourceLineDex"));
        assertEquals(2, fixture.getJSONArray("imeServices").length());

        // The raw stage-054/056 dex dumps the parity claims were proven on
        // are OEM evidence and are not retained in this checkout: the
        // fixture carries their measured records instead. A manifest
        // pointing nowhere is not evidence — every path it cites must
        // resolve — and the recorded chain-parity diff must stay EMPTY.
        String root = checkoutRoot();
        KeyboardRuImeSliceEvidence.assertCitationsResolve(fixture, root);
        KeyboardRuImeSliceEvidence.assertRecord(
                parity.getJSONObject("normalizedDumpDiff"), "054",
                "dexdump-d-normalized.diff", 54);
        KeyboardRuImeSliceEvidence.assertRecord(
                parity.getJSONObject("apkCrcDiff"), "054", "apk-crc.diff", 20);
        JSONArray chainEvidence = chain.getJSONArray("evidence");
        assertEquals(3, chainEvidence.length());
        KeyboardRuImeSliceEvidence.assertRecord(
                chainEvidence.getJSONObject(0), "056",
                "dexdump-d-EnglishInputProcessor-a09.txt", 153);
        KeyboardRuImeSliceEvidence.assertRecord(
                chainEvidence.getJSONObject(1), "056",
                "dexdump-d-EnglishInputProcessor-a11cn.txt", 153);
        KeyboardRuImeSliceEvidence.assertRecord(
                chainEvidence.getJSONObject(2), "056",
                "EnglishInputProcessor-semantic.diff", 0);
        assertEquals(
                "the chain-parity semantic diff must stay EMPTY (zero "
                        + "instruction-level differences)",
                0,
                chain.getInt("semanticDiffLines"));

        // The retained OEM matrix confirms this profile at the suite SDK and
        // binds every leaf of this class as its required offline acceptance.
        JSONObject matrix = KeyboardRuImeSliceEvidence.read(root,
                KeyboardRuImeSliceEvidence.MATRIX_REL);
        JSONObject matrixProfile = KeyboardRuImeSliceEvidence.matrixProfile(
                matrix, "free11-cn-720");
        assertEquals("confirmed-by-user", matrixProfile.getString("scope"));
        assertEquals(binary.getInt("hostAndroidApi"), matrixProfile.getInt("androidApi"));
        KeyboardRuImeSliceEvidence.assertLeavesRequired(
                matrix, "free11-cn-720", KeyboardRuA11CnImeIdentitySliceTest.class);
    }

    @Test
    public void identityConstantsMatchExactOriginDexStrings() throws Exception {
        // The identity mechanism was re-verified on the A11 CN binaries
        // (stage-054 normalized diff): the SAME strings carry the
        // discriminator in both generations.
        assertEquals("com.qinggan.app.qgime", SecondImeIdentity.PRIMARY_APPLICATION_ID);
        assertEquals("com.qinggan.app.qgime.second", SecondImeIdentity.SECOND_APPLICATION_ID);
        assertEquals("com.qinggan.app.qgime.second", SecondImeIdentity.IME_SECOND_NAME);
        assertEquals("release", SecondImeIdentity.PRIMARY_BUILD_TYPE);
        assertEquals("second", SecondImeIdentity.SECOND_BUILD_TYPE);
        JSONObject constants =
                a11CnFixture().getJSONObject("identitySlice").getJSONObject("constants");
        assertEquals(SecondImeIdentity.PRIMARY_APPLICATION_ID,
                constants.getString("primaryApplicationId"));
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID,
                constants.getString("secondApplicationId"));
        assertEquals(SecondImeIdentity.IME_SECOND_NAME, constants.getString("imeSecondName"));
        assertEquals(SecondImeIdentity.PRIMARY_BUILD_TYPE, constants.getString("primaryBuildType"));
        assertEquals(SecondImeIdentity.SECOND_BUILD_TYPE, constants.getString("secondBuildType"));
    }

    @Test
    public void fallbackDisplayIdSecondIsOneAndPrimaryIsZero() {
        // The ONLY code difference within the A11 pair, as the same
        // branch-limited translation proven on the A09 pair (the A11 dex
        // even dedupes identically, source line 3710).
        assertEquals(1, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.SECOND_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.PRIMARY_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(null));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId("com.qinggan.app.qgime.other"));
    }

    // --- InputConnection chain leaves (A11 CN identity reuse) ----------------

    @Test
    public void stockUnhookedProcessKeyCommitsStockGlyphUnderA11CnIdentity() {
        // No registration: the verbatim OEM body owns the buffer with the
        // origin English semantics — semantically identical to the A09 body
        // (chain parity), while the identity discriminators stay the pinned
        // pair (second -> 1, primary -> 0).
        PressResult result = press(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("q", result.buffer);
        assertEquals(1, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.SECOND_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.PRIMARY_APPLICATION_ID));
    }

    @Test
    public void hookedRuProcessKeyCommitsJcukenUnderA11CnIdentity() throws Exception {
        RecordingHooks hooks = armRuProcessKeyHook();
        PressResult result = press(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("й", result.buffer);
        Field last = EnglishInputProcessor.class.getDeclaredField("mLastKeyCode");
        last.setAccessible(true);
        assertEquals(KEY_Q, ((Integer) last.get(processor)).intValue());
        assertEquals(1, hooks.installed);
        assertEquals("A11 identity discriminator unchanged by the hook chain",
                1, SecondImeIdentity.fallbackDisplayId(
                        SecondImeIdentity.SECOND_APPLICATION_ID));
    }

    @Test
    public void wrongTargetKeyPassesThroughToStockUnderA11CnIdentity() throws Exception {
        armRuProcessKeyHook();
        BaseInputConnection connection = connection();
        KeyEvent event = down(KEY_DIGIT_1);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        assertEquals("1", bufferText(connection));
    }

    @Test
    public void clearedRegistryRestoresStockUnderA11CnIdentity() throws Exception {
        armRuProcessKeyHook();
        assertEquals("й", press(KEY_Q).buffer);
        ImeHookAdapter.Registry.clear();
        PressResult stock = press(KEY_Q);
        assertTrue(stock.consumed);
        assertEquals("q", stock.buffer);
    }

    @Test
    public void throwingHookFailsClosedWithoutSilentStockDegrade() throws Exception {
        ImeHookAdapter.Registry.install(
                new ThrowingCallback(),
                ThrowingCallback.class.getMethod("invoke", Object[].class));
        try {
            press(KEY_Q);
            fail("a throwing hook must fail closed, not run the stock body");
        } catch (IllegalStateException expected) {
            assertEquals("ime-hook-dispatch-failed", expected.getMessage());
            assertNotNull(expected.getCause());
            assertEquals("hook-boom", expected.getCause().getMessage());
        }
        assertEquals("", bufferText(connection()));
    }
}
