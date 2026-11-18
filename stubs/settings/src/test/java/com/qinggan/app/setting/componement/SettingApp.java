package com.qinggan.app.setting.componement;
public final class SettingApp {
    private void sendLanguageSignal(String language) {
        new ru.voboost.ui.qinggan.OemLanguageFallbackTest.Owner().signal(language);
    }
}
