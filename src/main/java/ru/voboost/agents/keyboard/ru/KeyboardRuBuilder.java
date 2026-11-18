package ru.voboost.agents.keyboard.ru;

import java.util.Map;

import android.content.Context;
import android.graphics.drawable.Drawable;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.agents.keyboard.KeyboardOemContract;
import ru.voboost.agents.keyboard.KeyboardResources;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ArrayNode;
import ru.voboost.agents.keyboard.ru.KeyboardRuLayoutDefinition.ObjectNode;

/**
 * Builds a Qinggan {@code SoftKeyboard} for the Russian (JCUKEN) layout from a
 * parsed template.
 *
 * <p>The builder walks {@code template.keyboard.rows[].keys[]} and, for each
 * key, constructs the matching {@code SoftKey}/{@code SoftKeyToggle} via the
 * signed-contract handles, wires toggle-state icons (theme-aware), assigns the
 * key type, dimensions, and adds it to the keyboard. Special handling preserves
 * the canonical OEM white-theme Shift icons, language-switch icons,
 * hide-keyboard icon, and minimum-size validation.
 *
 * <p>Every OEM type is resolved reflectively in the host classloader (the
 * classes are not on the agent's compile classpath), and incomplete builds fail
 * closed without returning a partial keyboard.
 */
final class KeyboardRuBuilder implements KeyboardRuAgent.RussianKeyboardBuilder {
    interface InstanceFactory {
        Object create(String bindingKey, Object... arguments);
    }

    interface NamedDrawableResolver {
        Object resolve(String drawableName);
    }

    // --- JSON keys of the template document ---
    private static final String KEY_KEYBOARD = "keyboard";
    private static final String KEY_ATTRS = "attrs";
    private static final String KEY_ROWS = "rows";
    private static final String KEY_KEYS = "keys";
    private static final String KEY_CODE = "code";
    private static final String KEY_LABEL = "label";
    private static final String KEY_ID = "id";
    private static final String KEY_TOGGLE_STATES = "toggle_states";
    private static final String KEY_STATE_ID = "state_id";
    private static final String KEY_ICON = "icon";
    private static final String KEY_ICON_POPUP = "icon_popup";
    private static final String KEY_KEY_TYPE = "key_type";
    private static final String KEY_REPEAT = "repeat";
    private static final String KEY_BALLOON = "balloon";
    private static final String KEY_POPUP_SKB = "popup_skb";
    private static final String KEY_WIDTH = "width";
    private static final String KEY_HEIGHT = "height";
    private static final String KEY_ROW_ID = "row_id";
    private static final String KEY_START_POS_X = "start_pos_x";
    private static final String KEY_START_POS_Y = "start_pos_y";
    private static final String KEY_SKB_TEMPLATE = "skb_template";
    private static final String KEY_SKB_CACHE_FLAG = "skb_cache_flag";
    private static final String KEY_SKB_STICKY_FLAG = "skb_sticky_flag";
    private static final String KEY_QWERTY = "qwerty";
    private static final String KEY_QWERTY_UPPERCASE = "qwerty_uppercase";
    private static final String KEY_KEY_XMARGIN = "key_xmargin";
    private static final String KEY_KEY_YMARGIN = "key_ymargin";

    private final KeyboardOemContract.RussianProfile oem;
    private final String agentId;
    private final Object skbPoolInstance;
    private final Object inputModeSwitcherInstance;
    private final Map<String, Drawable> icons;
    private final Object whiteThemeTitle;
    private final Object themeManagerInstance;
    private final InstanceFactory instanceFactory;
    private final NamedDrawableResolver namedDrawableResolver;

