package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Locale;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.Lang;
import ru.voboost.ui.UninstallCopy;

class ChineseLanguageTest {
    @Test
    void systemLocaleOwnsLanguageAndRussianNeedsAdmission() {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.SIMPLIFIED_CHINESE);
            assertEquals("zh", Language.resolve());
            java.util.Locale.setDefault(java.util.Locale.ENGLISH);
            assertEquals("en", Language.resolve());
            java.util.Locale.setDefault(new java.util.Locale("ru", "RU"));
            assertEquals("en", Language.resolve());
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("zh-Hant-TW"));
            assertEquals("en", Language.resolve());
            java.util.Locale.setDefault(java.util.Locale.GERMAN);
            assertEquals("en", Language.resolve());
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test
    void chineseUiAliasesAndSystemLocaleKeepEnglishFallbackWithoutChangingSystemLanguage() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            assertEquals("en", Language.resolve());
            assertEquals("en", Language.resolve());
            assertEquals("en", Language.resolve());
            assertEquals(Locale.US, Locale.getDefault());
            Lang text = Lang.of("en", "English", "ru", "Русский", "zh", "简体中文");
            assertEquals("简体中文", text.resolve("zh-CN"));
            assertEquals("English", Lang.of("en", "English", "ru", "Русский").resolve("zh"));
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
            assertEquals("zh", Language.resolve());
            assertEquals("zh", Language.resolve());
            Locale.setDefault(Locale.TRADITIONAL_CHINESE);
            assertEquals("en", Language.resolve());
            Locale.setDefault(Locale.JAPANESE);
            assertEquals("en", Language.resolve());
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void everySharedRemovalMessageAndDialogActionHasSimplifiedChineseCopy() {
        assertEquals("卸载", UninstallCopy.buttonText("zh-CN"));
        assertEquals("卸载", UninstallCopy.group("zh"));
        assertEquals("卸载", UninstallCopy.confirmLabel("zh"));
        assertEquals("取消", UninstallCopy.cancelLabel("zh"));
        assertTrue(UninstallCopy.description("zh").contains("重启"));
        assertTrue(UninstallCopy.awaitingConfirmation("zh").contains("确认"));
        assertTrue(UninstallCopy.started("zh").contains("自动"));
        assertTrue(UninstallCopy.retryableError("zh").contains("重试"));
        assertEquals(UninstallCopy.description("en"), UninstallCopy.description("unknown"));
    }
}
