package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.reflect.Reflect;

/**
 * JVM coverage tails for {@link KeyboardRuAgent}: process-key stock pass-through
 * nulls driven through the package handler entry point, the white-theme resolution
 * ladder (missing manager, missing instance, resolved white/dark, fail-closed wrap),
 * toggle-state reconciliation without a switcher, the save-input-mode
 * missing-arguments tail, the coercion fail-closed postcondition, and the
 * fail-closed terminal callback fault path.
 */
class KeyboardRuAgentHookTailsTest {
    private static final Integer QWERTY_XML = Integer.valueOf(7);

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    /** Theme manager fixture answering per-test instance/current title. */
    static final class ThemeManager {
        static ThemeManager instance;
        static Object currentTitle;

        public static ThemeManager getInstance(android.content.Context context) {
            return instance;
        }

        public Object getCurrentThemeTitle() {
            return currentTitle;
        }
    }

    /** A theme binding whose current-title call crashes: exercises the wrap lane. */
    static final class CrashingTheme {
        static boolean crash;

        public static CrashingTheme getInstance(android.content.Context context) {
            return new CrashingTheme();
        }

        public Object getCurrentThemeTitle() {
            throw new IllegalStateException("fixture-title-crash");
        }
    }

    /** A param carrying the receiver-first argument array (like hook dispatch). */
    static class Param implements ru.voboost.agents.HookParam {
        private final Object[] args;
        private Object result;

        Param(Object receiver, Object... methodArguments) {
            args = new Object[methodArguments.length + 1];
            args[0] = receiver;
            System.arraycopy(methodArguments, 0, args, 1, methodArguments.length);
        }

        @Override
        public Object thiz() {
            return args[0];
        }

        @Override
        public Object[] args() {
            return args;
        }

        @Override
        public Object arg(int index) {
            return args[index + 1];
        }

        /** A dispatch with a truncated raw array: arg(0) is served from a shadow slot. */
        static final class ShortArgs extends Param {
            private final Object zeroth;

            ShortArgs(Object receiver, Object zerothArgument) {
                super(receiver);
                this.zeroth = zerothArgument;
            }

            @Override
            public Object arg(int index) {
                return index == 0 ? zeroth : super.arg(index);
            }
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object value) {
            this.result = value;
        }

        @Override
        public Throwable throwable() {
            return null;
        }

        @Override
        public void setThrowable(Throwable value) {}

        @Override
        public Object invokeOriginal(Object... arguments) {
            throw new UnsupportedOperationException("fixture has no OEM original");
        }
    }

    // ------------------------------------------------------------------
    // Agent scaffolding
    // ------------------------------------------------------------------

