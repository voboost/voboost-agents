package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/** Keeps the agent documentation beside its implementation and aligned in both languages. */
class LauncherAppsDocumentationPairTest {
    @Test
    void englishAndRussianDocumentsCoverTheDeclarativeContractArchitecture() throws Exception {
        Path docs = Paths.get("src/main/java/ru/voboost/agents/launcher/apps");
        if (!Files.isDirectory(docs)) {
            docs = Paths.get("agents/src/main/java/ru/voboost/agents/launcher/apps");
        }

        String english = read(docs.resolve("LauncherAgent.md"));
        String russian = read(docs.resolve("LauncherAgent.ru.md"));

        for (String term :
                new String[] {
                    "stable",
                    "market = china",
                    "exactly one",
                    "NXP",
                    "named bindings",
                    "Voboost-owned"
                }) {
            assertTrue(english.contains(term), "English launcher document lacks: " + term);
        }
        for (String term :
                new String[] {
                    "stable",
                    "market = china",
                    "ровно один",
                    "NXP",
                    "AgentContractSelector",
                    "принадлежащие Voboost"
                }) {
            assertTrue(russian.contains(term), "Russian launcher document lacks: " + term);
        }
    }

    private static String read(Path path) throws Exception {
        assertTrue(Files.isRegularFile(path), "missing documentation pair member: " + path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