    /**
     * @param oem                       typed handles resolved from the selected OEM profile.
     * @param agentId                   exact agent ID used as the diagnostics source.
     * @param skbPoolInstance           {@code SkbPool.getInstance()} (for {@code getSkbTemplate}).
     * @param inputModeSwitcherInstance {@code InputModeSwitcher.getInstance()} (for the final
     *                                  toggle-state reconciliation).
     * @param icons                     decoded input-method icons keyed by config name.
     * @param whiteThemeTitle           {@code ThemeManager.DEFAULT_THEME_TITLE2} value, or null if
     *                                  unresolved (disables white-theme icon paths).
     * @param themeManagerInstance      {@code ThemeManager.getInstance(context)}, or null — used to
     *                                  read the current theme title at build time.
     */
    KeyboardRuBuilder(
            KeyboardOemContract.RussianProfile oem,
            String agentId,
            Object skbPoolInstance,
            Object inputModeSwitcherInstance,
            Map<String, Drawable> icons,
            Object whiteThemeTitle,
            Object themeManagerInstance) {
        this(
                oem,
                agentId,
                skbPoolInstance,
                inputModeSwitcherInstance,
                icons,
                whiteThemeTitle,
                themeManagerInstance,
                new InstanceFactory() {
                    @Override
                    public Object create(String bindingKey, Object... arguments) {
                        return oem.construct(bindingKey, arguments);
                    }
                },
                null);
    }

    KeyboardRuBuilder(
            KeyboardOemContract.RussianProfile oem,
            String agentId,
            Object skbPoolInstance,
            Object inputModeSwitcherInstance,
            Map<String, Drawable> icons,
            Object whiteThemeTitle,
            Object themeManagerInstance,
            InstanceFactory instanceFactory) {
        this(
                oem,
                agentId,
                skbPoolInstance,
                inputModeSwitcherInstance,
                icons,
                whiteThemeTitle,
                themeManagerInstance,
                instanceFactory,
                null);
    }

    KeyboardRuBuilder(
            KeyboardOemContract.RussianProfile oem,
            String agentId,
            Object skbPoolInstance,
            Object inputModeSwitcherInstance,
            Map<String, Drawable> icons,
            Object whiteThemeTitle,
            Object themeManagerInstance,
            InstanceFactory instanceFactory,
            NamedDrawableResolver namedDrawableResolver) {
        this.oem = oem;
        this.agentId = agentId;
        this.skbPoolInstance = skbPoolInstance;
        this.inputModeSwitcherInstance = inputModeSwitcherInstance;
        this.icons = icons;
        this.whiteThemeTitle = whiteThemeTitle;
        this.themeManagerInstance = themeManagerInstance;
        this.instanceFactory = instanceFactory;
        this.namedDrawableResolver = namedDrawableResolver;
    }

    /**
     * Build the Russian keyboard.
     *
     * @param xmlId    the XML layout resource id passed to {@code getSoftKeyboard}.
     * @param context  the host {@link Context}.
     * @param width    keyboard core width (passed from {@code getSoftKeyboard}).
     * @param height   keyboard core height.
     * @param template the parsed template document.
     * @return a new {@code SoftKeyboard} instance, or {@code null} on failure.
     */
    @Override
    public Object buildRussianKeyboard(
            int xmlId, Context context, int width, int height, ObjectNode template) {
        if (template == null) {
            AgentDiagnostics.debug(agentId, "keyboard.build", "template-unavailable");
            return null;
        }
        ObjectNode keyboard = template.optJSONObject(KEY_KEYBOARD);
        if (keyboard == null) {
            AgentDiagnostics.debug(agentId, "keyboard.build", "keyboard-section-unavailable");
            return null;
        }
        ObjectNode attrs = keyboard.optJSONObject(KEY_ATTRS);
        ArrayNode rows = keyboard.optJSONArray(KEY_ROWS);
        if (attrs == null || rows == null) {
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard.build",
                    "template-incomplete",
                    "attrs_available",
                    attrs != null,
                    "rows_available",
                    rows != null);
            return null;
        }

        AgentDiagnostics.debug(
                agentId,
                "keyboard.build",
                "started",
                "xml_id",
                xmlId,
                "row_count",
                rows.length(),
                "width",
                width,
                "height",
                height);

