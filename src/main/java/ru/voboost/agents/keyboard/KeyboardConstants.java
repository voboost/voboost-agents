package ru.voboost.agents.keyboard;

import ru.voboost.agents.*;

/**
 * Literal constants shared by the keyboard agents. Pure values have no Android
 * or reflection dependency, so this class is unit-testable on a plain JVM.
 *
 * <h2>Key-code ranges</h2>
 * English QWERTY letter keys occupy Android keycodes 29..54. The Russian
 * JCUKEN letters synthesized by the template use a private-use band
 * 10001..10007 (a few rows only; the lower/upper rows reuse 29..54 with
 * relabeled glyphs).
 */
public final class KeyboardConstants {
    private KeyboardConstants() {}

    // --- Key-code boundaries for letter keys ---
    /** Inclusive lower bound of the Android English-letter keycode band (A). */
    public static final int KEY_CODE_MIN_LETTER = 29;

    /** Inclusive upper bound of the Android English-letter keycode band (Z). */
    public static final int KEY_CODE_MAX_LETTER = 54;

    /** Inclusive lower bound of the private-use Russian keycode band. */
    public static final int KEY_CODE_MIN_RUSSIAN = 10001;

    /** Inclusive upper bound of the private-use Russian keycode band. */
    public static final int KEY_CODE_MAX_RUSSIAN = 10007;

    // --- Special key codes (negative = synthesized by the IME) ---
    /** Language-switch toggle key (the globe key). */
    public static final int KEY_CODE_LANGUAGE_SWITCH = -2;

    /** Shift key. */
    public static final int KEY_CODE_SHIFT = -1;

    /** Symbol-layout switch key. */
    public static final int KEY_CODE_SYMBOL_SWITCH = -3;

    /** Voice-input key (disabled by the agents). */
    public static final int KEY_CODE_VOICE_INPUT = -10;

    /** Hide-keyboard key. */
    public static final int KEY_CODE_HIDE_KEYBOARD = -7;

    /** Android Enter keycode (66). */
    public static final int KEY_CODE_ENTER = 66;

    // --- ToggleState state ids for the Shift / language key ---
    /** Lowercase state. */
    public static final int TOGGLE_STATE_LOWER = 2;

    /** Uppercase (caps lock) state. */
    public static final int TOGGLE_STATE_UPPER = 3;

    /** Temporary uppercase (one capital, then revert). */
    public static final int TOGGLE_STATE_TEMP_UPPER = 16;

    /** Cache id stamped on the synthesized Russian keyboard (SkbPool lookup). */
    public static final int KEYBOARD_CACHE_ID = 999999;

    // --- Icon configuration names (keys inside keyboard-*-config.json) ---
    /** Dark-theme English input-method icon. */
    public static final String EN_INPUT_METHOD_NAME = "english_input_method";

    /** White-theme English input-method icon. */
    public static final String EN_INPUT_METHOD_WHITE_NAME = "english_input_method_white";

    /** Dark-theme Russian input-method icon. */
    public static final String RU_INPUT_METHOD_NAME = "russian_input_method";

    /** White-theme Russian input-method icon. */
    public static final String RU_INPUT_METHOD_WHITE_NAME = "russian_input_method_white";

    // --- Static field names on InputModeSwitcher (English mode constants) ---
    public static final String MODE_SKB_ENGLISH_LOWER = "MODE_SKB_ENGLISH_LOWER";
    public static final String MODE_SKB_ENGLISH_UPPER = "MODE_SKB_ENGLISH_UPPER";
    public static final String MODE_SKB_ENGLISH_FIRST = "MODE_SKB_ENGLISH_FIRST";
    public static final String MODE_HKB_ENGLISH = "MODE_HKB_ENGLISH";
    public static final String MODE_SKB_SYMBOL1_EN = "MODE_SKB_SYMBOL1_EN";
    public static final String MODE_SKB_SYMBOL2_EN = "MODE_SKB_SYMBOL2_EN";

