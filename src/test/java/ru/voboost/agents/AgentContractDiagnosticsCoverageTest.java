package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

class AgentContractDiagnosticsCoverageTest {
    @Test
    void everyClosedPredicateAndFinalDecisionHasStructuredDiagnostics() throws Exception {
        String selector = source("AgentContractSelector.java");
        for (String token :
                new String[] {
                    "contract.selection.start",
                    "contract.selection.contract",
                    "contract.selection.predicate",
                    "contract.selection.exception",
                    "contract.selection.finish",
                    "allOf",
                    "anyOf",
                    "not",
                    "package",
                    "process",
                    "class",
                    "method",
                    "staticMethod",
                    "field",
                    "staticField",
                    "staticFieldValue",
                    "service",
                    "providerValue",
                    "runtimeFact",
                    "SKIPPED",
                    "allOf-prior-mismatch",
                    "anyOf-prior-match",
                    "sourceSha256"
                }) {
            assertTrue(selector.contains(token), token);
        }
    }

    @Test
    void prewriteAckAndReadbackHaveStructuredDiagnostics() throws Exception {
        String binding = source("AgentContractBinding.java");
        String executor = source("AgentContractExecutor.java");
        assertTrue(binding.contains("contract.binding.revalidate"));
        assertTrue(binding.contains("contract.binding.action"));
        assertTrue(binding.contains("contract.binding.verify"));
        assertTrue(executor.contains("contract.action.ack"));
        assertTrue(executor.contains("resultClass"));
    }

    private static String source(String file) throws Exception {
        return new String(
                Files.readAllBytes(Paths.get("src/main/java/ru/voboost/agents", file)),
                StandardCharsets.UTF_8);
    }
}
