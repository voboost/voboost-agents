package ru.voboost.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LangTest {
    @Test
    void languageRoundtripPreservesIdentityAndCannotMutatePublishedText() {
        Lang original = Lang.of("en", "Voboost", "ru", "Настройки");
        java.util.Map<String, String> values = original.raw();
        assertThrows(
                UnsupportedOperationException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        values.put("en", "changed");
                    }
                });
        Lang same = Lang.of("ru", "Настройки", "en", "Voboost");
        assertEquals(original, same);
        assertEquals(original.hashCode(), same.hashCode());
        assertEquals(original, original);
        assertNotEquals(original, null);
        assertNotEquals(original, "Voboost");
        assertNotEquals(original, Lang.of("en", "Different"));
        assertEquals("Настройки", original.resolve("ru"));
        assertEquals("Voboost", original.resolve("unknown"));
    }
}
