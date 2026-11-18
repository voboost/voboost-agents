package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ArrayNode;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ObjectNode;

/**
 * Authored-template lanes of {@link KeyboardRuBuilder} that the generated
 * RU layout never exercises on the JVM: special keys resolved from the
 * SkbTemplate by id, the declared {@code popup_skb} numeric reference,
 * string-typed numeric attributes, per-state key types, the fail-closed
 * lanes for an unavailable default key and a rejected {@code addSoftKey},
 * and a throwing theme hook that must degrade to the dark lane.
 */
class KeyboardRuBuilderAuthoredLanesTest {

    @Test
    void specialKeysResolveThroughTheTemplateAndFailClosedWhenUnavailable() {
        FixtureFactory factory = new FixtureFactory(-1);
        Object built =
                build(
                        factory,
                        rows(row(key("id", Integer.valueOf(5), "height", Float.valueOf(0.1f)))));
        assertTrue(built instanceof Keyboard, "an id-key template row must build");
        RegularKey special = (RegularKey) ((Keyboard) built).addedKeys.get(0);
        assertSame(TemplateFixture.specialKey, special, "the id-key must resolve via the template");

        factory = new FixtureFactory(-1);
        Object failed = build(factory, rows(row(key("id", Integer.valueOf(9)))));
        assertNull(failed, "an unavailable default key must reject the whole keyboard");
    }

    @Test
    void declaredResourcesAndStringTypedAttributesWalkTheResIdLanes() {
        ObjectNode row =
                row(
                        key(
                                "code", Integer.valueOf(33),
                                "popup_skb", "77",
                                "key_type", "2",
                                "width", Float.valueOf(0.2f),
                                "height", "0.1"),
                        key(
                                "code",
                                Integer.valueOf(KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH),
                                "toggle_states",
                                new ArrayNode(
                                        new ObjectNode(
                                                "state_id", Integer.valueOf(2),
                                                "key_type", Integer.valueOf(3),
                                                "repeat", "true",
                                                "icon", "40",
                                                "icon_popup", "41"),
                                        new ObjectNode(
                                                "code",
                                                Integer.valueOf(
                                                        KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH),
                                                "state_id",
                                                Integer.valueOf(3),
                                                "label",
                                                "Ввод",
                                                "key_type",
                                                Integer.valueOf(4))),
                                "width",
                                Float.valueOf(0.2f),
                                "height",
                                Float.valueOf(0.1f)));
        FixtureFactory factory = new FixtureFactory(-1);
        Object built = build(factory, rows(row));
        assertTrue(built instanceof Keyboard, "the declared-resource template must build");

        RegularKey first = (RegularKey) ((Keyboard) built).addedKeys.get(0);
        assertEquals(77, first.popupSkbId, "the numeric popup_skb must be resolved and set");

        ToggleKey toggle = (ToggleKey) ((Keyboard) built).addedKeys.get(1);
        assertEquals(2, toggle.statesList.size());
        State firstState = (State) toggle.statesList.get(0);
        assertNull(firstState.label, "an absent state label must stay null");
        assertEquals(Integer.valueOf(3), firstState.keyType, "per-state key_type must be resolved");
        State secondState = (State) toggle.statesList.get(1);
        assertEquals("Ввод", secondState.label);
        assertEquals(Integer.valueOf(4), secondState.keyType);
        assertSame(secondState, firstState.nextOwner, "toggle-state-next must link the pair");
        assertSame(firstState, toggle.firstState, "toggle-set-states must receive the head state");
        // The authored numeric icon/icon_popup walk Context-based resource
        // resolution; without a Context the lane resolves resId 0 and writes
        // nothing — exactly the fail-closed host behavior.
        assertNull(firstState.icon, "a context-less host must not invent a state icon");
        assertNull(firstState.iconPopup, "a context-less host must not invent a popup icon");
    }

    @Test
    void aKeyThatTheKeyboardRefusesRejectsTheWholeBuildFailClosed() {
        FixtureFactory factory = new FixtureFactory(-1);
        factory.rejectAdd = true;
        Object built = build(factory, rows(row(key("id", Integer.valueOf(5)))));
        assertNull(built, "addSoftKey returning false must reject the whole build");
    }

    @Test
    void aThrowingThemeHookFallsBackToTheDarkLaneAndStillBuilds() {
        ObjectNode languageKey =
                key(
                        "code",
                        Integer.valueOf(KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH),
                        "toggle_states",
                        new ArrayNode(new ObjectNode("state_id", Integer.valueOf(2))),
                        "width",
                        Float.valueOf(0.2f),
                        "height",
                        Float.valueOf(0.1f));
        FixtureFactory factory = new FixtureFactory(-1);
        Object built = build(factory, rows(row(languageKey)), new ThrowingThemeManager());
        assertTrue(built instanceof Keyboard, "a theme failure must degrade, not reject");
        ToggleKey toggle = (ToggleKey) ((Keyboard) built).addedKeys.get(0);
        State state = (State) toggle.statesList.get(0);
        assertNull(
                state.icon,
                "the dark lane without a map entry must not invent an icon after the hook threw");
    }

    // ------------------------------------------------------------------
    // Template helpers + fixtures
    // ------------------------------------------------------------------

    private static ObjectNode rows(ObjectNode... rows) {
        return new ObjectNode("rows", new ArrayNode(rows));
    }

    private static ObjectNode row(ObjectNode... keys) {
        return new ObjectNode("keys", new ArrayNode(keys));
    }

    private static ObjectNode key(Object... pairs) {
        return new ObjectNode(pairs);
    }

    private static Object build(FixtureFactory factory, ObjectNode keyboardSection) {
        return build(factory, keyboardSection, null);
    }

