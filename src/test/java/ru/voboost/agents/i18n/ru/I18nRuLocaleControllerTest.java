package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class I18nRuLocaleControllerTest {
    @Test
    void englishSelectionUsesActualRussianDespiteOemEnglishProjection() throws Exception {
        Fake platform = new Fake("ru");
        assertTrue(I18nRuLocaleController.leaveRussian(platform));
        assertEquals("en", platform.actual);
        assertEquals(1, platform.updates);
        assertFalse(I18nRuLocaleController.leaveRussian(platform));
        assertEquals(1, platform.updates);
    }

    @Test
    void nativeChineseAndEnglishAreLeftToOriginalListener() throws Exception {
        for (String language : new String[] {"en", "zh"}) {
            Fake platform = new Fake(language);
            assertFalse(I18nRuLocaleController.leaveRussian(platform));
            assertEquals(0, platform.updates);
        }
    }

    @Test
    void failedPersistentConfigurationCannotBeReportedAsEnglish() {
        final Fake platform = new Fake("ru");
        platform.ignoreUpdate = true;
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Exception {
                        I18nRuLocaleController.leaveRussian(platform);
                    }
                });
        assertEquals("ru", platform.actual);
    }

    private static final class Fake implements I18nRuLocaleController.Platform {
        String actual;
        int updates;
        boolean ignoreUpdate;

        Fake(String language) {
            actual = language;
        }

        @Override
        public String language() {
            return actual;
        }

        @Override
        public void selectEnglish() {
            updates++;
            if (!ignoreUpdate) actual = "en";
        }
    }
}
