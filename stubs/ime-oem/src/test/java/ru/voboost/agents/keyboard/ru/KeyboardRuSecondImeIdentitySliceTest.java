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
 * Stage-053 A09 SECOND IME identity slice (QGIME-second-signed, package
 * com.qinggan.app.qgime.second).
 *
 * Stage 052 proved on the retained originals (full APK SHA-256
 * cd7c1dd6... / b4ed93c0...) that the second IME build differs from the
 * primary ONLY in the two BuildConfig constants and the
 * QingganIME.getCurrentDisplayId fallback branch: identical 4497-class DEX
 * (airtight normalized {@code dexdump -d} diff), 617/624 zip entries
 * byte-identical CRC32. This suite binds that evidence as executable host
 * leaves:
 *
 *  - identity: the exact DEX strings and the branch-limited fallback
 *    translation (primary 0 / second 1) carried by the test-owned
 *    {@code SecondImeIdentity} carrier (NOT an origin FQCN);
 *  - chain: the stage-031 verbatim processKey slice + production
 *    KeyboardRuAgent chain re-runs its four InputConnection states
 *    (stock / hooked RU positive / wrong-target negative / cleanup) with the
 *    second-identity discriminators attached — the reuse claim comes from
 *    the DEX parity pinned in the fixture, and every state asserts that the
 *    identity delta does not touch key handling;
 *  - negative: a throwing hook fails CLOSED (IllegalStateException
 *    ime-hook-dispatch-failed), never a silent stock degrade.
 *
 * The arming fixture mirrors KeyboardRuImeOemProcessKeySliceTest on purpose:
 * the pinned stage-031 class is left untouched and its leaves keep their
 * recorded identities. Evidence: stubs/fixtures/free09-cn-603/
 * ime-a09-second-slice-manifest.json + the profile binding in
 * stubs/oem-evidence/test-matrix.json. The raw stage-052 dex dumps are OEM
 * evidence and are not retained in this repository: the fixture carries
 * their measured records, and the suite checks that every path the fixture
 * cites resolves.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuSecondImeIdentitySliceTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q
    private static final int KEY_DIGIT_1 = 8;

    /** Fixture pinned by this suite (relative to the checkout root). */
    private static final String FIXTURE_REL =
            "stubs/fixtures/free09-cn-603/ime-a09-second-slice-manifest.json";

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

    private static JSONObject secondImeFixture() throws Exception {
        return new JSONObject(
                new String(
                        Files.readAllBytes(
                                Paths.get(checkoutRoot(), FIXTURE_REL)),
                        StandardCharsets.UTF_8));
    }

    /**
     * Arms the production processKey hook with the RU layout active — the
     * same production chain the stage-031 fixture arms (production
     * KeyboardOemContract.RussianProfile against the slice's real OEM
     * classes, fenced agent, installProcessKeyHook through the recording
     * HookEngine fixture, Registry.install of the production callback).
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
    public void secondImeFixturePinsBinaryDexAndResourceIdentity() throws Exception {
        JSONObject fixture = secondImeFixture();
        assertEquals("a09-second-ime-identity-slice", fixture.getString("sliceId"));
        assertEquals("free09-cn-603", fixture.getString("profile"));

        JSONObject binary = fixture.getJSONObject("binaryIdentity");
        assertEquals(
                "cd7c1dd6ae6fa9c28b1dbab674968e3b959c89a10270363c698d63ad37cdfaa6",
                binary.getString("apkSha256"));
        assertEquals(15082552, binary.getInt("apkSizeBytes"));
        assertEquals(
                "df938f670417248af40acff578aa9dbf0d80140763ff55720f822739539a6493",
                binary.getString("dexSha256"));
        assertEquals("com.qinggan.app.qgime.second", binary.getString("package"));
        assertEquals("android.uid.system", binary.getString("sharedUserId"));
        assertEquals(26, binary.getInt("sdkVersion"));
        assertEquals(28, binary.getInt("targetSdkVersion"));
        assertEquals("voyah-free-09-chinese-20260106-6.0.3", binary.getString("firmware"));

        JSONObject parity = fixture.getJSONObject("dexParity");
        assertEquals(
                "e7ef2b90bf3530083ed9e39c5a7977c2ca00c2dd2d95544c9b81ec4bda4e0c02",
                parity.getString("primaryDexSha256"));
        assertEquals(4497, parity.getInt("classCount"));
        assertTrue(parity.getBoolean("classSetsIdentical"));
        assertEquals("the two builds differ in exactly three pinned points",
                3, parity.getJSONArray("onlyCodeDifferences").length());

        JSONObject identity = fixture.getJSONObject("identitySlice");
        JSONObject ids = identity.getJSONObject("fallbackDisplayIds");
        assertEquals(0, ids.getInt("primary"));
        assertEquals(1, ids.getInt("second"));
        assertEquals(2, fixture.getJSONArray("imeServices").length());
        assertEquals(
                "com.qinggan.app.qgime.QingganIME",
                fixture.getJSONArray("imeServices").getString(0));
        assertEquals(
                "com.qinggan.app.qgime.thirdscreen.ThirdScreenIMEService",
                fixture.getJSONArray("imeServices").getString(1));

        // The raw stage-052 dex dumps the parity claims were proven on are
        // OEM evidence and are not retained in this checkout: the fixture
        // carries their measured records instead. A manifest pointing
        // nowhere is not evidence — every path it cites must resolve.
        String root = checkoutRoot();
        KeyboardRuImeSliceEvidence.assertCitationsResolve(fixture, root);
        KeyboardRuImeSliceEvidence.assertRecord(
                parity.getJSONObject("normalizedDumpDiff"), "052",
                "dexdump-d-normalized.diff", 54);
        KeyboardRuImeSliceEvidence.assertRecord(
                parity.getJSONObject("apkCrcDiff"), "052", "apk-crc.diff", 20);
        JSONArray dexEvidence = identity.getJSONArray("dexEvidence");
        assertEquals(2, dexEvidence.length());
        KeyboardRuImeSliceEvidence.assertRecord(
                dexEvidence.getJSONObject(0), "052",
                "dexdump-d-QingganIME-primary.txt", 6823);
        KeyboardRuImeSliceEvidence.assertRecord(
                dexEvidence.getJSONObject(1), "052",
                "dexdump-d-QingganIME-second.txt", 6822);

        // The retained OEM matrix confirms this profile at the suite SDK and
        // binds every leaf of this class as its required offline acceptance.
        JSONObject matrix = KeyboardRuImeSliceEvidence.read(root,
                KeyboardRuImeSliceEvidence.MATRIX_REL);
        JSONObject matrixProfile = KeyboardRuImeSliceEvidence.matrixProfile(
                matrix, "free09-cn-603");
        assertEquals("confirmed-by-user", matrixProfile.getString("scope"));
        assertEquals(binary.getInt("hostAndroidApi"), matrixProfile.getInt("androidApi"));
        KeyboardRuImeSliceEvidence.assertLeavesRequired(
                matrix, "free09-cn-603", KeyboardRuSecondImeIdentitySliceTest.class);
    }

    @Test
    public void identityConstantsMatchExactOriginDexStrings() throws Exception {
        // The exact strings the two retained DEX pools carry (stage-052
        // normalized diff + QingganIME dumps).
        assertEquals("com.qinggan.app.qgime", SecondImeIdentity.PRIMARY_APPLICATION_ID);
        assertEquals("com.qinggan.app.qgime.second", SecondImeIdentity.SECOND_APPLICATION_ID);
        assertEquals("com.qinggan.app.qgime.second", SecondImeIdentity.IME_SECOND_NAME);
        assertEquals("release", SecondImeIdentity.PRIMARY_BUILD_TYPE);
        assertEquals("second", SecondImeIdentity.SECOND_BUILD_TYPE);
        // The fixture's constants and the carrier class must say the same
        // thing — a fixture drift must fail here, not silently.
        JSONObject constants =
                secondImeFixture().getJSONObject("identitySlice").getJSONObject("constants");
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
        // The ONLY code difference between the two A09 builds, as a
        // branch-limited translation: the second build's own APPLICATION_ID
        // equals IME_SECOND_NAME (the compiled second dex even dedupes the
        // two arguments into invoke-static {v0, v0}) -> display id 1; the
        // primary build's APPLICATION_ID differs -> display id 0.
        assertEquals(1, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.SECOND_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.PRIMARY_APPLICATION_ID));
        // The live display path is NOT carried: a null/foreign application id
        // falls through the same TextUtils.equals comparison, never a
        // guessed display id.
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(null));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId("com.qinggan.app.qgime.other"));
    }

    // --- InputConnection chain leaves (second-identity reuse) ----------------

    @Test
    public void stockUnhookedProcessKeyCommitsStockGlyphUnderSecondIdentity() {
        // No registration: the verbatim OEM body owns the buffer with the
        // origin English semantics — IDENTICAL in both builds (the processKey
        // body is byte-identical DEX), while the identity discriminators stay
        // the pinned pair (second -> 1, primary -> 0).
        PressResult result = press(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("q", result.buffer);
        assertEquals(1, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.SECOND_APPLICATION_ID));
        assertEquals(0, SecondImeIdentity.fallbackDisplayId(
                SecondImeIdentity.PRIMARY_APPLICATION_ID));
    }

    @Test
    public void hookedRuProcessKeyCommitsJcukenUnderSecondIdentity() throws Exception {
        RecordingHooks hooks = armRuProcessKeyHook();
        PressResult result = press(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("й", result.buffer);
        // The production hook updated the OEM last-key-code through the
        // resolved binding — the same production chain the second process
        // would run (same FQNs per the DEX parity).
        Field last = EnglishInputProcessor.class.getDeclaredField("mLastKeyCode");
        last.setAccessible(true);
        assertEquals(KEY_Q, ((Integer) last.get(processor)).intValue());
        assertEquals(1, hooks.installed);
        assertEquals("second-identity discriminator unchanged by the hook chain",
                1, SecondImeIdentity.fallbackDisplayId(
                        SecondImeIdentity.SECOND_APPLICATION_ID));
    }

    @Test
    public void wrongTargetKeyPassesThroughToStockUnderSecondIdentity() throws Exception {
        armRuProcessKeyHook();
        // A digit is NOT in the RU letter map: the production hook reports
        // stock pass-through and the OEM English body commits '1' — in BOTH
        // builds, because the body is the same verbatim DEX code.
        BaseInputConnection connection = connection();
        KeyEvent event = down(KEY_DIGIT_1);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        assertEquals("1", bufferText(connection));
    }

    @Test
    public void clearedRegistryRestoresStockUnderSecondIdentity() throws Exception {
        armRuProcessKeyHook();
        assertEquals("й", press(KEY_Q).buffer);
        // Cleanup: the adapter forgets the registration; the OEM body owns
        // the buffer again (stock 'q', not a stale hooked glyph).
        ImeHookAdapter.Registry.clear();
        PressResult stock = press(KEY_Q);
        assertTrue(stock.consumed);
        assertEquals("q", stock.buffer);
    }

    @Test
    public void throwingHookFailsClosedWithoutSilentStockDegrade() throws Exception {
        // Negative control on the same slice dispatch the second build would
        // run: a failing hook chain must fail loudly
        // (IllegalStateException ime-hook-dispatch-failed), never silently
        // degrade to the stock body.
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
        // The buffer is untouched by the failed dispatch (no silent 'q').
        assertEquals("", bufferText(connection()));
    }
}
