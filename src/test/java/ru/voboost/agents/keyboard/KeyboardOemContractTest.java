package ru.voboost.agents.keyboard;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class KeyboardOemContractTest {
    @Test
    void projectionContainsNoImperativeOemResolver() throws Exception {
        Path source = Path.of("src/main/java/ru/voboost/agents/keyboard/KeyboardOemContract.java");
        if (!Files.isRegularFile(source)) source = Path.of("agents").resolve(source);
        String text =
                new String(Files.readAllBytes(source), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(text.contains("AgentContractResolvedBindings"));
        assertFalse(text.contains("getDeclaredMethod"));
        assertFalse(text.contains("getDeclaredField"));
        assertFalse(text.contains("reflect.use"));
    }
}
