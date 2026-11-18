package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;

/**
 * Unit tests for {@link KeyboardModeUtils}'s pure decision logic. The Android
 * parts ({@link KeyboardModeUtils#resetCachedSkb})
 * touch OEM classes reflectively and are exercised on-device; {@link
 * KeyboardModeUtils#isEnglishMode} is pure and unit-testable on a plain JVM.
 */
class KeyboardModeUtilsTest {

    private static final Object[] ENGLISH_MODES = {
        Integer.valueOf(1), // lower
        Integer.valueOf(2), // upper
        Integer.valueOf(3), // first
        Integer.valueOf(4), // hkb
        Integer.valueOf(5), // symbol1
        Integer.valueOf(6), // symbol2
    };
    private static final Object[] LANGUAGE_NEUTRAL_MODES = {
        Integer.valueOf(393216),
        Integer.valueOf(655360),
        Integer.valueOf(327680),
        Integer.valueOf(2424832)
    };
    private static final Object[] CHINESE_LANGUAGE_MODES = {
        Integer.valueOf(16777216),
        Integer.valueOf(16842752),
        Integer.valueOf(17235968),
        Integer.valueOf(16908288),
        Integer.valueOf(16973824),
        Integer.valueOf(50462720),
        Integer.valueOf(50528256)
    };

    @Test
    void recognizesEachEnglishMode() {
        for (Object mode : ENGLISH_MODES) {
            assertTrue(
                    KeyboardModeUtils.isEnglishMode(mode, ENGLISH_MODES),
                    "English mode should be recognized: " + mode);
        }
    }

    @Test
    void rejectsNonEnglishMode() {
        // Modes outside the six English constants (e.g. a Chinese/pinyin mode
        // such as 100) must be rejected so saveInputMode coerces them back.
        assertFalse(KeyboardModeUtils.isEnglishMode(Integer.valueOf(100), ENGLISH_MODES));
        assertFalse(KeyboardModeUtils.isEnglishMode(Integer.valueOf(0), ENGLISH_MODES));
        assertFalse(KeyboardModeUtils.isEnglishMode(Integer.valueOf(-1), ENGLISH_MODES));
    }

    @Test
    void rejectsNullMode() {
        assertFalse(KeyboardModeUtils.isEnglishMode(null, ENGLISH_MODES));
    }

    @Test
    void rejectsNullModesArray() {
        assertFalse(KeyboardModeUtils.isEnglishMode(Integer.valueOf(1), null));
    }

    @Test
    void rejectsEmptyModesArray() {
        assertFalse(KeyboardModeUtils.isEnglishMode(Integer.valueOf(1), new Object[0]));
    }

    @Test
    void rejectsNonIntegerMode() {
        // A non-Integer mode (defensive) is never English.
        assertFalse(KeyboardModeUtils.isEnglishMode("1", ENGLISH_MODES));
        assertFalse(KeyboardModeUtils.isEnglishMode(Integer.valueOf(1), new Object[] {"1"}));
    }

    @Test
    void requiresAllSixResolvedEnglishModeConstants() {
        assertTrue(KeyboardModeUtils.hasCompleteEnglishModes(ENGLISH_MODES));
        assertFalse(KeyboardModeUtils.hasCompleteEnglishModes(null));
        assertFalse(KeyboardModeUtils.hasCompleteEnglishModes(new Object[0]));
        assertFalse(KeyboardModeUtils.hasCompleteEnglishModes(new Object[] {1, 2, 3, null, 5, 6}));
        assertFalse(KeyboardModeUtils.hasCompleteEnglishModes(new Object[] {1, 2, 3, "4", 5, 6}));
    }

    @Test
    void recognizesExactLanguageNeutralNumericAndPhoneModes() {
        for (Object mode : LANGUAGE_NEUTRAL_MODES) {
            assertTrue(KeyboardModeUtils.isLanguageNeutralMode(mode, LANGUAGE_NEUTRAL_MODES));
            assertFalse(KeyboardModeUtils.isChineseLanguageMode(mode, CHINESE_LANGUAGE_MODES));
        }
        assertTrue(KeyboardModeUtils.hasCompleteLanguageNeutralModes(LANGUAGE_NEUTRAL_MODES));
        assertFalse(KeyboardModeUtils.hasCompleteLanguageNeutralModes(new Object[] {1, 2, 3}));
    }

