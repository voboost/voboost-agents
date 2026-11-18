package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import android.graphics.drawable.Drawable;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.KeyboardOemContract;

/**
 * Theme-aware icon selection lanes of {@link KeyboardRuBuilder} beyond the
 * white-theme shift lane already covered by the contract suite: the dark
 * theme taking the language-switch icon from the loaded icon map, and the
 * white-theme fallback to the named resolver when the map has no white RU
 * entry. Both walk the real generated layout so the toggle-state rewrite is
 * exercised against authored data.
 */
class KeyboardRuBuilderThemeIconTest {

    @Test
    void darkThemePicksTheLanguageSwitchIconFromTheLoadedIconMap() throws Exception {
        Drawable ruIcon = silentDrawable();
        Map<String, Drawable> icons = new HashMap<>();
        icons.put(KeyboardConstants.RU_INPUT_METHOD_NAME, ruIcon);

        FixtureFactory factory = new FixtureFactory(-1);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        contractFixtureProfile.profile(),
                        "keyboard-ru-theme",
                        new RecordingPool(),
                        null,
                        icons,
                        null,
                        null,
                        factory,
                        null);

        Object built =
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());
        assertTrue(built instanceof KeyboardFixture, "the full layout must build");

        ToggleState captured = languageSwitchState(factory);
        assertTrue(captured != null, "the language-switch toggle must be built");
        assertSame(ruIcon, captured.icon, "dark theme must reuse the loaded RU icon");
        // The dark-theme lane overrides only the main icon; without a real
        // Context the authored @drawable popup lane resolves nothing, which
        // is exactly the fail-closed behavior on a context-less host.
        assertTrue(captured.iconPopup == null, "the popup lane must fail closed");
    }

    @Test
    void whiteThemeFallsBackToTheNamedResolverWithoutAMapEntry() throws Exception {
        Drawable namedIcon = silentDrawable();
        final String requestedName = null;
        KeyboardRuBuilder.NamedDrawableResolver resolver =
                new KeyboardRuBuilder.NamedDrawableResolver() {
                    @Override
                    public Object resolve(String drawableName) {
                        return KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME.equals(drawableName)
                                ? namedIcon
                                : null;
                    }
                };
        Map<String, Drawable> noWhiteRu = new HashMap<>();

        FixtureFactory factory = new FixtureFactory(-1);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        contractFixtureProfile.profile(),
                        "keyboard-ru-theme",
                        new RecordingPool(),
                        null,
                        noWhiteRu,
                        "white",
                        new ThemeManagerFixture("white"),
                        factory,
                        resolver);

        Object built =
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());
        assertTrue(built instanceof KeyboardFixture);

        ToggleState captured = languageSwitchState(factory);
        assertTrue(captured != null);
        assertSame(
                namedIcon,
                captured.icon,
                "white theme must fall back to the named white EN drawable");
    }

    @Test
    void darkThemeWithoutMapEntryLeavesIconsUnchanged() throws Exception {
        FixtureFactory factory = new FixtureFactory(-1);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        contractFixtureProfile.profile(),
                        "keyboard-ru-theme",
                        new RecordingPool(),
                        null,
                        new HashMap<String, Drawable>(),
                        null,
                        null,
                        factory,
                        null);

        Object built =
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());
        assertTrue(built instanceof KeyboardFixture);
        // Without a map entry the dark-theme lane returns null and the state
        // falls through to the authored @drawable icon resolution — the
        // builder still completes all 35 toggle states.
        assertEquals(35, factory.toggleStates);
    }

    // ------------------------------------------------------------------
    // Fixtures: minimal behavioral set, independent of the other suites.
    // ------------------------------------------------------------------

    /** android.jar Drawable constructors throw Stub!; bypass with serialization. */
    private static Drawable silentDrawable() throws Exception {
        Object factory =
                Class.forName("sun.reflect.ReflectionFactory")
                        .getMethod("getReflectionFactory")
                        .invoke(null);
        Constructor<?> objectCtor = Object.class.getDeclaredConstructor();
        Constructor<?> silent =
                (Constructor<?>)
                        Class.forName("sun.reflect.ReflectionFactory")
                                .getDeclaredMethod(
                                        "newConstructorForSerialization",
                                        Class.class,
                                        Constructor.class)
                                .invoke(factory, SilentDrawable.class, objectCtor);
        silent.setAccessible(true);
        return (Drawable) silent.newInstance();
    }

    private static final class SilentDrawable extends Drawable {
        // Not instantiable through its own ctor (Drawable() is Stub!);
        // tests use the serialization-constructor technique.
        private SilentDrawable() {}

        @Override
        public void draw(android.graphics.Canvas canvas) {}

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {}

        @Override
        public int getOpacity() {
            return 0;
        }
    }

    static final class FixtureFactory implements KeyboardRuBuilder.InstanceFactory {
        final int failAtKey;
        final java.util.List<ToggleState> states = new java.util.ArrayList<>();
        int createdKeys;
        int toggleStates;

        FixtureFactory(int failAtKey) {
            this.failAtKey = failAtKey;
        }

        @Override
        public Object create(String bindingKey, Object... arguments) {
            if ("soft-keyboard-constructor".equals(bindingKey)) {
                return new KeyboardFixture(
                        (Integer) arguments[0], (Integer) arguments[2], (Integer) arguments[3]);
            }
            createdKeys++;
            if (createdKeys == failAtKey) return null;
            if ("soft-key-toggle-constructor".equals(bindingKey)) return new ToggleKey(this);
            return new RegularKey();
        }
    }

    static final class KeyboardFixture {
        final int xmlId;

        KeyboardFixture(int xmlId, int width, int height) {
            this.xmlId = xmlId;
        }

        void setFlags(boolean a, boolean b, boolean c, boolean d) {}

        void setKeyMargins(float x, float y) {}

        void beginNewRow(int id, float top) {}

        boolean addSoftKey(Object key) {
            return true;
        }

        void setSkbCoreSize(int width, int height) {}
    }

    static class RegularKey {
        void setKeyAttribute(int code, String label, boolean repeat, boolean balloon) {}

        void setPopupSkbId(int id) {}

        void setKeyType(Object type, Object icon, Object popup) {}

        void setKeyDimensions(float l, float t, float r, float b) {}

        void setSkbCoreSize(int width, int height) {}

        void changeCase(boolean upper) {}
    }

    static class ToggleKey extends RegularKey {
        final FixtureFactory factory;

        ToggleKey(FixtureFactory factory) {
            this.factory = factory;
        }

        Object createToggleState() {
            factory.toggleStates++;
            ToggleState state = new ToggleState();
            factory.states.add(state);
            return state;
        }

        void setToggleStates(Object first) {}
    }

    /** ToggleState fixture: public fields because the builder writes them reflectively. */
    public static class ToggleState {
        public int keyCode;
        public String label;
        public Object icon;
        public Object iconPopup;
        public Object keyType;
        public Object next;
        // The state id itself is set through the bound setStateId method; keep
        // itpublic so the language-switch lookup can distinguish real states.
        public int stateId;

        void setStateId(int id) {
            stateId = id;
        }

        void setStateFlags(boolean repeat, boolean balloon) {}

        int stateIdOrZero() {
            return stateId;
        }
    }

    static final class RecordingPool {
        final TemplateFixture template = new TemplateFixture();

        Object getSkbTemplate(int resId, Object context) {
            return template;
        }
    }

    static final class TemplateFixture {
        Object getDefaultKey(int id) {
            return null;
        }

        Object getKeyType(int id) {
            return Integer.valueOf(id);
        }

        Object getDefaultKeyIcon(int keyCode) {
            return Integer.valueOf(keyCode);
        }

        Object getDefaultKeyIconPopup(int keyCode) {
            return Integer.valueOf(keyCode);
        }
    }

    static final class ThemeManagerFixture {
        final String title;

        ThemeManagerFixture(String title) {
            this.title = title;
        }

        String getCurrentThemeTitle() {
            return title;
        }
    }

    // A single place owning the handle map so the profile wiring mirrors the
    // production binding keys without duplicating the contract suite.
    static final class contractFixtureProfile {
        static KeyboardOemContract.RussianProfile profile() throws Exception {
            Map<String, Object> h = new LinkedHashMap<>();
            bind(
                    h,
                    "keyboard-begin-row",
                    KeyboardFixture.class,
                    "beginNewRow",
                    int.class,
                    float.class);
            bind(
                    h,
                    "keyboard-set-core-size",
                    KeyboardFixture.class,
                    "setSkbCoreSize",
                    int.class,
                    int.class);
            bind(
                    h,
                    "pool-get-template",
                    RecordingPool.class,
                    "getSkbTemplate",
                    int.class,
                    Object.class);
            bind(
                    h,
                    "keyboard-set-flags",
                    KeyboardFixture.class,
                    "setFlags",
                    boolean.class,
                    boolean.class,
                    boolean.class,
                    boolean.class);
            bind(
                    h,
                    "keyboard-set-key-margins",
                    KeyboardFixture.class,
                    "setKeyMargins",
                    float.class,
                    float.class);
            bind(h, "template-get-default-key", TemplateFixture.class, "getDefaultKey", int.class);
            bind(
                    h,
                    "key-set-attribute",
                    RegularKey.class,
                    "setKeyAttribute",
                    int.class,
                    String.class,
                    boolean.class,
                    boolean.class);
            bind(h, "key-set-popup-id", RegularKey.class, "setPopupSkbId", int.class);
            bind(h, "template-get-key-type", TemplateFixture.class, "getKeyType", int.class);
            bind(
                    h,
                    "key-set-type",
                    RegularKey.class,
                    "setKeyType",
                    Object.class,
                    Object.class,
                    Object.class);
            bind(
                    h,
                    "key-set-dimensions",
                    RegularKey.class,
                    "setKeyDimensions",
                    float.class,
                    float.class,
                    float.class,
                    float.class);
            bind(h, "key-set-core-size", RegularKey.class, "setSkbCoreSize", int.class, int.class);
            bind(h, "key-change-case", RegularKey.class, "changeCase", boolean.class);
            bind(h, "keyboard-add-key", KeyboardFixture.class, "addSoftKey", Object.class);
            bind(h, "toggle-create-state", ToggleKey.class, "createToggleState");
            bind(h, "toggle-state-set-id", ToggleState.class, "setStateId", int.class);
            bind(
                    h,
                    "toggle-state-set-flags",
                    ToggleState.class,
                    "setStateFlags",
                    boolean.class,
                    boolean.class);
            bind(h, "toggle-set-states", ToggleKey.class, "setToggleStates", Object.class);
            bind(
                    h,
                    "template-get-default-key-icon",
                    TemplateFixture.class,
                    "getDefaultKeyIcon",
                    int.class);
            bind(
                    h,
                    "template-get-default-key-icon-popup",
                    TemplateFixture.class,
                    "getDefaultKeyIconPopup",
                    int.class);
            bind(h, "theme-current-title", ThemeManagerFixture.class, "getCurrentThemeTitle");
            putField(h, "toggle-state-key-code", ToggleState.class, "keyCode");
            putField(h, "toggle-state-key-label", ToggleState.class, "label");
            putField(h, "toggle-state-key-icon", ToggleState.class, "icon");
            putField(h, "toggle-state-key-icon-popup", ToggleState.class, "iconPopup");
            putField(h, "toggle-state-key-type", ToggleState.class, "keyType");
            putField(h, "toggle-state-next", ToggleState.class, "next");
            return AgentKeyboardResolvedProfileHarness.russian(h);
        }

        private static void putField(
                Map<String, Object> h, String key, Class<?> owner, String name) {
            try {
                h.put(key, owner.getDeclaredField(name));
            } catch (NoSuchFieldException failure) {
                throw new AssertionError(failure);
            }
        }
    }

    private static ToggleState languageSwitchState(FixtureFactory factory) {
        for (ToggleState state : factory.states) {
            if (state.keyCode == KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH
                    && state.stateIdOrZero() != 0) {
                return state;
            }
        }
        return null;
    }

    private static void bind(
            Map<String, Object> h, String key, Class<?> owner, String name, Class<?>... args) {
        h.put(key, AgentKeyboardResolvedProfileHarness.method(owner, name, args));
    }
}
