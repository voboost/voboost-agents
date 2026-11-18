package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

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

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import org.json.JSONObject;

import com.qinggan.app.qgime.EnglishInputProcessor;
import com.qinggan.app.qgime.ImeHookAdapter;

import ru.voboost.agents.AgentContractResolvedBindings;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutMapping;

/**
 * Stage 031 minimal A09 OEM IME slice (CORE-11 shape, host PoC only).
 *
 * The chain proven on the host JVM is the production chain: the OEM key
 * handler — {@code EnglishInputProcessor.processKeyOriginal}, whose METHOD
 * BODY is extracted VERBATIM from the retained QGIME b4ed93c09a9a origin
 * while the entry {@code processKey} is a test-ADAPTED dispatch frame that
 * consults ImeHookAdapter (not verbatim origin code; evidence:
 * stubs/fixtures/free09-cn-603/ime-a09-slice-manifest.json) — dispatched
 * through the production {@code KeyboardRuAgent} processKey hook callback
 * (the same HookMethod the agent installs in production, obtained through
 * the recording NativeBridge fixture), writing through a REAL Robolectric
 * EditText InputConnection with the actual resulting text asserted on the
 * edit buffer.
 *
 * The RU profile is the production {@link KeyboardOemContract.RussianProfile}
 * with every binding resolved against the slice's real OEM classes (no
 * doubles): processor-process-key IS the extracted OEM method,
 * processor-last-key-code IS the OEM field the production hook updates.
 *
 * Controls:
 *  - stock: with no registration the OEM body runs unchanged (origin English
 *    semantics: 'q' commits 'q', digit commits the digit);
 *  - hooked RU: with the RU layout armed the same OEM dispatch commits the
 *    JCUKEN glyph and updates the OEM last-key-code field;
 *  - wrong target: a key outside the RU letter map passes through to the
 *    stock OEM body (English semantics win, no double commit);
 *  - cleanup: after Registry.clear() the dispatch is a pure stock call again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuImeOemProcessKeySliceTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q
    private static final int KEY_R = 46; // KeyEvent.KEYCODE_R
    private static final int KEY_SHIFT = 59; // KeyEvent.KEYCODE_SHIFT_LEFT
    private static final int KEY_BACKSPACE = 67;
    private static final int KEY_DIGIT_1 = 8;

    /**
     * Recording NativeBridge double: hands the production HookCallback the
     * agent installed out to the test (and returns the original member as
     * the backup, the production native contract).
     */
    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        int installed;
        int uninstalled;

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            installed++;
            HookCallback cb = (HookCallback) callback;
            // Stage032 OEM-owned entry: the hook target IS processKey, so the
            // backup (what HookCallback runs as "the original") must be the
            // verbatim body in processKeyOriginal — otherwise a non-short-
            // circuit call re-enters the dispatch and recurses forever.
            Method backup;
            // Stage032 OEM-owned entry: the hook target IS processKey, so
            // the backup (what HookCallback runs as "the original" and what
            // this bridge reports to the engine) must be the verbatim body in
            // processKeyOriginal — otherwise a non-short-circuit call re-
            // enters the dispatch and recurses forever (Stage033 root cause).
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
            uninstalled++;
            callbacks.remove(target.getName());
            return true;
        }
    }

    private EditText editor;
    private EnglishInputProcessor processor;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        setUpPressFocusFromView(context);
        Robolectric.flushForegroundThreadScheduler();
    }

    private void setUpPressFocusFromView(Context context) {
        editor = new EditText(context);
        editor.setLayoutParams(
                new android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        editor.requestFocus();
        org.robolectric.Robolectric.flushForegroundThreadScheduler();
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

    /** Editable oracle: the real buffer the connection commits into. */
    private String bufferText(BaseInputConnection connection) {
        return String.valueOf(connection.getEditable());
    }

    /**
     * The OEM frame dispatch, exactly as process would run it: the adapter
     * consults the registered production hook; a Touched result means the
     * hook chain owned the call (short-circuit or hook-computed result —
     * the stock body must NOT run); otherwise the stock OEM body runs.
     */
    /** One OEM dispatch plus the buffer it committed into. */
    private static final class PressResult {
        final boolean consumed;
        final String buffer;

        PressResult(boolean consumed, String buffer) {
            this.consumed = consumed;
            this.buffer = buffer;
        }
    }

    private boolean press(int code) {
        return press(code, false, true).consumed;
    }

    private PressResult pressResult(int code) {
        return press(code, false, true);
    }

    private PressResult press(int code, boolean upper, boolean realAction) {
        BaseInputConnection connection = connection();
        KeyEvent event = down(code);
        // The OEM-owned entry: the test no longer drives the adapter
        // manually; the real public OEM method consults the dispatch
        // (registration -> hook, else -> verbatim original, once).
        boolean consumed = processor.processKey(connection, event, upper, realAction);
        return new PressResult(consumed, bufferText(connection));
    }

    /** Arms the production processKey hook with the RU layout active. */
    private RecordingHooks armRuProcessKeyHook() throws Exception {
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
        if (Boolean.getBoolean("oemSliceRedMode")) {
            // RED protocol: bind the processKey hook to a WRONG target so the
            // RU layout never intercepts; the suite must fail against the
            // same stock control that stays green.
            handles.put(
                    "processor-process-key",
                    Dummy.class.getDeclaredMethod("none"));
        }
        // The production KeyboardOemContract face resolves its required
        // bindings in the ctor (same resolution the root selector-backed
        // harness performs in AgentKeyboardResolvedProfileHarness). The two
        // handles that matter on the slice chain are the EXTRACTED OEM
        // method and the OEM last-key-code field; the remaining required
        // faces (never invoked by handleProcessKey) are satisfied by the
        // local Dummy, mirroring the root harness fallback pattern.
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
        // handleProcessKey reads the edit surface through the production
        // Reflect facade (same field the root callback suite injects), and
        // the fenced callback gates on the AgentCallbackFence being open
        // (the root suite arms it the same way before dispatch).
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
        // Production assets live in the checkout root; test workers do not
        // run from the project dir (same resolution basis as the
        // settings-oem oemInjectProjectDir seam).
        String root = System.getProperty("voboostAgentsRoot");
        if (root == null || root.isEmpty()) {
            throw new IllegalStateException("voboostAgentsRoot-not-set");
        }
        JSONObject template =
                new JSONObject(
                        new String(
                                Files.readAllBytes(
                                        Paths.get(
                                                root,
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

    // --- tests ---------------------------------------------------------------

    @Test
    public void stockOemEnglishKeyCommitsEnglishGlyphInRealEditor() {
        // No registration: the verbatim OEM body owns the buffer with the
        // origin English semantics — 'q' commits 'q', not a Cyrillic glyph.
        PressResult result = pressResult(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("q", result.buffer);
    }

    @Test
    public void hookedRuLayoutCommitsJcukenGlyphThroughRealInputConnection() throws Exception {
        RecordingHooks hooks = armRuProcessKeyHook();
        PressResult result = pressResult(KEY_Q);
        assertTrue(result.consumed);
        assertEquals("й", result.buffer);
        // The production hook updated the OEM last-key-code through the
        // resolved binding, exactly as in process.
        Field last = EnglishInputProcessor.class.getDeclaredField("mLastKeyCode");
        last.setAccessible(true);
        assertEquals(KEY_Q, ((Integer) last.get(processor)).intValue());
        assertEquals(1, hooks.installed);
    }

    @Test
    public void upperFlagUnderRuHookCommitsUppercaseJcukenGlyph() throws Exception {
        armRuProcessKeyHook();
        // The OEM dispatch's upper argument (isEnglishUpperCaseWithSkb in the
        // real process) makes the production decision uppercase the glyph.
        PressResult result = press(KEY_Q, true, true);
        assertTrue(result.consumed);
        assertEquals("Й", result.buffer);
    }

    @Test
    public void hardwareShiftThenLetterUppercasesSingleJcukenGlyph() throws Exception {
        armRuProcessKeyHook();
        // Shift is outside the RU letter map: production passes it through to
        // the stock OEM body, which records it as last-key-code and commits
        // nothing (origin: keyCode 59 maps to no printable char).
        PressResult shift = pressResult(KEY_SHIFT);
        assertEquals("", shift.buffer);
        // The next mapped letter reads the OEM last-key-code through the
        // resolved field binding and uppercases exactly one glyph.
        PressResult letter = pressResult(KEY_R);
        assertTrue(letter.consumed);
        assertEquals("К", letter.buffer);
    }

    @Test
    public void wrongTargetKeyOutsideRuMapPassesThroughToStockOemBody() throws Exception {
        armRuProcessKeyHook();
        // A digit is NOT in the RU letter map: the production hook reports
        // stock pass-through and the OEM English body commits '1'.
        BaseInputConnection connection = connection();
        KeyEvent event = down(KEY_DIGIT_1);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        assertEquals("1", bufferText(connection));
    }

    @Test
    public void backspaceUnderRuHookDeletesThroughRealInputConnection() throws Exception {
        armRuProcessKeyHook();
        // Seed a glyph into one buffer (the RU hook owns this commit).
        BaseInputConnection connection = connection();
        PressResult seeded = pressResult(KEY_Q);
        assertEquals("й", seeded.buffer);
        // Backspace is unmapped in the RU letter map: the production hook
        // passes through and the stock OEM body deletes through the SAME
        // editor buffer.
        KeyEvent event = down(KEY_BACKSPACE);
        boolean consumed = processor.processKey(connection, event, false, true);
        assertTrue(consumed);
        assertEquals("", bufferText(connection));
    }

    @Test
    public void clearedRegistryReturnsDispatchToPureStockSemantics() throws Exception {
        armRuProcessKeyHook();
        press(KEY_Q);
        // Teardown: the slice adapter forgets the registration (the cleanup
        // control KEY-05 shape); the OEM body owns the buffer again.
        ImeHookAdapter.Registry.clear();
        PressResult stock = pressResult(KEY_Q);
        assertTrue(stock.consumed);
        assertEquals("q", stock.buffer);
    }

    @Test
    public void nonRealActionUnderRuHookCommitsNothing() throws Exception {
        armRuProcessKeyHook();
        // The OEM dispatch's realAction=false (key repeat probing in the
        // origin): the production decision reports handled-without-commit and
        // the editor stays untouched.
        PressResult result = press(KEY_Q, false, false);
        assertEquals("", result.buffer);
    }

    @Test
    public void originalBodyRunsExactlyOncePerUnhookedCall() {
        // Unhooked: the OEM entry must run the verbatim original exactly
        // once. The observable is the committed buffer: a double run of the
        // stock body would commit a doubled glyph for a single press, and
        // a zero run commits nothing.
        ImeHookAdapter.Registry.clear();
        PressResult result = pressResult(KEY_Q);
        assertEquals("q", result.buffer);
        // And with the hook armed but the key OUTSIDE the RU map (stock
        // pass-through), the original still runs exactly once: '1', not '11'.
        try {
            armRuProcessKeyHook();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertEquals("1", pressResult(KEY_DIGIT_1).buffer);
    }

    @Test
    public void unhookRestoresStockRoutingAfterHookedPresses() throws Exception {
        armRuProcessKeyHook();
        assertEquals("й", pressResult(KEY_Q).buffer);
        ImeHookAdapter.Registry.clear();
        assertEquals("q", pressResult(KEY_Q).buffer);
    }
}