    @Test
    void recognizesOnlyExactChineseTextSymbolAndHandwritingModes() {
        for (Object mode : CHINESE_LANGUAGE_MODES) {
            assertTrue(KeyboardModeUtils.isChineseLanguageMode(mode, CHINESE_LANGUAGE_MODES));
            assertFalse(KeyboardModeUtils.isLanguageNeutralMode(mode, LANGUAGE_NEUTRAL_MODES));
        }
        assertFalse(
                KeyboardModeUtils.isChineseLanguageMode(
                        Integer.valueOf(17039360), CHINESE_LANGUAGE_MODES));
        assertTrue(KeyboardModeUtils.hasCompleteChineseLanguageModes(CHINESE_LANGUAGE_MODES));
        assertFalse(
                KeyboardModeUtils.hasCompleteChineseLanguageModes(
                        new Object[] {1, 2, 3, 4, 5, 6, null}));
    }

    @Test
    void resolvedProfileProjectsEveryModeAndValidatesTheExactCacheResetContract() {
        FixturePool.INSTANCE.resets = 0;
        KeyboardOemContract.RussianProfile profile = profile(false, false);

        assertEquals(6, KeyboardModeUtils.resolveEnglishModes(profile).length);
        assertEquals(4, KeyboardModeUtils.resolveLanguageNeutralModes(profile).length);
        assertEquals(7, KeyboardModeUtils.resolveChineseLanguageModes(profile).length);
        KeyboardModeUtils.requireCacheResetContract(profile);
        KeyboardModeUtils.resetCachedSkbRequired(profile, "keyboard-test");
        assertEquals(1, FixturePool.INSTANCE.resets);

        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        KeyboardModeUtils.requireCacheResetContract(profile(true, false));
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        KeyboardModeUtils.requireCacheResetContract(profile(false, true));
                    }
                });
    }

    private static KeyboardOemContract.RussianProfile profile(
            boolean wrongFactory, boolean nullPool) {
        Map<String, Object> handles = new LinkedHashMap<>();
        String[] keys = {
            "mode-english-lower",
            "mode-english-upper",
            "mode-english-first",
            "mode-hkb-english",
            "mode-symbol1-en",
            "mode-symbol2-en",
            "mode-num",
            "mode-number",
            "mode-phone-num",
            "mode-phone-symbol",
            "mode-hkb-chinese",
            "mode-chinese",
            "mode-handwrite",
            "mode-symbol1-cn",
            "mode-symbol2-cn",
            "mode-symbol1-hw",
            "mode-symbol2-hw"
        };
        for (int index = 0; index < keys.length; index++) {
            handles.put(
                    keys[index],
                    AgentKeyboardResolvedProfileHarness.field(FixtureModes.class, "MODE_" + index));
        }
        handles.put(
                "pool-get-instance",
                AgentKeyboardResolvedProfileHarness.method(
                        FixturePool.class,
                        wrongFactory
                                ? "instanceWrong"
                                : nullPool ? "missingInstance" : "getInstance"));
        handles.put(
                "pool-reset-cache",
                AgentKeyboardResolvedProfileHarness.method(FixturePool.class, "resetCachedSkb"));
        return AgentKeyboardResolvedProfileHarness.russian(handles);
    }

    static final class FixtureModes {
        static final int MODE_0 = 0;
        static final int MODE_1 = 1;
        static final int MODE_2 = 2;
        static final int MODE_3 = 3;
        static final int MODE_4 = 4;
        static final int MODE_5 = 5;
        static final int MODE_6 = 6;
        static final int MODE_7 = 7;
        static final int MODE_8 = 8;
        static final int MODE_9 = 9;
        static final int MODE_10 = 10;
        static final int MODE_11 = 11;
        static final int MODE_12 = 12;
        static final int MODE_13 = 13;
        static final int MODE_14 = 14;
        static final int MODE_15 = 15;
        static final int MODE_16 = 16;
    }

    static final class FixturePool {
        static final FixturePool INSTANCE = new FixturePool();
        int resets;

        static FixturePool getInstance() {
            return INSTANCE;
        }

        FixturePool instanceWrong() {
            return INSTANCE;
        }

        static FixturePool missingInstance() {
            return null;
        }

        void resetCachedSkb() {
            resets++;
        }
    }
}