    private static Object build(
            FixtureFactory factory, ObjectNode keyboardSection, Object themeManager) {
        // The default attrs use string-typed numerics so every built key also
        // walks the parse lanes of optFloat/optInt/optBool.
        ObjectNode root =
                new ObjectNode(
                        "keyboard",
                        new ObjectNode(
                                "attrs",
                                new ObjectNode(
                                        "width", "0.1",
                                        "height", "0.1",
                                        "repeat", "true"),
                                "rows",
                                keyboardSection.optJSONArray("rows")));
        Map<String, Object> handles = new LinkedHashMap<>();
        putProfile(handles);
        KeyboardOemContract.RussianProfile profile;
        try {
            profile = AgentKeyboardResolvedProfileHarness.russian(handles);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        profile,
                        "keyboard-ru-authored",
                        new PoolFixture(),
                        null,
                        null,
                        "white",
                        themeManager,
                        factory);
        return builder.buildRussianKeyboard(77, null, 1920, 720, root);
    }

    private static void putProfile(Map<String, Object> h) {
        bind(h, "keyboard-begin-row", Keyboard.class, "beginNewRow", int.class, float.class);
        bind(h, "keyboard-set-core-size", Keyboard.class, "setSkbCoreSize", int.class, int.class);
        bind(h, "pool-get-template", PoolFixture.class, "getSkbTemplate", int.class, Object.class);
        bind(
                h,
                "keyboard-set-flags",
                Keyboard.class,
                "setFlags",
                boolean.class,
                boolean.class,
                boolean.class,
                boolean.class);
        bind(
                h,
                "keyboard-set-key-margins",
                Keyboard.class,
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
        bind(h, "keyboard-add-key", Keyboard.class, "addSoftKey", Object.class);
        bind(h, "toggle-create-state", ToggleKey.class, "createToggleState");
        bind(h, "toggle-state-set-id", State.class, "setStateId", int.class);
        bind(
                h,
                "toggle-state-set-flags",
                State.class,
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
        putField(h, "toggle-state-key-code", State.class, "keyCode");
        putField(h, "toggle-state-key-label", State.class, "label");
        putField(h, "toggle-state-key-icon", State.class, "icon");
        putField(h, "toggle-state-key-icon-popup", State.class, "iconPopup");
        putField(h, "toggle-state-key-type", State.class, "keyType");
        putField(h, "toggle-state-next", State.class, "nextOwner");
    }

    private static void bind(
            Map<String, Object> h, String key, Class<?> owner, String name, Class<?>... args) {
        h.put(key, AgentKeyboardResolvedProfileHarness.method(owner, name, args));
    }

    private static void putField(Map<String, Object> h, String key, Class<?> owner, String name) {
        try {
            h.put(key, owner.getDeclaredField(name));
        } catch (NoSuchFieldException failure) {
            throw new AssertionError(failure);
        }
    }

    static final class FixtureFactory implements KeyboardRuBuilder.InstanceFactory {
        final int failAtKey;
        int createdKeys;
        boolean rejectAdd;

        FixtureFactory(int failAtKey) {
            this.failAtKey = failAtKey;
        }

        @Override
        public Object create(String bindingKey, Object... arguments) {
            if ("soft-keyboard-constructor".equals(bindingKey)) {
                Keyboard keyboard = new Keyboard();
                keyboard.rejectAdd = rejectAdd;
                return keyboard;
            }
            createdKeys++;
            if (createdKeys == failAtKey) return null;
            if ("soft-key-toggle-constructor".equals(bindingKey)) return new ToggleKey();
            return new RegularKey();
        }
    }

    static final class Keyboard {
        final List<Object> addedKeys = new ArrayList<>();
        boolean rejectAdd;

        boolean addSoftKey(Object key) {
            if (rejectAdd) return false;
            addedKeys.add(key);
            return true;
        }

        void setFlags(boolean a, boolean b, boolean c, boolean d) {}

        void setKeyMargins(float x, float y) {}

        void beginNewRow(int id, float top) {}

        void setSkbCoreSize(int width, int height) {}
    }

    static class RegularKey {
        int popupSkbId;

        void setKeyAttribute(int code, String label, boolean repeat, boolean balloon) {}

        void setPopupSkbId(int id) {
            popupSkbId = id;
        }

        void setKeyType(Object type, Object icon, Object popup) {}

        void setKeyDimensions(float l, float t, float r, float b) {}

        void setSkbCoreSize(int width, int height) {}

        void changeCase(boolean upper) {}
    }

    static final class ToggleKey extends RegularKey {
        final List<Object> statesList = new ArrayList<>();
        Object firstState;

        Object createToggleState() {
            State state = new State();
            statesList.add(state);
            return state;
        }

        void setToggleStates(Object first) {
            firstState = first;
        }
    }

    /** Public fields: the builder writes toggle states reflectively. */
    public static class State {
        public int keyCode;
        public int stateId;
        public String label;
        public Object icon;
        public Object iconPopup;
        public Object keyType;
        public Object nextOwner;

        void setStateId(int id) {
            stateId = id;
        }

        void setStateFlags(boolean repeat, boolean balloon) {}
    }

    static final class PoolFixture {
        Object getSkbTemplate(int resId, Object context) {
            return new TemplateFixture();
        }
    }

    static final class TemplateFixture {
        static final RegularKey specialKey = new RegularKey();

        Object getDefaultKey(int id) {
            return id == 5 ? specialKey : null;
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

    /** Theme hook that throws, driving the isWhiteTheme catch lane. */
    static final class ThrowingThemeManager {
        String getCurrentThemeTitle() {
            throw new IllegalStateException("theme-hook-throws");
        }
    }
}
