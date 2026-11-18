package ru.voboost.agents.i18n;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Locale;

import org.junit.jupiter.api.Test;

class I18nSettingsLocaleTestUnit {
    @Test
    void selectedNativeLanguagesRemainNativeForEveryActivationCombination() {
        for (boolean russian : new boolean[] {false, true}) {
            for (boolean english : new boolean[] {false, true}) {
                assertNull(I18nSettingsLocale.requested(Locale.ENGLISH, russian, english));
                assertNull(
                        I18nSettingsLocale.requested(Locale.SIMPLIFIED_CHINESE, russian, english));
            }
        }
    }

    @Test
    void admittedRussianKeepsSelectedRegionalLocaleAndEnglishFallbackWithBothEnabled() {
        Locale selected = new Locale("ru", "RU");
        for (boolean english : new boolean[] {false, true}) {
            Locale[] result = I18nSettingsLocale.requested(selected, true, english);
            assertArrayEquals(new Locale[] {selected, Locale.ENGLISH}, result);
        }
    }

    @Test
    void unsupportedExplicitEntryUsesEnglishOnlyWhileACapabilityIsActive() {
        Locale unsupported = new Locale("zz", "ZZ");
        assertNull(I18nSettingsLocale.requested(unsupported, false, false));
        for (boolean russian : new boolean[] {false, true}) {
            for (boolean english : new boolean[] {false, true}) {
                if (!russian && !english) continue;
                Locale[] result = I18nSettingsLocale.requested(unsupported, russian, english);
                assertArrayEquals(new Locale[] {Locale.ENGLISH}, result);
            }
        }
        assertNull(I18nSettingsLocale.requested(null, true, true));
    }
}
