package ru.voboost.agents.i18n.ru;

/** Uses the authoritative global locale, independently of the OEM two-language projection. */
final class I18nRuLocaleController {
    interface Platform {
        String language() throws Exception;

        void selectEnglish() throws Exception;
    }

    private I18nRuLocaleController() {}

    static boolean leaveRussian(Platform platform) throws Exception {
        if (!"ru".equals(platform.language())) return false;
        platform.selectEnglish();
        if (!"en".equals(platform.language()))
            throw new IllegalStateException("i18n-platform-english-not-observed");
        return true;
    }
}
