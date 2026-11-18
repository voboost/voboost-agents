package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsMutationFailureTest {
    @Test
    void enableTimeoutNamesTheAgentAndDoesNotInventAStartupFailure() {
        String message =
                SettingsMutationFailure.message(
                        "en",
                        "checkbox/font-cyrillic:true",
                        SettingsMutationFailure.Reason.CONFIRMATION_TIMEOUT);
        assertTrue(message.startsWith("font-cyrillic: enable — "));
        assertTrue(message.contains("10 seconds"));
        assertTrue(message.contains("may have been saved"));
        assertFalse(message.contains("failed to start"));
    }

    @Test
    void optionFailureKeepsItsAgentIdentityAndLocalizesTheAction() {
        assertEquals(
                "launcher: сохранение настройки — не удалось передать запрос службе. Повторите"
                        + " попытку.",
                SettingsMutationFailure.message(
                        "ru",
                        "radio/launcher/dpi:240",
                        SettingsMutationFailure.Reason.TRANSPORT_UNAVAILABLE));
    }

    @Test
    void everyKnownFailureHasDistinctCopyInEveryUiLanguage() {
        for (String language : new String[] {"en", "ru", "zh"}) {
            java.util.Set<String> messages = new java.util.HashSet<>();
            for (SettingsMutationFailure.Reason reason : SettingsMutationFailure.Reason.values()) {
                assertTrue(
                        messages.add(
                                SettingsMutationFailure.message(
                                        language, "checkbox/font-cyrillic:false", reason)));
            }
        }
    }
}
