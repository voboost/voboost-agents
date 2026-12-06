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
import org.junit.Assume;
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
 * Stage-057 A11 RU IME identity slice (profiles free11-ru-rc71 and
 * free11-ru-rc1, SDK30).
 *
 * Stage 055 proved on the retained RU originals that BOTH RU primary/second
 * pairs differ exactly like the A09 and A11 CN pairs (stages 052/054):
 * identical class sets (rc71 4530, rc1 4537), only the two BuildConfig
 * constants and the QingganIME getCurrentDisplayId fallback branch (source
 * line 3710), 632/638 zip entries byte-identical. The chain reuse
 * prerequisite is proven per profile: each RU primary's
 * {@code EnglishInputProcessor} — the class whose verbatim
 * {@code processKeyOriginal} body the stage-031 slice carries — is
 * SEMANTICALLY IDENTICAL to the A09 build's (empty instruction-level
 * diffs; stage-057, 0 lines each). The raw stage-055/056/057 dex dumps are
 * OEM evidence and are not retained in this repository: the fixture
 * carries their measured records, and the suite checks that every path
 * the fixture cites resolves and that the recorded chain-parity diff
 * stays empty.
 *
 * ONE test class serves both RU profiles: the gate passes
 * {@code -PoemProfile} per profile suite, the module exposes it as the
 * {@code oemProfile} system property, and the fixture
 * {@code stubs/fixtures/<oemProfile>/ime-a11ru-<tag>-slice-manifest.json}
 * pins THAT profile's binary/dex identity and chain parity. Anything other
 * than the two RU profiles fails closed.
 *
 * Leaves: identity (fixture pinning incl. the recorded empty chain-parity
 * diff and the profile binding in the retained OEM matrix,
 * exact constants, fallback pair 0/1) + the four
 * InputConnection states (stock / hooked RU positive / wrong-target /
 * cleanup) + the throwing-hook fail-closed control — all under the RU
 * profile identity. Arming mirrors the stage-031/053/056 fixtures; the
 * pinned earlier test classes are left untouched.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class KeyboardRuA11RuImeIdentitySliceTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q
    private static final int KEY_DIGIT_1 = 8;

    /** The only profiles this class may execute under (fail-closed). */
    private static final java.util.Set<String> RU_PROFILES =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "free11-ru-rc71", "free11-ru-rc1"));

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

    /**
     * The profile the gate passed for THIS suite run (fail-closed). Only the
     * OEM gate may execute this class: it always binds -PoemProfile to one
     * of the RU profiles. A plain run (`check`/bare test task, no profile)
     * would previously throw; the class is meaningless outside its profile
     * fixture, so it skips LOUDLY there instead of failing the build.
     */
    private static String ruProfile() {
        String profile = System.getProperty("oemProfile");
        if (profile == null || !RU_PROFILES.contains(profile)) {
            Assume.assumeTrue(
                    "oem-profile-not-a11-ru (this class runs only inside the "
                            + "OEM gate with -PoemProfile): " + profile,
                    false);
            throw new IllegalStateException(
                    "oem-profile-not-a11-ru: " + profile);
        }
        return profile;
    }

    private static JSONObject ruFixture() throws Exception {
        String profile = ruProfile();
        String tag = profile.replace("free11-ru-", "");
        return new JSONObject(
                new String(
                        Files.readAllBytes(
                                Paths.get(
                                        checkoutRoot(),
                                        "stubs/fixtures/" + profile
                                                + "/ime-a11ru-" + tag
                                                + "-slice-manifest.json")),
                        StandardCharsets.UTF_8));
    }

    /**
     * Arms the production processKey hook with the RU layout active — the
     * same production chain the stage-031/053/056 fixtures arm, at the RU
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
    public void ruFixturePinsBinaryDexChainParityAndEvidence() throws Exception {
        String profile = ruProfile();
        JSONObject fixture = ruFixture();
        assertEquals(profile, fixture.getString("profile"));
        assertEquals("a11ru-" + profile.replace("free11-ru-", "")
                + "-ime-identity-slice", fixture.getString("sliceId"));

        JSONObject binary = fixture.getJSONObject("binaryIdentity");
        assertEquals("com.qinggan.app.qgime", binary.getString("primaryPackage"));
        assertEquals("com.qinggan.app.qgime.second", binary.getString("secondPackage"));
        assertEquals("android.uid.system", binary.getString("sharedUserId"));
        assertEquals(30, binary.getInt("hostAndroidApi"));
        assertEquals(26, binary.getInt("sdkVersion"));
        assertEquals(28, binary.getInt("targetSdkVersion"));
        // Both APK SHAs must be the exact 64-hex pinned strings (the fixture
        // carries them per profile; exact values are pinned in the matrix
        // review artifacts — here we pin shape + parity facts that must hold
        // for BOTH RU profiles).
        assertEquals(64, binary.getString("primaryApkSha256").length());
        assertEquals(64, binary.getString("secondApkSha256").length());
        assertEquals(64, binary.getString("primaryDexSha256").length());
        assertEquals(64, binary.getString("secondDexSha256").length());

        JSONObject parity = fixture.getJSONObject("dexParity");
        assertTrue(parity.getBoolean("classSetsIdentical"));
        assertEquals("the RU pair differs in exactly three pinned points",
                3, parity.getJSONArray("onlyCodeDifferences").length());

        JSONObject chain = fixture.getJSONObject("chainParity");
        assertTrue("chain parity must claim semantic identity",
                chain.getString("claim").contains("SEMANTICALLY IDENTICAL"));

        JSONObject identity = fixture.getJSONObject("identitySlice");
        JSONObject ids = identity.getJSONObject("fallbackDisplayIds");
        assertEquals(0, ids.getInt("primary"));
        assertEquals(1, ids.getInt("second"));
        assertEquals(3710, identity.getInt("fallbackSourceLineDex"));
        assertEquals(2, fixture.getJSONArray("imeServices").length());

        // The raw stage-055/056/057 dex dumps the parity claims were proven
        // on are OEM evidence and are not retained in this checkout: the
        // fixture carries their measured records instead. A manifest
        // pointing nowhere is not evidence — every path it cites must
        // resolve — and the recorded chain-parity diff must stay EMPTY.
        String root = checkoutRoot();
        String tag = profile.replace("free11-ru-", "");
        KeyboardRuImeSliceEvidence.assertCitationsResolve(fixture, root);
        KeyboardRuImeSliceEvidence.assertRecord(
                parity.getJSONObject("normalizedDumpDiff"), "055",
                "dexdump-d-normalized-" + tag + ".diff", 54);
        JSONArray chainEvidence = chain.getJSONArray("evidence");
        assertEquals(2, chainEvidence.length());
        KeyboardRuImeSliceEvidence.assertRecord(
                chainEvidence.getJSONObject(0), "056",
                "dexdump-d-EnglishInputProcessor-a09-semantic.txt", 153);
        KeyboardRuImeSliceEvidence.assertRecord(
                chainEvidence.getJSONObject(1), "057",
                "EnglishInputProcessor-semantic-a09-vs-" + tag + ".diff", 0);
        assertEquals(
                "the chain-parity semantic diff must stay EMPTY (zero "
                        + "instruction-level differences)",
                0,
                chain.getInt("semanticDiffLines"));

        // The retained OEM matrix confirms this profile at the suite SDK and
        // binds every leaf of this class as its required offline acceptance.
        JSONObject matrix = KeyboardRuImeSliceEvidence.read(root,
                KeyboardRuImeSliceEvidence.MATRIX_REL);
        JSONObject matrixProfile = KeyboardRuImeSliceEvidence.matrixProfile(matrix, profile);
        assertEquals("confirmed-by-user", matrixProfile.getString("scope"));
        assertEquals(binary.getInt("hostAndroidApi"), matrixProfile.getInt("androidApi"));
        KeyboardRuImeSliceEvidence.assertLeavesRequired(
                matrix, profile, KeyboardRuA11RuImeIdentitySliceTest.class);
    }

    @Test
    public void identityConstantsMatchExactOriginDexStrings() throws Exception {
        // The identity mechanism was re-verified on the RU binaries
        // (stage-055 normalized diffs): the SAME strings carry the
        // discriminator in every generation.
        assertEquals("com.qinggan.app.qgime", SecondImeIdentity.PRIMARY_APPLICATION_ID);
        assertEquals("com.qinggan.app.qgime.second", SecondImeIdentity.SECOND_APPLICATION_ID);
        assertEquals("com.qinggan.app.qgime.second", SecondImeIdentity.IME_SECOND_NAME);
        assertEquals("release", SecondImeIdentity.PRIMARY_BUILD_TYPE);
        assertEquals("second", SecondImeIdentity.SECOND_BUILD_TYPE);
        JSONObject constants =
                ruFixture().getJSONObject("identitySlice").getJSONObject("constants");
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
        // The ONLY code difference within the RU pair, as the same
        // branch-limited translation proven on the A09/A11 CN pairs.
        assertEquals(1, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.SECOND_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.PRIMARY_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(null));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId("com.qinggan.app.qgime.other"));
    }

    // --- InputConnection chain leaves (RU identity reuse) --------------------

    @Test
    public void stockUnhookedProcessKeyCommitsStockGlyphUnderRuIdentity() {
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
    public void hookedRuProcessKeyCommitsJcukenUnderRuIdentity() throws Exception {
        RecordingHooks hooks = armRuProcessKeyHook();
        PressResult result = press(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("й", result.buffer);
        Field last = EnglishInputProcessor.class.getDeclaredField("mLastKeyCode");
        last.setAccessible(true);
        assertEquals(KEY_Q, ((Integer) last.get(processor)).intValue());
        assertEquals(1, hooks.installed);
        assertEquals("RU identity discriminator unchanged by the hook chain",
                1, SecondImeIdentity.fallbackDisplayId(
                        SecondImeIdentity.SECOND_APPLICATION_ID));
    }

    @Test
    public void wrongTargetKeyPassesThroughToStockUnderRuIdentity() throws Exception {
        armRuProcessKeyHook();
        BaseInputConnection connection = connection();
        KeyEvent event = down(KEY_DIGIT_1);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        assertEquals("1", bufferText(connection));
    }

    @Test
    public void clearedRegistryRestoresStockUnderRuIdentity() throws Exception {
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
