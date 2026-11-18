package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.keyboard.KeyboardOemContract;

/**
 * JVM coverage tails for {@link KeyboardRuBuilder} that the contract suite does not reach:
 * the numeric-option fallbacks, geometry rejection, the template SkbTemplate-failure path,
 * and the InputModeSwitcher reconciliation that runs after the last row.
 */
class KeyboardRuBuilderTailsTest {

    @Test
    void keyGeometryRejectsEveryUnusableConfiguration() {
        KeyboardRuLayoutDefinition.ObjectNode attrs =
                new KeyboardRuLayoutDefinition.ObjectNode("width", Float.valueOf(0.25f));

        // No width anywhere: the NaN fallback must be rejected.
        assertRejected(
                new KeyboardRuLayoutDefinition.ObjectNode(),
                new KeyboardRuLayoutDefinition.ObjectNode("height", Float.valueOf(0.1f)),
                0.0f,
                0.0f,
                "nan-width");
        // start_pos_x inside the previous key's span.
        assertRejected(
                attrs,
                new KeyboardRuLayoutDefinition.ObjectNode(
                        "height", Float.valueOf(0.1f),
                        "start_pos_x", Float.valueOf(-0.01f)),
                0.0f,
                0.0f,
                "negative-start");
        // Width running past the keyboard's right edge.
        assertRejected(
                attrs,
                new KeyboardRuLayoutDefinition.ObjectNode("height", Float.valueOf(0.1f)),
                0.9f,
                0.0f,
                "past-right-edge");
        // Non-positive height.
        assertRejected(
                attrs,
                new KeyboardRuLayoutDefinition.ObjectNode(
                        "width", Float.valueOf(0.1f),
                        "height", Float.valueOf(0.0f)),
                0.0f,
                0.5f,
                "zero-height");
        // Positive currentY is fine, but a negative one is not.
        assertRejected(
                attrs,
                new KeyboardRuLayoutDefinition.ObjectNode(
                        "height", Float.valueOf(0.1f), "width", Float.valueOf(0.1f)),
                0.0f,
                -0.1f,
                "negative-y");
        // The well-formed case still succeeds after all these rejections.
        float[] ok =
                KeyboardRuBuilder.keyGeometry(
                        attrs,
                        new KeyboardRuLayoutDefinition.ObjectNode(
                                "width", Float.valueOf(0.2f),
                                "height", Float.valueOf(0.1f)),
                        0.5f,
                        0.25f);
        assertEquals(0.7f, ok[2], 1e-6f);
        assertEquals(0.35f, ok[3], 1e-6f);
    }