        try {
            Object skbTemplate = loadSkbTemplate(attrs, context);
            if (skbTemplate == null) return null;

            Object softKeyboard = createSoftKeyboard(xmlId, skbTemplate, width, height);
            if (softKeyboard == null) {
                reportFailure(
                        "keyboard.create",
                        "soft-keyboard-unavailable",
                        "contract constructor returned null",
                        "xml_id",
                        xmlId);
                return null;
            }

            applyFlags(softKeyboard, attrs);
            applyMargins(softKeyboard, attrs);

            float currentX = 0.0f;
            float currentY = 0.0f;

            for (int r = 0; r < rows.length(); r++) {
                ObjectNode row = rows.optJSONObject(r);
                if (row == null) {
                    throw new IllegalStateException("keyboard-row-invalid:" + r);
                }
                ArrayNode keys = row.optJSONArray(KEY_KEYS);
                if (keys == null) {
                    throw new IllegalStateException("keyboard-row-keys-unavailable:" + r);
                }

                int rowId = row.optInt(KEY_ROW_ID, -1);
                currentX = optFloat(row, KEY_START_POS_X, 0.0f);
                if (row.has(KEY_START_POS_Y)) {
                    currentY = optFloat(row, KEY_START_POS_Y, currentY);
                }

                oem.invoke("keyboard-begin-row", softKeyboard, rowId, currentY);
                AgentDiagnostics.debug(
                        agentId,
                        "keyboard.row",
                        "started",
                        "row_index",
                        r,
                        "row_id",
                        rowId,
                        "key_count",
                        keys.length());

                for (int k = 0; k < keys.length(); k++) {
                    ObjectNode keyJson = keys.optJSONObject(k);
                    if (keyJson == null) {
                        throw new IllegalStateException(
                                "keyboard-key-definition-invalid:" + r + ":" + k);
                    }
                    currentX =
                            processKey(
                                    softKeyboard,
                                    skbTemplate,
                                    context,
                                    attrs,
                                    keyJson,
                                    currentX,
                                    currentY,
                                    width,
                                    height);
                }

                currentY += optFloat(attrs, KEY_HEIGHT, 0.0f);
            }

            reconcileToggleStates(softKeyboard);
            oem.invoke("keyboard-set-core-size", softKeyboard, width, height);
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard.build",
                    "completed",
                    "xml_id",
                    xmlId,
                    "row_count",
                    rows.length());
            return softKeyboard;
        } catch (Throwable t) {
            reportFailure("keyboard.build", t, "xml_id", xmlId);
            return null;
        }
    }

    /** Resolve the {@code SkbTemplate} via {@code SkbPool.getSkbTemplate(resId, context)}. */
    private Object loadSkbTemplate(ObjectNode attrs, Context context) {
        String skbTemplateRef = attrs.optString(KEY_SKB_TEMPLATE, "");
        int resId = resolveResId(skbTemplateRef, context);
        Object template = oem.invoke("pool-get-template", skbPoolInstance, resId, context);
        if (template == null) {
            reportFailure(
                    "keyboard-template.load",
                    "template-unavailable",
                    "SkbPool.getSkbTemplate returned null",
                    "resource",
                    skbTemplateRef,
                    "resource_id",
                    resId);
        } else {
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard-template.load",
                    "completed",
                    "resource",
                    skbTemplateRef,
                    "resource_id",
                    resId);
        }
        return template;
    }

    /** {@code SoftKeyboard.$new(xmlId, skbTemplate, width, height)}. */
    private Object createSoftKeyboard(int xmlId, Object skbTemplate, int width, int height) {
        return instanceFactory.create(
                "soft-keyboard-constructor",
                Integer.valueOf(xmlId),
                skbTemplate,
                Integer.valueOf(width),
                Integer.valueOf(height));
    }

    private void applyFlags(Object softKeyboard, ObjectNode attrs) {
        boolean cacheFlag = optBool(attrs, KEY_SKB_CACHE_FLAG, true);
        boolean stickyFlag = optBool(attrs, KEY_SKB_STICKY_FLAG, true);
        boolean qwerty = optBool(attrs, KEY_QWERTY, false);
        boolean qwertyUppercase = optBool(attrs, KEY_QWERTY_UPPERCASE, false);
        oem.invoke(
                "keyboard-set-flags", softKeyboard, cacheFlag, stickyFlag, qwerty, qwertyUppercase);
    }

    private void applyMargins(Object softKeyboard, ObjectNode attrs) {
        float xMargin = optFloat(attrs, KEY_KEY_XMARGIN, 0.0f);
        float yMargin = optFloat(attrs, KEY_KEY_YMARGIN, 0.0f);
        oem.invoke(
                "keyboard-set-key-margins",
                softKeyboard,
                Float.valueOf(xMargin),
                Float.valueOf(yMargin));
    }

    /**
     * Process one key: build the SoftKey/Toggle, set attributes/type/dimensions, add it.
     * Returns the new X cursor, or a negative value to signal "skip this key".
     */
    private float processKey(
            Object softKeyboard,
            Object skbTemplate,
            Context context,
            ObjectNode attrs,
            ObjectNode keyJson,
            float currentX,
            float currentY,
            int width,
            int height) {
        int keyCode = keyJson.optInt(KEY_CODE, 0);
        Object softKey;

        if (keyJson.has(KEY_ID)) {
            // 1. Special key resolved from the SkbTemplate by id.
            Object idValue = keyJson.opt(KEY_ID);
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard-key.create",
                    "default-key-requested",
                    "key_id",
                    idValue,
                    "key_code",
                    keyCode);
            softKey = oem.invoke("template-get-default-key", skbTemplate, idValue);
            if (softKey == null) {
                AgentDiagnostics.debug(
                        agentId,
                        "keyboard-key.create",
                        "default-key-unavailable",
                        "key_id",
                        idValue,
                        "key_code",
                        keyCode);
                throw new IllegalStateException("keyboard-default-key-unavailable:" + keyCode);
            }
        } else if (keyJson.has(KEY_TOGGLE_STATES)) {
            // 2. Toggle key (Shift / language switch).
            AgentDiagnostics.debug(
                    agentId, "keyboard-key.create", "toggle-key-requested", "key_code", keyCode);
            softKey = instanceFactory.create("soft-key-toggle-constructor");
            if (softKey == null) {
                reportFailure(
                        "keyboard-key.create",
                        "toggle-key-unavailable",
                        "contract constructor returned null",
                        "key_code",
                        keyCode);
                throw new IllegalStateException("keyboard-toggle-key-unavailable:" + keyCode);
            }
            buildToggleStates(softKey, skbTemplate, context, attrs, keyJson, keyCode);
        } else {
            // 3. Regular key.
            AgentDiagnostics.debug(
                    agentId, "keyboard-key.create", "regular-key-requested", "key_code", keyCode);
            softKey = instanceFactory.create("soft-key-constructor");
            if (softKey == null) {
                reportFailure(
                        "keyboard-key.create",
                        "regular-key-unavailable",
                        "contract constructor returned null",
                        "key_code",
                        keyCode);
                throw new IllegalStateException("keyboard-regular-key-unavailable:" + keyCode);
            }
        }

        // Preserve the OEM distinction between an absent label and an empty label.
        String label = keyJson.has(KEY_LABEL) ? keyJson.optString(KEY_LABEL) : null;
        boolean repeat = optBool(keyJson, KEY_REPEAT, optBool(attrs, KEY_REPEAT, false));
        boolean balloon = optBool(keyJson, KEY_BALLOON, optBool(attrs, KEY_BALLOON, true));
        oem.invoke("key-set-attribute", softKey, keyCode, label, repeat, balloon);

        if (keyJson.has(KEY_POPUP_SKB)) {
            int popupSkbId = resolveResId(keyJson.optString(KEY_POPUP_SKB), context);
            oem.invoke("key-set-popup-id", softKey, popupSkbId);
        }

        // Key type + icons.
        int keyTypeId = optInt(keyJson, KEY_KEY_TYPE, optInt(attrs, KEY_KEY_TYPE, 0));
        Object keyType = oem.invoke("template-get-key-type", skbTemplate, keyTypeId);
        Object keyIcon = resolveKeyIcon(context, skbTemplate, keyJson, keyCode);
        Object keyIconPopup = resolveKeyIconPopup(context, skbTemplate, keyJson, keyCode);
        oem.invoke("key-set-type", softKey, keyType, keyIcon, keyIconPopup);

        // Dimensions + minimum-size validation.
        float[] geometry = keyGeometry(attrs, keyJson, currentX, currentY);
        float keyStartX = geometry[0];
        float keyPositionX = geometry[2];
        float keyPositionY = geometry[3];
        float keyWidth = keyPositionX - keyStartX;
        float keyHeight = keyPositionY - currentY;
        float xMargin = optFloat(attrs, KEY_KEY_XMARGIN, 0.0f);
        float yMargin = optFloat(attrs, KEY_KEY_YMARGIN, 0.0f);
        if (keyWidth < xMargin * 2.0 || keyHeight < yMargin * 2.0) {
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard-key.create",
                    "dimensions-too-small",
                    "key_label",
                    label != null ? label : "unknown",
                    "key_code",
                    keyCode,
                    "width",
                    keyWidth,
                    "height",
                    keyHeight);
            throw new IllegalStateException("keyboard-key-dimensions-invalid:" + keyCode);
        }

        oem.invoke(
                "key-set-dimensions",
                softKey,
                Float.valueOf(keyStartX),
                Float.valueOf(currentY),
                Float.valueOf(keyPositionX),
                Float.valueOf(keyPositionY));
        oem.invoke("key-set-core-size", softKey, Integer.valueOf(width), Integer.valueOf(height));
        oem.invoke("key-change-case", softKey, false);

        Object added = oem.invoke("keyboard-add-key", softKeyboard, softKey);
        if (!Boolean.TRUE.equals(added)) {
            reportFailure(
                    "keyboard-key.add",
                    "key-add-rejected",
                    "SoftKeyboard.addSoftKey did not return true",
                    "key_label",
                    label != null ? label : "unknown",
                    "key_code",
                    keyCode);
            throw new IllegalStateException("keyboard-key-add-rejected:" + keyCode);
        } else {
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard-key.add",
                    "completed",
                    "key_label",
                    label != null ? label : "unknown",
                    "key_code",
                    keyCode);
        }
        return keyPositionX;
    }

    static float[] keyGeometry(
            ObjectNode attrs, ObjectNode keyJson, float currentX, float currentY) {
        float keyStartX =
                keyJson.has(KEY_START_POS_X)
                        ? optFloat(keyJson, KEY_START_POS_X, Float.NaN)
                        : currentX;
        float keyWidth = optFloat(keyJson, KEY_WIDTH, optFloat(attrs, KEY_WIDTH, Float.NaN));
        float keyHeight = optFloat(keyJson, KEY_HEIGHT, optFloat(attrs, KEY_HEIGHT, Float.NaN));
        float keyEndX = keyStartX + keyWidth;
        float keyEndY = currentY + keyHeight;
        if (!Float.isFinite(keyStartX)
                || !Float.isFinite(currentY)
                || !Float.isFinite(keyWidth)
                || !Float.isFinite(keyHeight)
                || keyStartX < 0.0f
                || keyStartX < currentX
                || currentY < 0.0f
                || keyWidth <= 0.0f
                || keyHeight <= 0.0f
                || keyEndX > 1.0f
                || keyEndY > 1.0f) {
            throw new IllegalStateException("keyboard-key-geometry-invalid");
        }
        return new float[] {keyStartX, currentY, keyEndX, keyEndY};
    }

    /** Build the linked list of ToggleState objects on a SoftKeyToggle. */
    private void buildToggleStates(
            Object softKey,
            Object skbTemplate,
            Context context,
            ObjectNode attrs,
            ObjectNode keyJson,
            int keyCode) {
        ArrayNode states = keyJson.optJSONArray(KEY_TOGGLE_STATES);
        if (states == null) {
            AgentDiagnostics.debug(
                    agentId, "keyboard-toggle.build", "states-unavailable", "key_code", keyCode);
            return;
        }
        Object prevState = null;
        Object firstState = null;

        boolean isWhiteTheme = isWhiteTheme();

        for (int i = 0; i < states.length(); i++) {
            ObjectNode stateJson = states.optJSONObject(i);
            if (stateJson == null) {
                AgentDiagnostics.debug(
                        agentId,
                        "keyboard-toggle.state",
                        "definition-invalid",
                        "key_code",
                        keyCode,
                        "state_index",
                        i);
                throw new IllegalStateException(
                        "keyboard-toggle-state-invalid:" + keyCode + ":" + i);
            }
            Object state = oem.invoke("toggle-create-state", softKey);
            if (state == null) {
                AgentDiagnostics.debug(
                        agentId,
                        "keyboard-toggle.state",
                        "instance-unavailable",
                        "key_code",
                        keyCode,
                        "state_index",
                        i);
                throw new IllegalStateException(
                        "keyboard-toggle-state-unavailable:" + keyCode + ":" + i);
            }

            int stateId = stateJson.optInt(KEY_STATE_ID, 0);
            oem.invoke("toggle-state-set-id", state, stateId);
            int stateKeyCode = stateJson.optInt(KEY_CODE, 0);
            oem.set("toggle-state-key-code", state, stateKeyCode);
            // Preserve the OEM distinction between an absent label and an empty label.
            String stateLabel = stateJson.has(KEY_LABEL) ? stateJson.optString(KEY_LABEL) : null;
            oem.set("toggle-state-key-label", state, stateLabel);

            Object stateIcon = resolveToggleStateIcon(context, keyCode, stateId, isWhiteTheme);
            boolean whiteShiftIcon =
                    stateIcon != null
                            && isWhiteTheme
                            && keyCode == KeyboardConstants.KEY_CODE_SHIFT;
            if (stateIcon != null) {
                oem.set("toggle-state-key-icon", state, stateIcon);
                if (whiteShiftIcon) {
                    oem.set("toggle-state-key-icon-popup", state, stateIcon);
                }
            } else if (stateJson.has(KEY_ICON)) {
                int iconId = resolveResId(stateJson.optString(KEY_ICON), context);
                if (iconId != 0) {
                    oem.set("toggle-state-key-icon", state, getDrawable(context, iconId));
                }
            }
            if (!whiteShiftIcon && stateJson.has(KEY_ICON_POPUP)) {
                int iconPopupId = resolveResId(stateJson.optString(KEY_ICON_POPUP), context);
                if (iconPopupId != 0) {
                    oem.set(
                            "toggle-state-key-icon-popup",
                            state,
                            getDrawable(context, iconPopupId));
                }
            }
            if (stateJson.has(KEY_KEY_TYPE)) {
                Object stateKeyType =
                        oem.invoke(
                                "template-get-key-type",
                                skbTemplate,
                                stateJson.optInt(KEY_KEY_TYPE));
                oem.set("toggle-state-key-type", state, stateKeyType);
            }
            boolean stateRepeat = optBool(stateJson, KEY_REPEAT, optBool(attrs, KEY_REPEAT, false));
            boolean stateBalloon =
                    optBool(stateJson, KEY_BALLOON, optBool(attrs, KEY_BALLOON, true));
            oem.invoke("toggle-state-set-flags", state, stateRepeat, stateBalloon);

            if (prevState != null) {
                oem.set("toggle-state-next", prevState, state);
            } else {
                firstState = state;
            }
            prevState = state;
        }
        if (firstState != null) {
            oem.invoke("toggle-set-states", softKey, firstState);
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard-toggle.build",
                    "completed",
                    "key_code",
                    keyCode,
                    "state_count",
                    states.length());
        } else {
            AgentDiagnostics.debug(
                    agentId, "keyboard-toggle.build", "no-states-created", "key_code", keyCode);
        }
    }

    /** Resolve the theme-aware icon for a language-switch / shift toggle state. */
    private Object resolveToggleStateIcon(
            Context context, int keyCode, int stateId, boolean isWhiteTheme) {
        boolean lowerUpperOrTemp =
                stateId == KeyboardConstants.TOGGLE_STATE_LOWER
                        || stateId == KeyboardConstants.TOGGLE_STATE_UPPER
                        || stateId == KeyboardConstants.TOGGLE_STATE_TEMP_UPPER;
        if (isWhiteTheme) {
            if (keyCode == KeyboardConstants.KEY_CODE_SHIFT) {
                // Shift key, white-theme icons.
                String name = null;
                if (stateId == KeyboardConstants.TOGGLE_STATE_LOWER) {
                    name = KeyboardConstants.R_DRAWABLE_SHIFT_LOWER_WHITE;
                } else if (stateId == KeyboardConstants.TOGGLE_STATE_UPPER) {
                    name = KeyboardConstants.R_DRAWABLE_SHIFT_UPPER_WHITE;
                } else if (stateId == KeyboardConstants.TOGGLE_STATE_TEMP_UPPER) {
                    name = KeyboardConstants.R_DRAWABLE_SHIFT_TEMP_WHITE;
                }
                if (name != null) {
                    return getDrawableByName(context, name);
                }
            } else if (keyCode == KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH && lowerUpperOrTemp) {
                if (icons != null
                        && icons.containsKey(KeyboardConstants.RU_INPUT_METHOD_WHITE_NAME)) {
                    return icons.get(KeyboardConstants.RU_INPUT_METHOD_WHITE_NAME);
                }
                return getDrawableByName(context, KeyboardConstants.EN_INPUT_METHOD_WHITE_NAME);
            }
        } else {
            // Dark theme: only the language-switch RU icon is overridden.
            if (keyCode == KeyboardConstants.KEY_CODE_LANGUAGE_SWITCH && lowerUpperOrTemp) {
                if (icons != null && icons.containsKey(KeyboardConstants.RU_INPUT_METHOD_NAME)) {
                    return icons.get(KeyboardConstants.RU_INPUT_METHOD_NAME);
                }
            }
        }
        return null;
    }

    /** Resolve the primary icon for a regular key (hide-kb / declared / SkbTemplate default). */
    private Object resolveKeyIcon(
            Context context, Object skbTemplate, ObjectNode keyJson, int keyCode) {
        Object keyIcon = null;
        if (keyCode == KeyboardConstants.KEY_CODE_HIDE_KEYBOARD && isWhiteTheme()) {
            keyIcon = getDrawableByName(context, KeyboardConstants.R_DRAWABLE_HIDE_KB_WHITE);
        }
        if (keyIcon == null && keyJson.has(KEY_ICON)) {
            int iconId = resolveResId(keyJson.optString(KEY_ICON), context);
            if (iconId != 0) keyIcon = getDrawable(context, iconId);
        }
        if (keyIcon == null) {
            keyIcon = oem.invoke("template-get-default-key-icon", skbTemplate, keyCode);
        }
        return keyIcon;
    }

    private Object resolveKeyIconPopup(
            Context context, Object skbTemplate, ObjectNode keyJson, int keyCode) {
        if (keyJson.has(KEY_ICON_POPUP)) {
            int iconPopupId = resolveResId(keyJson.optString(KEY_ICON_POPUP), context);
            if (iconPopupId != 0) {
                Object popup = getDrawable(context, iconPopupId);
                if (popup != null) return popup;
            }
        }
        return oem.invoke("template-get-default-key-icon-popup", skbTemplate, keyCode);
    }

    /** {@code disableToggleState(getTooggleStateForCnCand(), false); enableToggleStates(...)}. */
    private void reconcileToggleStates(Object softKeyboard) {
        if (inputModeSwitcherInstance == null) {
            AgentDiagnostics.debug(agentId, "keyboard-toggle.reconcile", "switcher-unavailable");
            return;
        }
        Object cnCand = oem.invoke("switcher-cn-candidate-state", inputModeSwitcherInstance);
        Object toggleStates = oem.invoke("switcher-get-toggle-states", inputModeSwitcherInstance);
        if (cnCand != null) {
            oem.invoke("keyboard-disable-toggle", softKeyboard, cnCand, false);
        }
        if (toggleStates != null) {
            oem.invoke("keyboard-enable-toggle", softKeyboard, toggleStates);
        }
        AgentDiagnostics.debug(
                agentId,
                "keyboard-toggle.reconcile",
                "completed",
                "cn_candidate_available",
                cnCand != null,
                "toggle_states_available",
                toggleStates != null);
    }

    // --- helpers ---

    /** True iff the current theme title equals {@link #whiteThemeTitle}. */
    private boolean isWhiteTheme() {
        try {
            if (whiteThemeTitle == null || themeManagerInstance == null) {
                AgentDiagnostics.debug(
                        agentId,
                        "keyboard-theme.resolve",
                        "reference-unavailable",
                        "white_title_available",
                        whiteThemeTitle != null,
                        "theme_manager_available",
                        themeManagerInstance != null);
                return false;
            }
            Object currentTitle = oem.invoke("theme-current-title", themeManagerInstance);
            boolean white = whiteThemeTitle.equals(currentTitle);
            AgentDiagnostics.debug(
                    agentId, "keyboard-theme.resolve", white ? "white" : "non-white");
            return white;
        } catch (Throwable t) {
            reportFailure("keyboard-theme.resolve", t);
            return false;
        }
    }

    /**
     * Resolve an Android resource reference ({@code "@type/name"}) to a resource id, or return
     * the value unchanged if it is already numeric.
     */
    private int resolveResId(String resRef, Context context) {
        if (resRef == null || resRef.isEmpty() || !resRef.startsWith("@")) {
            return parseIntOrZero(resRef);
        }
        try {
            int slash = resRef.indexOf('/');
            if (slash <= 0) return 0;
            String type = resRef.substring(1, slash);
            String name = resRef.substring(slash + 1);
            return context.getResources().getIdentifier(name, type, context.getPackageName());
        } catch (Throwable t) {
            reportFailure("resource.resolve", t, "resource", resRef);
            return 0;
        }
    }

    private Object getDrawable(Context context, int resId) {
        if (resId == 0) return null;
        try {
            return context.getDrawable(resId);
        } catch (Throwable t) {
            reportFailure("drawable.load", t, "resource_id", resId);
            return null;
        }
    }

    /** Resolve a drawable through the active QGIME package, type, and stable resource name. */
    private Object getDrawableByName(Context context, String name) {
        if (namedDrawableResolver != null && name != null) {
            return namedDrawableResolver.resolve(name);
        }
        if (name == null) return null;
        int resId = KeyboardResources.optional(context, "drawable", name);
        if (resId == 0) return null;
        return getDrawable(context, resId);
    }

    private static int parseIntOrZero(String s) {
        if (s == null) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double optDouble(ObjectNode obj, String key, double fallback) {
        if (obj == null || !obj.has(key)) return fallback;
        try {
            Object v = obj.get(key);
            if (v instanceof Number) return ((Number) v).doubleValue();
            return Double.parseDouble(String.valueOf(v));
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static float optFloat(ObjectNode obj, String key, float fallback) {
        return (float) optDouble(obj, key, fallback);
    }

    private static int optInt(ObjectNode obj, String key, int fallback) {
        if (obj == null || !obj.has(key)) return fallback;
        try {
            Object v = obj.get(key);
            if (v instanceof Number) return ((Number) v).intValue();
            return Integer.parseInt(String.valueOf(v));
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static boolean optBool(ObjectNode obj, String key, boolean fallback) {
        if (obj == null || !obj.has(key)) return fallback;
        try {
            Object v = obj.get(key);
            if (v instanceof Boolean) return (Boolean) v;
            return Boolean.parseBoolean(String.valueOf(v));
        } catch (Throwable t) {
            return fallback;
        }
    }

    private void reportFailure(String event, Throwable failure, Object... fields) {
        Object[] diagnostics = new Object[fields.length + 6];
        System.arraycopy(fields, 0, diagnostics, 0, fields.length);
        int offset = fields.length;
        diagnostics[offset] = "error_type";
        diagnostics[offset + 1] = AgentDiagnostics.failureClass(failure);
        diagnostics[offset + 2] = "error_message";
        diagnostics[offset + 3] = AgentDiagnostics.failureMessage(failure);
        diagnostics[offset + 4] = "stack";
        diagnostics[offset + 5] = AgentDiagnostics.failureStack(failure);
        AgentDiagnostics.error(agentId, event, "failed", diagnostics);
    }

    private void reportFailure(
            String event, String errorType, String errorMessage, Object... fields) {
        Object[] diagnostics = new Object[fields.length + 6];
        System.arraycopy(fields, 0, diagnostics, 0, fields.length);
        int offset = fields.length;
        diagnostics[offset] = "error_type";
        diagnostics[offset + 1] = errorType;
        diagnostics[offset + 2] = "error_message";
        diagnostics[offset + 3] = errorMessage;
        diagnostics[offset + 4] = "stack";
        diagnostics[offset + 5] = "no-frames";
        AgentDiagnostics.error(agentId, event, "failed", diagnostics);
    }
}
