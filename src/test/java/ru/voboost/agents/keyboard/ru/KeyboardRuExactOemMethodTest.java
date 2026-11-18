package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class KeyboardRuExactOemMethodTest {
    @Test
    void declarativeCatalogPinsCanonicalFree603Descriptors() throws Exception {
        Path source = Path.of("src/main/java/ru/voboost/agents/keyboard/KeyboardContracts.json");
        if (!Files.isRegularFile(source)) source = Path.of("agents").resolve(source);
        String text =
                new String(Files.readAllBytes(source), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(
                text.contains(
                        "Landroid/view/inputmethod/InputConnection;Landroid/view/KeyEvent;ZZ)Z"));
        assertTrue(
                text.contains(
                        "Landroid/content/Context;Ljava/lang/CharSequence;I)Lcom/pateo/material/dialog/DelayDialog;"));
    }
}