    @Test
    void aTemplateThatSkbPoolRefusesFailsClosedWithoutAnyKeyboard() {
        RecordingFactory factory = new RecordingFactory(-1);
        KeyboardRuBuilderFailPool pool = new KeyboardRuBuilderFailPool();
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        profile(false), "keyboard-ru-tails", pool, null, null, null, null, factory);
        assertEquals(
                null,
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root()));
        assertEquals(0, factory.created, "no SoftKeyboard may exist without a SkbTemplate");
    }

    @Test
    void reconcileToggleStatesDisablesCnCandidateAndEnablesTheToggleSet() {
        RecordingFactory factory = new RecordingFactory(-1);
        KeyboardRuBuilderSwitcherFixture switcher =
                new KeyboardRuBuilderSwitcherFixture(true, new Object());
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        profile(true),
                        "keyboard-ru-tails",
                        new KeyboardRuBuilderPoolFixture(),
                        switcher,
                        null,
                        null,
                        null,
                        factory);
        Object built =
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());
        assertTrue(built instanceof KeyboardRuBuilderKeyboardFixture);
        KeyboardRuBuilderKeyboardFixture keyboard = (KeyboardRuBuilderKeyboardFixture) built;
        assertTrue(keyboard.cnCandidateDisabled, "the CnCandidate toggle must be disabled");
        assertTrue(keyboard.toggleStatesEnabled, "the toggle state list must be enabled");
        assertTrue(keyboard.rows.size() > 0);
    }

    @Test
    void reconcileToggleStatesWithoutASwitcherIsSkippedSilently() {
        RecordingFactory factory = new RecordingFactory(-1);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        profile(false),
                        "keyboard-ru-tails",
                        new KeyboardRuBuilderPoolFixture(),
                        null,
                        null,
                        null,
                        null,
                        factory);
        Object built =
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());
        assertTrue(built instanceof KeyboardRuBuilderKeyboardFixture);
    }

    // ------------------------------------------------------------------
    // Local fixtures (independent of the contract suite's own classes)
    // ------------------------------------------------------------------

    static final class RecordingFactory implements KeyboardRuBuilder.InstanceFactory {
        final int failAt;
        int created;

        RecordingFactory(int failAt) {
            this.failAt = failAt;
        }

        @Override
        public Object create(String bindingKey, Object... arguments) {
            if ("soft-keyboard-constructor".equals(bindingKey)) {
                return new KeyboardRuBuilderKeyboardFixture(
                        (Integer) arguments[0], (Integer) arguments[2], (Integer) arguments[3]);
            }
            created++;
            if (created == failAt) return null;
            if ("soft-key-toggle-constructor".equals(bindingKey)) {
                return new KeyboardRuBuilderToggleKeyFixture();
            }
            return new KeyboardRuBuilderKeyFixture();
        }
    }

    static final class KeyboardRuBuilderTemplateFixture {
        Object getDefaultKey(int id) {
            return new KeyboardRuBuilderKeyFixture();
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

    static final class KeyboardRuBuilderPoolFixture {
        final Object template = new KeyboardRuBuilderTemplateFixture();

        Object getSkbTemplate(int resId, Object context) {
            return template;
        }
    }

    static final class KeyboardRuBuilderFailPool {
        Object getSkbTemplate(int resId, Object context) {
            return null;
        }
    }

    /** Behavioural OEM switcher fixture: returns optional CnCandidate / toggle states. */
    static final class KeyboardRuBuilderSwitcherFixture {
        final Object cnCandidate;
        final Object toggleStates;
        boolean cnCandidateDisabled;
        boolean toggleStatesEnabled;

        KeyboardRuBuilderSwitcherFixture(Object cnCandidate, Object toggleStates) {
            this.cnCandidate = cnCandidate;
            this.toggleStates = toggleStates;
        }

        Object getCnCandidateToggleState() {
            return cnCandidate;
        }

        Object getToggleStates() {
            return toggleStates;
        }
    }

    static class KeyboardRuBuilderKeyboardFixture {
        final int xmlId;
        final List<Object> rows = new ArrayList<>();
        boolean cnCandidateDisabled;
        boolean toggleStatesEnabled;

        KeyboardRuBuilderKeyboardFixture(int xmlId, int width, int height) {
            this.xmlId = xmlId;
        }

        void disableToggleState(Object state, boolean enable) {
            cnCandidateDisabled = true;
        }

        void enableToggleStates(Object states) {
            toggleStatesEnabled = true;
        }

        void setFlags(boolean a, boolean b, boolean c, boolean d) {}

        void setKeyMargins(float x, float y) {}

        void beginNewRow(int id, float top) {
            rows.add(new Object());
        }

        boolean addSoftKey(Object key) {
            return true;
        }

        void setSkbCoreSize(int width, int height) {}
    }

    static class KeyboardRuBuilderKeyFixture {
        int keyCode;

        void setKeyAttribute(int code, String label, boolean repeat, boolean balloon) {
            keyCode = code;
        }

        void setPopupSkbId(int id) {}

        void setKeyType(Object type, Object icon, Object popup) {}

        void setKeyDimensions(float l, float t, float r, float b) {}

        void setSkbCoreSize(int width, int height) {}

        void changeCase(boolean upper) {}
    }

    static final class KeyboardRuBuilderToggleKeyFixture extends KeyboardRuBuilderKeyFixture {
        Object createToggleState() {
            return new KeyboardRuBuilderStateFixture();
        }

        void setToggleStates(Object first) {}
    }

    /** ToggleState fixture: the builder writes ids, flags and fields reflectively. */
    public static final class KeyboardRuBuilderStateFixture {
        public int stateId;
        public int keyCode;
        public String label;
        public Object icon;
        public Object iconPopup;
        public Object keyType;
        public Object next;

        public void setStateId(int id) {
            stateId = id;
        }

        public void setStateFlags(boolean repeat, boolean balloon) {}
    }

    /**
     * Synthetic RussianProfile with the switcher reconciliation methods bound when
     * {@code withSwitcher} is set, so the builder can run its final reconciliation.
     */
    private static KeyboardOemContract.RussianProfile profile(boolean withSwitcher) {
        Map<String, Object> handles = new LinkedHashMap<>();
        bind(
                handles,
                "keyboard-begin-row",
                KeyboardRuBuilderKeyboardFixture.class,
                "beginNewRow",
                int.class,
                float.class);
        bind(
                handles,
                "keyboard-set-core-size",
                KeyboardRuBuilderKeyboardFixture.class,
                "setSkbCoreSize",
                int.class,
                int.class);
        bind(
                handles,
                "pool-get-template",
                KeyboardRuBuilderPoolFixture.class,
                "getSkbTemplate",
                int.class,
                Object.class);
        bind(
                handles,
                "keyboard-fail-pool-get-template",
                KeyboardRuBuilderFailPool.class,
                "getSkbTemplate",
                int.class,
                Object.class);
        bind(
                handles,
                "keyboard-set-flags",
                KeyboardRuBuilderKeyboardFixture.class,
                "setFlags",
                boolean.class,
                boolean.class,
                boolean.class,
                boolean.class);
        bind(
                handles,
                "keyboard-set-key-margins",
                KeyboardRuBuilderKeyboardFixture.class,
                "setKeyMargins",
                float.class,
                float.class);
        bind(
                handles,
                "template-get-default-key",
                KeyboardRuBuilderTemplateFixture.class,
                "getDefaultKey",
                int.class);
        bind(
                handles,
                "key-set-attribute",
                KeyboardRuBuilderKeyFixture.class,
                "setKeyAttribute",
                int.class,
                String.class,
                boolean.class,
                boolean.class);
        bind(
                handles,
                "key-set-popup-id",
                KeyboardRuBuilderKeyFixture.class,
                "setPopupSkbId",
                int.class);
        bind(
                handles,
                "template-get-key-type",
                KeyboardRuBuilderTemplateFixture.class,
                "getKeyType",
                int.class);
        bind(
                handles,
                "key-set-type",
                KeyboardRuBuilderKeyFixture.class,
                "setKeyType",
                Object.class,
                Object.class,
                Object.class);
        bind(
                handles,
                "key-set-dimensions",
                KeyboardRuBuilderKeyFixture.class,
                "setKeyDimensions",
                float.class,
                float.class,
                float.class,
                float.class);
        bind(
                handles,
                "key-set-core-size",
                KeyboardRuBuilderKeyFixture.class,
                "setSkbCoreSize",
                int.class,
                int.class);
        bind(
                handles,
                "key-change-case",
                KeyboardRuBuilderKeyFixture.class,
                "changeCase",
                boolean.class);
        bind(
                handles,
                "keyboard-add-key",
                KeyboardRuBuilderKeyboardFixture.class,
                "addSoftKey",
                Object.class);
        bind(
                handles,
                "toggle-create-state",
                KeyboardRuBuilderToggleKeyFixture.class,
                "createToggleState");
        bind(
                handles,
                "toggle-state-set-id",
                KeyboardRuBuilderStateFixture.class,
                "setStateId",
                int.class);
        bind(
                handles,
                "toggle-state-set-flags",
                KeyboardRuBuilderStateFixture.class,
                "setStateFlags",
                boolean.class,
                boolean.class);
        bind(
                handles,
                "toggle-set-states",
                KeyboardRuBuilderToggleKeyFixture.class,
                "setToggleStates",
                Object.class);
        handles.put(
                "toggle-state-key-code",
                AgentKeyboardResolvedProfileHarness.field(
                        KeyboardRuBuilderStateFixture.class, "keyCode"));
        handles.put(
                "toggle-state-key-label",
                AgentKeyboardResolvedProfileHarness.field(
                        KeyboardRuBuilderStateFixture.class, "label"));
        handles.put(
                "toggle-state-key-icon",
                AgentKeyboardResolvedProfileHarness.field(
                        KeyboardRuBuilderStateFixture.class, "icon"));
        handles.put(
                "toggle-state-key-icon-popup",
                AgentKeyboardResolvedProfileHarness.field(
                        KeyboardRuBuilderStateFixture.class, "iconPopup"));
        handles.put(
                "toggle-state-key-type",
                AgentKeyboardResolvedProfileHarness.field(
                        KeyboardRuBuilderStateFixture.class, "keyType"));
        handles.put(
                "toggle-state-next",
                AgentKeyboardResolvedProfileHarness.field(
                        KeyboardRuBuilderStateFixture.class, "next"));
        bind(
                handles,
                "template-get-default-key-icon",
                KeyboardRuBuilderTemplateFixture.class,
                "getDefaultKeyIcon",
                int.class);
        bind(
                handles,
                "template-get-default-key-icon-popup",
                KeyboardRuBuilderTemplateFixture.class,
                "getDefaultKeyIconPopup",
                int.class);
        if (withSwitcher) {
            bind(
                    handles,
                    "switcher-cn-candidate-state",
                    KeyboardRuBuilderSwitcherFixture.class,
                    "getCnCandidateToggleState");
            bind(
                    handles,
                    "switcher-get-toggle-states",
                    KeyboardRuBuilderSwitcherFixture.class,
                    "getToggleStates");
            bind(
                    handles,
                    "keyboard-disable-toggle",
                    KeyboardRuBuilderKeyboardFixture.class,
                    "disableToggleState",
                    Object.class,
                    boolean.class);
            bind(
                    handles,
                    "keyboard-enable-toggle",
                    KeyboardRuBuilderKeyboardFixture.class,
                    "enableToggleStates",
                    Object.class);
        }
        return AgentKeyboardResolvedProfileHarness.russian(handles);
    }

    private static void bind(
            Map<String, Object> handles,
            String key,
            Class<?> owner,
            String name,
            Class<?>... args) {
        handles.put(key, AgentKeyboardResolvedProfileHarness.method(owner, name, args));
    }

    private static void assertRejected(
            KeyboardRuLayoutDefinition.ObjectNode attrs,
            KeyboardRuLayoutDefinition.ObjectNode key,
            float currentX,
            float currentY,
            String label) {
        try {
            KeyboardRuBuilder.keyGeometry(attrs, key, currentX, currentY);
            throw new AssertionError("geometry must be rejected: " + label);
        } catch (IllegalStateException expected) {
            assertEquals("keyboard-key-geometry-invalid", expected.getMessage());
        }
    }
}
