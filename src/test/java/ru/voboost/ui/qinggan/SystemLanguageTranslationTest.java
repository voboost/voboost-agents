package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Locale;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.SystemLanguage;

class SystemLanguageTranslationTest {
    private static final String HASH = new String(new char[64]).replace('\0', 'a');

    @Test
    void russianRequiresAnActiveAdmittedProviderAndOtherLanguagesStayNative() throws Exception {
        assertEquals("en", SystemLanguage.resolve(new Locale("ru", "RU")));
        try (AutoCloseable owner =
                SystemLanguage.registerAvailability(
                        HASH,
                        new SystemLanguage.Availability() {
                            @Override
                            public boolean supports(String language) {
                                return "ru".equals(language);
                            }
                        })) {
            assertEquals("ru", SystemLanguage.resolve(new Locale("ru", "RU")));
            assertEquals("en", SystemLanguage.resolve(Locale.ENGLISH));
            assertEquals("zh", SystemLanguage.resolve(Locale.SIMPLIFIED_CHINESE));
            assertEquals("en", SystemLanguage.resolve(Locale.GERMAN));
        }
        assertEquals("en", SystemLanguage.resolve(new Locale("ru", "RU")));
    }

    @Test
    void staleCloseDoesNotWithdrawTheSameProviderNewLease() throws Exception {
        SystemLanguage.Availability provider =
                new SystemLanguage.Availability() {
                    @Override
                    public boolean supports(String language) {
                        return "ru".equals(language);
                    }
                };
        AutoCloseable first = SystemLanguage.registerAvailability(HASH, provider);
        first.close();
        try (AutoCloseable second = SystemLanguage.registerAvailability(HASH, provider)) {
            first.close();
            assertEquals("ru", SystemLanguage.resolve(new Locale("ru", "RU")));
        }
    }
}
