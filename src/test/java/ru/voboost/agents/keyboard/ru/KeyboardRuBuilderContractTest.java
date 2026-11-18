package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ArrayNode;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ObjectNode;

class KeyboardRuBuilderContractTest {
    @Test
    void embeddedLayoutHasCompleteFiniteInventory() throws Exception {
        ObjectNode keyboard = KeyboardRuAssets.LAYOUT.root().getJSONObject("keyboard");
        ArrayNode rows = keyboard.getJSONArray("rows");
        int keys = 0;
        int toggleStates = 0;
        for (int row = 0; row < rows.length(); row++) {
            ArrayNode rowKeys = rows.getJSONObject(row).getJSONArray("keys");
            keys += rowKeys.length();
            for (int key = 0; key < rowKeys.length(); key++) {
                ArrayNode states = rowKeys.getJSONObject(key).optJSONArray("toggle_states");
                if (states != null) toggleStates += states.length();
            }
        }
        assertEquals(7, rows.length());
        assertEquals(63, keys);
        assertEquals(35, toggleStates);
    }

    @Test
    void everyEmbeddedKeyHasBoundedOemGeometry() throws Exception {
        ObjectNode keyboard = KeyboardRuAssets.LAYOUT.root().getJSONObject("keyboard");
        ObjectNode attrs = keyboard.getJSONObject("attrs");
        ArrayNode rows = keyboard.getJSONArray("rows");
        float currentY = 0.0f;
        for (int rowIndex = 0; rowIndex < rows.length(); rowIndex++) {
            ObjectNode row = rows.getJSONObject(rowIndex);
            float currentX = (float) row.optDouble("start_pos_x", 0.0d);
            if (row.has("start_pos_y")) currentY = (float) row.getDouble("start_pos_y");
            ArrayNode keys = row.getJSONArray("keys");
            for (int keyIndex = 0; keyIndex < keys.length(); keyIndex++) {
                float[] geometry =
                        KeyboardRuBuilder.keyGeometry(
                                attrs, keys.getJSONObject(keyIndex), currentX, currentY);
                assertTrue(geometry[0] >= 0.0f);
                assertTrue(
                        geometry[0] >= currentX,
                        "row " + rowIndex + " key " + keyIndex + " overlaps its predecessor");
                assertTrue(geometry[2] <= 1.0f);
                assertTrue(geometry[3] <= 1.0f);
                currentX = geometry[2];
            }
            if (row.optInt("row_id", -1) >= 12) {
                assertEquals(0.9906f, currentX, 0.00001f);
            }
            currentY += (float) attrs.getDouble("height");
        }
    }

    @Test
    void bottomRowsMatchCanonicalFree603QwertyBoundaries() throws Exception {
        ObjectNode keyboard = KeyboardRuAssets.LAYOUT.root().getJSONObject("keyboard");
        assertEquals(
                "@xml/skb_template1", keyboard.getJSONObject("attrs").getString("skb_template"));
        ArrayNode rows = keyboard.getJSONArray("rows");
        for (int rowIndex = 3; rowIndex < rows.length(); rowIndex++) {
            ArrayNode keys = rows.getJSONObject(rowIndex).getJSONArray("keys");
            assertBounds(keys.getJSONObject(0), 0.1672f, 0.2495f);
            assertBounds(keys.getJSONObject(1), 0.2495f, 0.4141f);
            if (rowIndex <= 4) {
                assertBounds(keys.getJSONObject(2), 0.4141f, 0.4964f);
                assertBounds(keys.getJSONObject(3), 0.4964f, 0.6610f);
            } else {
                assertBounds(keys.getJSONObject(2), 0.4141f, 0.5787f);
                assertBounds(keys.getJSONObject(3), 0.5787f, 0.6610f);
            }
            assertBounds(keys.getJSONObject(4), 0.6610f, 0.7433f);
            assertBounds(keys.getJSONObject(5), 0.7433f, 0.8256f);
            assertBounds(keys.getJSONObject(6), 0.8260f, 0.9906f);
        }
    }

