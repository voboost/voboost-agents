package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

final class AgentReleaseBuildSecurityContractTest {
    @Test
    void signingSecretIsExecutionOnlyAndReleaseBuildVerifiesTheBundle() throws Exception {
        String build =
                new String(
                        Files.readAllBytes(Paths.get("build.gradle.kts")), StandardCharsets.UTF_8);

        assertFalse(build.contains("localProps.load("));
        assertFalse(build.contains("java.util.Properties"));
        assertFalse(build.contains("abstract val signingKeyBase64"));
        assertFalse(build.contains("voboostAgentsSigningKey"));
        assertFalse(build.contains("providers.gradleProperty(\"voboostAgentsSigningKey\")"));
        assertFalse(
                build.contains("providers.environmentVariable(\"VOBOOST_AGENTS_SIGNING_KEY\")"));
        assertTrue(build.contains("System.getenv(\"VOBOOST_AGENTS_SIGNING_KEY\")"));
        assertTrue(build.contains("doNotTrackState("));
        assertTrue(build.contains("keyBytes?.fill(0)"));
        assertTrue(build.contains("KeyPairGenerator.getInstance(\"Ed25519\")"));
        assertTrue(build.contains("verifier.verify(signatureBytes)"));
        assertTrue(build.contains("stagedSignature.length() == 64L"));
        assertTrue(build.contains("tasks.register(\"buildRelease\")"));
        assertTrue(build.contains("dependsOn(\"bundleAgents\")"));
        assertFalse(build.contains("writeBytes(keyBytes)"));
        assertFalse(build.contains("PRIVATE KEY"));
    }
}