    // --- Language-neutral numeric / phone modes (must never be coerced) ---
    public static final String MODE_SKB_NUM = "MODE_SKB_NUM";
    public static final String MODE_SKB_NUMBER = "MODE_SKB_NUMBER";
    public static final String MODE_SKB_PHONE_NUM = "MODE_SKB_PHONE_NUM";
    public static final String MODE_SKB_PHONE_SYM = "MODE_SKB_PHONE_SYM";

    // --- Chinese text / symbol / handwriting modes (coerced to English) ---
    public static final String MODE_HKB_CHINESE = "MODE_HKB_CHINESE";
    public static final String MODE_SKB_CHINESE = "MODE_SKB_CHINESE";
    public static final String MODE_SKB_HANDWRITE = "MODE_SKB_HANDWRITE";
    public static final String MODE_SKB_SYMBOL1_CN = "MODE_SKB_SYMBOL1_CN";
    public static final String MODE_SKB_SYMBOL2_CN = "MODE_SKB_SYMBOL2_CN";
    public static final String MODE_SKB_SYMBOL1_HW = "MODE_SKB_SYMBOL1_HW";
    public static final String MODE_SKB_SYMBOL2_HW = "MODE_SKB_SYMBOL2_HW";

    // --- Static field names on ThemeManager / R-tables ---
    /** {@code ThemeManager.DEFAULT_THEME_TITLE2} — the white-theme constant. */
    public static final String DEFAULT_WHITE_THEME_FIELD = "DEFAULT_THEME_TITLE2";

    /** {@code R$drawable.ime_en} — fallback English input icon. */
    public static final String R_DRAWABLE_IME_EN = "ime_en";

    /** {@code R$drawable.ime_pinyin} — repurposed as the Russian input icon. */
    public static final String R_DRAWABLE_IME_PINYIN = "ime_pinyin";

    /** {@code R$xml.skb_qwerty} — full QWERTY layout resource id. */
    public static final String R_XML_SKB_QWERTY = "skb_qwerty";

    // --- White-theme Shift icons (R$drawable names, white theme only) ---
    public static final String R_DRAWABLE_SHIFT_LOWER_WHITE = "shift_lower_c53_white";
    public static final String R_DRAWABLE_SHIFT_UPPER_WHITE = "shift_uppercase_c53_white";
    public static final String R_DRAWABLE_SHIFT_TEMP_WHITE = "shift_uppercase_c53_temp_white";
    public static final String R_DRAWABLE_HIDE_KB_WHITE = "hide_keyboard_white";

    // --- Layout identifiers ---
    /** English (QWERTY) active layout. */
    public static final String LAYOUT_EN = "en";

    /** Russian (JCUKEN) active layout. */
    public static final String LAYOUT_RU = "ru";

    /**
     * True iff the keycode falls in the private-use Russian band.
     *
     * @param keyCode the keycode to test.
     * @return true iff {@code KEY_CODE_MIN_RUSSIAN <= keyCode <= KEY_CODE_MAX_RUSSIAN}.
     */
    public static boolean isRussianKeyCode(int keyCode) {
        return keyCode >= KEY_CODE_MIN_RUSSIAN && keyCode <= KEY_CODE_MAX_RUSSIAN;
    }

    /**
     * True iff the keycode is a letter key (English or Russian band). Used to
     * decide whether {@code changeCase} / JCUKEN mapping should apply.
     *
     * @param keyCode the keycode to test.
     */
    public static boolean isLetterKeyCode(int keyCode) {
        if (keyCode < KEY_CODE_MIN_LETTER) return false;
        if (keyCode <= KEY_CODE_MAX_LETTER) return true;
        if (keyCode < KEY_CODE_MIN_RUSSIAN) return false;
        return keyCode <= KEY_CODE_MAX_RUSSIAN;
    }
}