    @Test
    void geometryRejectsAKeyThatStartsInsideItsPredecessor() throws Exception {
        ObjectNode attrs = new ObjectNode("width", 0.2, "height", 0.2);
        ObjectNode key = new ObjectNode("start_pos_x", 0.1);

        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        KeyboardRuBuilder.keyGeometry(attrs, key, 0.25f, 0.2f);
                    }
                });
    }

    @Test
    void perKeyStartAndHeightOverrideDefaults() throws Exception {
        ObjectNode attrs = new ObjectNode("width", 0.1, "height", 0.2);
        ObjectNode key = new ObjectNode("start_pos_x", 0.25, "width", 0.3, "height", 0.4);

        float[] geometry = KeyboardRuBuilder.keyGeometry(attrs, key, 0.1f, 0.5f);

        assertEquals(0.25f, geometry[0], 0.00001f);
        assertEquals(0.5f, geometry[1], 0.00001f);
        assertEquals(0.55f, geometry[2], 0.00001f);
        assertEquals(0.9f, geometry[3], 0.00001f);
    }

    private static void assertBounds(ObjectNode key, float expectedLeft, float expectedRight)
            throws Exception {
        float left = (float) key.optDouble("start_pos_x", Float.NaN);
        float width = (float) key.optDouble("width", 0.0823d);
        if (Float.isNaN(left)) left = expectedLeft;
        assertEquals(expectedLeft, left, 0.00001f);
        assertEquals(expectedRight, left + width, 0.00001f);
    }

    @Test
    void behavioralOemFixtureBuildsCompleteKeyboardWithExactBoxing() throws Exception {
        FixtureFactory factory = new FixtureFactory(-1);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        fixtureProfile(),
                        "keyboard-ru-test",
                        new FixturePool(),
                        null,
                        null,
                        null,
                        null,
                        factory);

        Object built =
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());

        assertTrue(built instanceof FixtureKeyboard);
        FixtureKeyboard keyboard = (FixtureKeyboard) built;
        assertEquals(7, keyboard.rows.size());
        assertEquals(63, keyboard.keyCount());
        assertEquals(35, factory.toggleStates);
        assertEquals(77, keyboard.xmlId);
        assertEquals(1920, keyboard.coreWidth);
        assertEquals(720, keyboard.coreHeight);
        assertEquals(0.1672f, keyboard.rows.get(3).keys.get(0).left, 0.00001f);
        assertEquals(0.9906f, keyboard.rows.get(3).keys.get(6).right, 0.00001f);
        assertTrue(factory.exactConstructorBoxing);
        assertTrue(factory.exactFloatDimensions);
        assertTrue(factory.popupCodesAreReal);
    }

    @Test
    void behavioralOemFixtureRejectsPartialKeyboard() throws Exception {
        FixtureFactory factory = new FixtureFactory(10);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        fixtureProfile(),
                        "keyboard-ru-test",
                        new FixturePool(),
                        null,
                        null,
                        null,
                        null,
                        factory);

        assertEquals(
                null,
                builder.buildRussianKeyboard(77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root()));
    }

    @Test
    void malformedRuntimeTemplatesAndNullConstructorsFailClosedWithoutPartialKeyboard() {
        KeyboardRuBuilder builder = builder(new FixtureFactory(-1));
        assertEquals(null, builder.buildRussianKeyboard(1, null, 10, 10, null));
        assertEquals(null, builder.buildRussianKeyboard(1, null, 10, 10, new ObjectNode()));
        assertEquals(
                null,
                builder.buildRussianKeyboard(
                        1, null, 10, 10, new ObjectNode("keyboard", new ObjectNode())));
        assertEquals(
                null,
                builder.buildRussianKeyboard(
                        1,
                        null,
                        10,
                        10,
                        new ObjectNode(
                                "keyboard",
                                new ObjectNode(
                                        "attrs",
                                        new ObjectNode(),
                                        "rows",
                                        new ArrayNode((ObjectNode) null)))));
        assertEquals(
                null,
                builder.buildRussianKeyboard(
                        1,
                        null,
                        10,
                        10,
                        new ObjectNode(
                                "keyboard",
                                new ObjectNode(
                                        "attrs",
                                        new ObjectNode(),
                                        "rows",
                                        new ArrayNode(new ObjectNode())))));

        KeyboardRuBuilder nullFactory =
                new KeyboardRuBuilder(
                        fixtureProfile(),
                        "keyboard-ru-test",
                        new FixturePool(),
                        null,
                        null,
                        null,
                        null,
                        new KeyboardRuBuilder.InstanceFactory() {
                            @Override
                            public Object create(String bindingKey, Object... arguments) {
                                return null;
                            }
                        });
        assertEquals(
                null,
                nullFactory.buildRussianKeyboard(
                        77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root()));
    }

    private static KeyboardRuBuilder builder(KeyboardRuBuilder.InstanceFactory factory) {
        return new KeyboardRuBuilder(
                fixtureProfile(),
                "keyboard-ru-test",
                new FixturePool(),
                null,
                null,
                null,
                null,
                factory);
    }

    @Test
    void throwingRequiredMutatorsRejectTheWholeKeyboard() throws Exception {
        for (String mutator :
                new String[] {"setKeyAttribute", "setKeyDimensions", "setToggleStates"}) {
            FixtureFactory factory = new FixtureFactory(mutator);
            KeyboardRuBuilder builder =
                    new KeyboardRuBuilder(
                            fixtureProfile(),
                            "keyboard-ru-test",
                            new FixturePool(),
                            null,
                            null,
                            null,
                            null,
                            factory);

            assertEquals(
                    null,
                    builder.buildRussianKeyboard(
                            77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root()),
                    mutator + " failure must not publish a partial keyboard");
        }
    }

    @Test
    void whiteThemeShiftUsesMinusOneAndOverridesMainAndPopupIcons() throws Exception {
        FixtureFactory factory = new FixtureFactory(-1);
        KeyboardRuBuilder builder =
                new KeyboardRuBuilder(
                        fixtureProfile(),
                        "keyboard-ru-test",
                        new FixturePool(),
                        null,
                        null,
                        "white",
                        new FixtureThemeManager("white"),
                        factory,
                        new KeyboardRuBuilder.NamedDrawableResolver() {
                            @Override
                            public Object resolve(String drawableName) {
                                return drawableName;
                            }
                        });

        FixtureKeyboard keyboard =
                (FixtureKeyboard)
                        builder.buildRussianKeyboard(
                                77, null, 1920, 720, KeyboardRuAssets.LAYOUT.root());
        FixtureToggleKey shift = (FixtureToggleKey) keyboard.rows.get(2).keys.get(0);
        assertEquals(KeyboardConstants.KEY_CODE_SHIFT, shift.keyCode);
        FixtureToggleState state = (FixtureToggleState) shift.mToggleState;

        assertStateIcons(state, 2, "shift_lower_c53_white");
        state = (FixtureToggleState) state.mNextState;
        assertStateIcons(state, 3, "shift_uppercase_c53_white");
        state = (FixtureToggleState) state.mNextState;
        assertStateIcons(state, 16, "shift_uppercase_c53_temp_white");
    }

    private static void assertStateIcons(
            FixtureToggleState state, int expectedState, String expectedIcon) {
        assertEquals(expectedState, state.stateId);
        assertEquals(expectedIcon, state.mKeyIcon);
        assertEquals(expectedIcon, state.mKeyIconPopup);
    }

    private static ru.voboost.agents.keyboard.KeyboardOemContract.RussianProfile fixtureProfile() {
        Map<String, Object> h = new LinkedHashMap<>();
        bind(h, "keyboard-begin-row", FixtureKeyboard.class, "beginNewRow", int.class, float.class);
        bind(
                h,
                "keyboard-set-core-size",
                FixtureKeyboard.class,
                "setSkbCoreSize",
                int.class,
                int.class);
        bind(h, "pool-get-template", FixturePool.class, "getSkbTemplate", int.class, Object.class);
        bind(
                h,
                "keyboard-set-flags",
                FixtureKeyboard.class,
                "setFlags",
                boolean.class,
                boolean.class,
                boolean.class,
                boolean.class);
        bind(
                h,
                "keyboard-set-key-margins",
                FixtureKeyboard.class,
                "setKeyMargins",
                float.class,
                float.class);
        bind(h, "template-get-default-key", FixtureTemplate.class, "getDefaultKey", int.class);
        bind(
                h,
                "key-set-attribute",
                FixtureKey.class,
                "setKeyAttribute",
                int.class,
                String.class,
                boolean.class,
                boolean.class);
        bind(h, "key-set-popup-id", FixtureKey.class, "setPopupSkbId", int.class);
        bind(h, "template-get-key-type", FixtureTemplate.class, "getKeyType", int.class);
        bind(
                h,
                "key-set-type",
                FixtureKey.class,
                "setKeyType",
                Object.class,
                Object.class,
                Object.class);
        bind(
                h,
                "key-set-dimensions",
                FixtureKey.class,
                "setKeyDimensions",
                float.class,
                float.class,
                float.class,
                float.class);
        bind(h, "key-set-core-size", FixtureKey.class, "setSkbCoreSize", int.class, int.class);
        bind(h, "key-change-case", FixtureKey.class, "changeCase", boolean.class);
        bind(h, "keyboard-add-key", FixtureKeyboard.class, "addSoftKey", FixtureKey.class);
        bind(h, "toggle-create-state", FixtureToggleKey.class, "createToggleState");
        bind(h, "toggle-state-set-id", FixtureToggleState.class, "setStateId", int.class);
        bind(
                h,
                "toggle-state-set-flags",
                FixtureToggleState.class,
                "setStateFlags",
                boolean.class,
                boolean.class);
        bind(h, "toggle-set-states", FixtureToggleKey.class, "setToggleStates", Object.class);
        bind(
                h,
                "template-get-default-key-icon",
                FixtureTemplate.class,
                "getDefaultKeyIcon",
                int.class);
        bind(
                h,
                "template-get-default-key-icon-popup",
                FixtureTemplate.class,
                "getDefaultKeyIconPopup",
                int.class);
        bind(h, "theme-current-title", FixtureThemeManager.class, "getCurrentThemeTitle");
        h.put(
                "toggle-state-key-code",
                AgentKeyboardResolvedProfileHarness.field(FixtureToggleState.class, "mKeyCode"));
        h.put(
                "toggle-state-key-label",
                AgentKeyboardResolvedProfileHarness.field(FixtureToggleState.class, "mKeyLabel"));
        h.put(
                "toggle-state-key-icon",
                AgentKeyboardResolvedProfileHarness.field(FixtureToggleState.class, "mKeyIcon"));
        h.put(
                "toggle-state-key-icon-popup",
                AgentKeyboardResolvedProfileHarness.field(
                        FixtureToggleState.class, "mKeyIconPopup"));
        h.put(
                "toggle-state-key-type",
                AgentKeyboardResolvedProfileHarness.field(FixtureToggleState.class, "mKeyType"));
        h.put(
                "toggle-state-next",
                AgentKeyboardResolvedProfileHarness.field(FixtureToggleState.class, "mNextState"));
        return AgentKeyboardResolvedProfileHarness.russian(h);
    }

    private static void bind(
            Map<String, Object> h, String key, Class<?> owner, String name, Class<?>... args) {
        h.put(key, AgentKeyboardResolvedProfileHarness.method(owner, name, args));
    }

    static final class FixtureFactory implements KeyboardRuBuilder.InstanceFactory {
        final int failAtKey;
        final String failMutation;
        int createdKeys;
        int toggleStates;
        boolean exactConstructorBoxing;
        boolean exactFloatDimensions = true;
        boolean popupCodesAreReal = true;

        FixtureFactory(int failAtKey) {
            this(failAtKey, null);
        }

        FixtureFactory(String failMutation) {
            this(-1, failMutation);
        }

        private FixtureFactory(int failAtKey, String failMutation) {
            this.failAtKey = failAtKey;
            this.failMutation = failMutation;
        }

        @Override
        public Object create(String className, Object... arguments) {
            if ("soft-keyboard-constructor".equals(className)) {
                exactConstructorBoxing =
                        arguments.length == 4
                                && arguments[0] instanceof Integer
                                && arguments[2] instanceof Integer
                                && arguments[3] instanceof Integer;
                return new FixtureKeyboard(
                        (Integer) arguments[0], (Integer) arguments[2], (Integer) arguments[3]);
            }
            createdKeys++;
            if (createdKeys == failAtKey) return null;
            if ("soft-key-toggle-constructor".equals(className)) {
                return new FixtureToggleKey(this);
            }
            if ("soft-key-constructor".equals(className)) return new FixtureKey(this);
            return null;
        }
    }

    static final class FixturePool {
        final FixtureTemplate template = new FixtureTemplate();

        Object getSkbTemplate(int ignored, Object context) {
            return template;
        }
    }

    static final class FixtureThemeManager {
        final String currentThemeTitle;

        FixtureThemeManager(String currentThemeTitle) {
            this.currentThemeTitle = currentThemeTitle;
        }

        String getCurrentThemeTitle() {
            return currentThemeTitle;
        }
    }

    static final class FixtureTemplate {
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

    static final class FixtureKeyboard {
        final int xmlId;
        final List<FixtureRow> rows = new ArrayList<>();
        int coreWidth;
        int coreHeight;

        FixtureKeyboard(int xmlId, int width, int height) {
            this.xmlId = xmlId;
            this.coreWidth = width;
            this.coreHeight = height;
        }

        void setFlags(boolean cache, boolean sticky, boolean qwerty, boolean upper) {}

        void setKeyMargins(float x, float y) {}

        void beginNewRow(int id, float top) {
            rows.add(new FixtureRow());
        }

        boolean addSoftKey(FixtureKey key) {
            rows.get(rows.size() - 1).keys.add(key);
            return true;
        }

        void setSkbCoreSize(int width, int height) {
            coreWidth = width;
            coreHeight = height;
        }

        int keyCount() {
            int count = 0;
            for (FixtureRow row : rows) count += row.keys.size();
            return count;
        }
    }

    static final class FixtureRow {
        final List<FixtureKey> keys = new ArrayList<>();
    }

    static class FixtureKey {
        final FixtureFactory factory;
        float left;
        float right;
        int keyCode;
        int popupSkbId;

        FixtureKey(FixtureFactory factory) {
            this.factory = factory;
        }

        void setKeyAttribute(int code, String label, boolean repeat, boolean balloon) {
            if ("setKeyAttribute".equals(factory.failMutation)) {
                throw new IllegalStateException("synthetic setKeyAttribute failure");
            }
            keyCode = code;
        }

        void setPopupSkbId(int id) {
            popupSkbId = id;
        }

        void setKeyType(Object type, Object icon, Object popup) {
            if (popup instanceof Integer && ((Integer) popup).intValue() != keyCode) {
                factory.popupCodesAreReal = false;
            }
        }

        void setKeyDimensions(float left, float top, float right, float bottom) {
            if ("setKeyDimensions".equals(factory.failMutation)) {
                throw new IllegalStateException("synthetic setKeyDimensions failure");
            }
            this.left = left;
            this.right = right;
            factory.exactFloatDimensions &=
                    Float.isFinite(left)
                            && Float.isFinite(top)
                            && Float.isFinite(right)
                            && Float.isFinite(bottom);
        }

        void setSkbCoreSize(int width, int height) {}

        void changeCase(boolean upper) {}
    }

    static final class FixtureToggleKey extends FixtureKey {
        Object mToggleState;

        FixtureToggleKey(FixtureFactory factory) {
            super(factory);
        }

        Object createToggleState() {
            factory.toggleStates++;
            return new FixtureToggleState();
        }

        void setToggleStates(Object first) {
            if ("setToggleStates".equals(factory.failMutation)) {
                throw new IllegalStateException("synthetic setToggleStates failure");
            }
            mToggleState = first;
        }
    }

    static final class FixtureToggleState {
        int stateId;
        int mKeyCode;
        String mKeyLabel;
        Object mKeyIcon;
        Object mKeyIconPopup;
        Object mKeyType;
        Object mNextState;

        void setStateId(int state) {
            stateId = state;
        }

        void setStateFlags(boolean repeat, boolean balloon) {}
    }
}