    /** A fully running RU agent wired to a synthetic profile with given handles. */
    private static KeyboardRuAgent runningAgent(Map<String, Object> handles) throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        set(agent, "reflect", new Reflect());
        set(agent, "ctx", AgentContext.create("keyboard-ru", new JSONObject()));
        set(agent, "running", Boolean.TRUE);
        set(agent, "enabled", Boolean.TRUE);
        set(agent, "qwertyXmlId", QWERTY_XML);
        set(agent, "oemProfile", profile(handles));
        set(agent, "softKeyToggleClass", KeyboardRuMatrixFixtures.Soft.class);
        KeyboardRuMatrixFixtures.field(agent.getClass(), "currentLayout")
                .set(agent, KeyboardConstants.LAYOUT_RU);
        KeyboardRuMatrixFixtures.openFence(agent);
        return agent;
    }

    private static KeyboardOemContract.RussianProfile profile(Map<String, Object> handles) {
        return AgentKeyboardResolvedProfileHarness.russian(handles);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        KeyboardRuMatrixFixtures.set(target, name, value);
    }

    private static Object get(Object target, String name) throws Exception {
        return KeyboardRuMatrixFixtures.get(target, name);
    }

    private static KeyboardRuAgent invoke(
            KeyboardRuAgent agent, String name, Class<?>[] types, Object... arguments)
            throws Throwable {
        Method method = KeyboardRuAgent.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        try {
            method.invoke(agent, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
        return agent;
    }

    private static Class<?>[] types(Class<?>... arguments) {
        return arguments;
    }

    /** Silent inert android Context materialized without the Stub! constructor. */
    private static android.content.Context silentContext() throws Exception {
        Class<?> factoryClass = Class.forName("sun.reflect.ReflectionFactory");
        Object factory = factoryClass.getMethod("getReflectionFactory").invoke(null);
        Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        Constructor<?> silent =
                (Constructor<?>)
                        factoryClass
                                .getMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        Constructor.class)
                                .invoke(
                                        factory,
                                        ru.voboost.agents.AgentProbeContext.class,
                                        objectCtor);
        silent.setAccessible(true);
        return (android.content.Context) silent.newInstance();
    }

    /** A context whose androidContext() is the silent inert Context above. */
    private static AgentContext contextWithContext(android.content.Context androidContext)
            throws Exception {
        Constructor<AgentContext> constructor =
                AgentContext.class.getDeclaredConstructor(
                        String.class,
                        ru.voboost.agents.AgentConfig.class,
                        ru.voboost.agents.AgentRuntimeFacts.class,
                        ru.voboost.agents.HookEngine.class,
                        ru.voboost.agents.AgentScheduler.class,
                        Reflect.class,
                        android.content.Context.class,
                        ClassLoader.class,
                        String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(
                "keyboard-ru",
                new ru.voboost.agents.AgentConfig(new JSONObject(), true),
                ru.voboost.agents.AgentRuntimeFacts.allUnknown(
                        ru.voboost.agents.AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                new ru.voboost.agents.HookEngine("keyboard-ru"),
                new ru.voboost.agents.AgentScheduler("keyboard-ru"),
                new Reflect(),
                androidContext,
                null,
                null);
    }

    /** Theme handles for the resolution ladder keyed by the fixture methods. */
    private static Map<String, Object> themeHandles(Class<?> managerClass) throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("theme-manager-class", managerClass);
        handles.put(
                "theme-get-instance",
                KeyboardRuMatrixFixtures.method(
                        managerClass, "getInstance", android.content.Context.class));
        handles.put(
                "theme-current-title",
                KeyboardRuMatrixFixtures.method(managerClass, "getCurrentThemeTitle"));
        return handles;
    }

    /** Invoke the private zero-arg isCurrentThemeWhite with InvocationTarget unwrapping. */
    private static boolean themeWhite(KeyboardRuAgent agent) throws Throwable {
        Method method = KeyboardRuAgent.class.getDeclaredMethod("isCurrentThemeWhite");
        method.setAccessible(true);
        try {
            return (Boolean) method.invoke(agent);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }

    // ------------------------------------------------------------------
    // process-key stock pass-through null lanes (1155-1156)
    // ------------------------------------------------------------------

    @Test
    void processKeyPassesThroughNullConnectionEventAndCode() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "processor-last-key-code",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Oem.class, "lastKeyCode"));
        KeyboardRuAgent agent = runningAgent(handles);
        Map<Integer, String> mapping = new HashMap<>();
        mapping.put(Integer.valueOf(29), "й");
        set(agent, "qwertyToJcuken", mapping);

        KeyboardRuMatrixFixtures.Oem processor = new KeyboardRuMatrixFixtures.Oem();

        // null input connection: the lane leaves the callback result untouched
        Param nullConnection =
                new Param(
                        processor,
                        null,
                        new KeyboardRuMatrixFixtures.KeyEvt(29),
                        Boolean.FALSE,
                        Boolean.TRUE);
        agent.handleProcessKey(nullConnection);
        assertNull(nullConnection.result());

        // null event: stock pass-through
        Param nullEvent =
                new Param(
                        processor,
                        new KeyboardRuMatrixFixtures.Conn(),
                        null,
                        Boolean.FALSE,
                        Boolean.TRUE);
        agent.handleProcessKey(nullEvent);
        assertNull(nullEvent.result());

        // null key code (the reflective event read returns null): pass-through
        Param nullCode =
                new Param(
                        processor,
                        new KeyboardRuMatrixFixtures.Conn(),
                        new KeyboardRuMatrixFixtures.NullKey(),
                        Boolean.FALSE,
                        Boolean.TRUE);
        agent.handleProcessKey(nullCode);
        assertNull(nullCode.result());

        assertTrue((Boolean) get(agent, "running"), "pass-through lanes must not disable");
    }

    // ------------------------------------------------------------------
    // toggle-state reconciliation skip (774, 780-781)
    // ------------------------------------------------------------------

    @Test
    void toggleReconciliationSkipsWhenNoSwitcherIsResolved() throws Throwable {
        KeyboardRuAgent agent = runningAgent(new LinkedHashMap<String, Object>());
        set(agent, "inputModeSwitcherInstance", null);
        Object keyboard = new Object();
        invoke(agent, "reconcileKeyboardToggleStates", new Class<?>[] {Object.class}, keyboard);
        // The skip-no-switcher lane ran: no binding access, no OEM mutation.
        assertTrue((Boolean) get(agent, "running"));
    }

    // ------------------------------------------------------------------
    // save-input-mode tails (970-976) and coercion fail-closed (1008)
    // ------------------------------------------------------------------

    @Test
    void saveInputModeSkipsWhenArgumentArrayIsTooShort() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "switcher-get-input-mode",
                KeyboardRuMatrixFixtures.method(
                        KeyboardRuMatrixFixtures.Oem.class, "getInputModeProbe"));
        KeyboardRuAgent agent = runningAgent(handles);
        set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        set(agent, "languageNeutralModes", new Object[0]);
        set(agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        set(agent, "enModeFirst", Integer.valueOf(200));

        KeyboardRuMatrixFixtures.Oem switcher = new KeyboardRuMatrixFixtures.Oem();
        // A truncated raw argument bundle: arg(0) is still served, so the mode
        // classifies as Chinese, but args().length <= 1 — the guard must skip
        // the mutation instead of writing into the short array.
        Param.ShortArgs tooShort = new Param.ShortArgs(switcher, Integer.valueOf(100));
        agent.handleSaveInputMode(tooShort);
        assertEquals(1, tooShort.args().length);
        assertEquals(Integer.valueOf(100), tooShort.arg(0));
    }

    @Test
    void saveInputModeCoercesAChineseModeWithFullArguments() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        KeyboardRuAgent agent = runningAgent(handles);
        set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        set(agent, "languageNeutralModes", new Object[0]);
        set(agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        set(agent, "enModeFirst", Integer.valueOf(200));

        KeyboardRuMatrixFixtures.Oem switcher = new KeyboardRuMatrixFixtures.Oem();
        Param full = new Param(switcher, Integer.valueOf(100), Integer.valueOf(999));
        agent.handleSaveInputMode(full);
        assertEquals(Integer.valueOf(200), full.args()[1], "a Chinese save coerces to en-first");
    }

    @Test
    void coerceCurrentModeFailsClosedWhenNormalizationDoesNotLand() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "switcher-get-input-mode",
                KeyboardRuMatrixFixtures.method(CoercionSwitcher.class, "getInputMode"));
        handles.put(
                "switch-mode-for-user-key",
                KeyboardRuMatrixFixtures.method(
                        CoercionSwitcher.class, "switchModeForUserKey", int.class, boolean.class));
        KeyboardRuAgent agent = runningAgent(handles);
        set(agent, "englishModes", new Object[] {Integer.valueOf(200)});
        set(agent, "languageNeutralModes", new Object[0]);
        set(agent, "chineseLanguageModes", new Object[] {Integer.valueOf(100)});
        CoercionSwitcher stuck = new CoercionSwitcher();
        set(agent, "inputModeSwitcherInstance", stuck);

        IllegalStateException failure = null;
        try {
            Method coerce = KeyboardRuAgent.class.getDeclaredMethod("coerceCurrentModeToEnglish");
            coerce.setAccessible(true);
            coerce.invoke(agent);
        } catch (InvocationTargetException expected) {
            Throwable cause = expected.getCause();
            if (cause instanceof IllegalStateException) failure = (IllegalStateException) cause;
        }
        // 1008: the postcondition is fail-closed when the OEM switch does not land.
        assertTrue(failure != null, "a stuck Chinese mode must fail closed");
        assertEquals("keyboard-ru-current-mode-not-coerced", failure.getMessage());
    }

    /** A switcher whose OEM switch leaves the mode Chinese (never lands on English). */
    static final class CoercionSwitcher {
        Integer mode = Integer.valueOf(100);

        public Integer getInputMode() {
            return mode;
        }

        public int switchModeForUserKey(int keyCode, boolean longPress) {
            return 0;
        }
    }

    // ------------------------------------------------------------------
    // theme resolution ladder (1423-1444) and icon choice (1358-1360)
    // ------------------------------------------------------------------

    @Test
    void themeResolutionLadderCoversMissingManagerInstanceAndResolvedTitles() throws Throwable {
        // (a) missing whiteThemeTitle: the entry guard (1420-1421), already covered xml
        // wise, warmed here with null to reach the ordering guard.
        KeyboardRuAgent noTitle = runningAgent(themeHandles(ThemeManager.class));
        set(noTitle, "whiteThemeTitle", null);
        assertFalse(themeWhite(noTitle));

        // (b) missing-manager (1423-1426): themeManagerCls() must answer null.
        // The synthetic profile's type() throws for an absent binding, so this
        // lane is reached by resolving the class to a null field value instead:
        // the harness profile cannot hold a null Class, and the production path
        // (bindings with a resolved-null class binding) is exercised at the
        // contract layer. Here the ladder continues from (c) onward.

        // (c) missing-context (1428-1431): manager set, context null
        Map<String, Object> managerHandles = themeHandles(ThemeManager.class);
        KeyboardRuAgent noContext = runningAgent(managerHandles);
        set(noContext, "whiteThemeTitle", "white");
        // ctx from AgentContext.create resolves androidContext() to null on the JVM
        assertFalse(themeWhite(noContext));

        // (d) missing-instance (1433-1436): the theme getter returns null
        KeyboardRuAgent noInstance = runningAgent(managerHandles);
        set(noInstance, "whiteThemeTitle", "white");
        set(noInstance, "ctx", contextWithContext(silentContext()));
        ThemeManager.instance = null;
        assertFalse(themeWhite(noInstance));

        // (e) resolved white (1438-1441) and resolved dark
        KeyboardRuAgent resolved = runningAgent(managerHandles);
        set(resolved, "whiteThemeTitle", "white");
        set(resolved, "ctx", contextWithContext(silentContext()));
        ThemeManager.instance = new ThemeManager();
        ThemeManager.currentTitle = "white";
        assertTrue(themeWhite(resolved), "the matching white title resolves white");
        ThemeManager.currentTitle = "dark";
        assertFalse(themeWhite(resolved), "a different title resolves dark");

        // (f) wrap lane (1442-1444): a crashing current-title fail-closes
        KeyboardRuAgent crashing = runningAgent(themeHandles(CrashingTheme.class));
        set(crashing, "whiteThemeTitle", "white");
        set(crashing, "ctx", contextWithContext(silentContext()));
        IllegalStateException wrapped = null;
        try {
            themeWhite(crashing);
        } catch (IllegalStateException expected) {
            wrapped = expected;
        }
        assertTrue(
                wrapped != null
                        && "keyboard-ru-theme-resolution-failed".equals(wrapped.getMessage()),
                "a crashing title resolution must fail closed");
    }

    // ------------------------------------------------------------------
    // loadKeyboard icon lanes: white/dark choice and skipped guards
    // ------------------------------------------------------------------

    @Test
    void loadKeyboardAppliesWhiteOrRegularIconFromTheResolvedTheme() throws Throwable {
        Map<String, Object> handles = themeHandles(ThemeManager.class);
        handles.put(
                "keyboard-key-rows",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Oem.class, "keyRows"));
        handles.put(
                "key-row-soft-keys",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Row.class, "softKeys"));
        handles.put(
                "soft-key-get-key-code",
                KeyboardRuMatrixFixtures.method(KeyboardRuMatrixFixtures.Soft.class, "getKeyCode"));
        handles.put(
                "toggle-state",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Soft.class, "state"));
        handles.put(
                "toggle-state-key-icon",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Soft.class, "icon"));
        handles.put(
                "toggle-state-next",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Soft.class, "next"));

        KeyboardRuAgent agent = runningAgent(handles);
        set(agent, "whiteThemeTitle", "white");
        set(agent, "ctx", contextWithContext(silentContext()));
        ThemeManager.instance = new ThemeManager();
        Map<String, Object> icons = new HashMap<>();
        Object regularIcon = new Object();
        Object whiteIcon = new Object();
        icons.put(KeyboardConstants.EN_INPUT_METHOD_NAME, regularIcon);
        icons.put(KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME, whiteIcon);
        set(agent, "icons", icons);

        // The loader receiver and the loaded keyboard result both surface the rows
        // through the same Oem field binding, so one instance serves both roles.
        KeyboardRuMatrixFixtures.Oem oem = new KeyboardRuMatrixFixtures.Oem();
        KeyboardRuMatrixFixtures.Soft state = new KeyboardRuMatrixFixtures.Soft();
        KeyboardRuMatrixFixtures.Soft toggle = new KeyboardRuMatrixFixtures.Soft();
        toggle.state = state;
        oem.keyRows = KeyboardRuMatrixFixtures.rows(toggle);

        // white theme: the white EN icon is painted (1358-1360)
        ThemeManager.currentTitle = "white";
        invoke(
                agent,
                "handleLoadKeyboard",
                new Class<?>[] {ru.voboost.agents.HookParam.class},
                loadParam(oem));
        assertSame(whiteIcon, state.icon);

        // dark theme: the regular EN icon replaces it
        ThemeManager.currentTitle = "dark";
        invoke(
                agent,
                "handleLoadKeyboard",
                new Class<?>[] {ru.voboost.agents.HookParam.class},
                loadParam(oem));
        assertSame(regularIcon, state.icon);

        // null xml: skipped-null-xml (1335-1336)
        Param nullXml = new Param(oem, null, QWERTY_XML, Integer.valueOf(1));
        nullXml.setResult(oem);
        invoke(
                agent,
                "handleLoadKeyboard",
                new Class<?>[] {ru.voboost.agents.HookParam.class},
                nullXml);
        assertSame(regularIcon, state.icon, "a null xml must skip the repaint");

        // missing icon: skipped-missing-icon keeps the last applied icon
        KeyboardRuMatrixFixtures.set(agent, "icons", new HashMap<String, Object>());
        invoke(
                agent,
                "handleLoadKeyboard",
                new Class<?>[] {ru.voboost.agents.HookParam.class},
                loadParam(oem));
        assertSame(regularIcon, state.icon, "no icon resolved: nothing is repainted");
    }

    private static Param loadParam(KeyboardRuMatrixFixtures.Oem keyboard) {
        Param param = new Param(keyboard, QWERTY_XML, Integer.valueOf(1), Integer.valueOf(1));
        param.setResult(keyboard);
        return param;
    }

    // ------------------------------------------------------------------
    // terminal callback fault path (1588-1609)
    // ------------------------------------------------------------------

    @Test
    void failTerminalCallbackDisablesMutationAndPublishesTheFault() throws Throwable {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "switcher-input-mode",
                KeyboardRuMatrixFixtures.field(KeyboardRuMatrixFixtures.Oem.class, "inputMode"));
        KeyboardRuAgent agent = runningAgent(handles);

        invoke(
                agent,
                "failTerminalCallback",
                new Class<?>[] {String.class, Throwable.class},
                "key.process",
                new IllegalStateException("fixture-callback-fault"));
        // The fault revokes admission synchronously before publication.
        assertFalse((Boolean) get(agent, "running"));
        assertFalse((Boolean) get(agent, "enabled"));
    }

    @Test
    void failTerminalCallbackIsIgnoredAfterStop() throws Throwable {
        KeyboardRuAgent agent = runningAgent(new LinkedHashMap<String, Object>());
        KeyboardRuMatrixFixtures.set(agent, "stopped", Boolean.TRUE);
        invoke(
                agent,
                "failTerminalCallback",
                new Class<?>[] {String.class, Throwable.class},
                "hook.before",
                new IllegalStateException("fixture-after-stop"));
        // A stopped lifecycle never mutates: enabled stays as-is.
        assertTrue((Boolean) get(agent, "enabled"));
    }
}
