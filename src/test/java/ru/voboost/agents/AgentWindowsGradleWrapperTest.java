package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

final class AgentWindowsGradleWrapperTest {
    @Test
    void gradlewBatIsTheGradle89WindowsLauncher() throws Exception {
        byte[] bytes = Files.readAllBytes(Paths.get("gradlew.bat"));
        String script = new String(bytes, StandardCharsets.US_ASCII);
        String properties =
                new String(
                        Files.readAllBytes(Paths.get("gradle/wrapper/gradle-wrapper.properties")),
                        StandardCharsets.UTF_8);

        assertTrue(script.startsWith("@rem\r\n"));
        assertFalse(script.startsWith("#!/bin/sh"));
        assertTrue(script.contains("set DIRNAME=%~dp0"));
        assertTrue(script.contains("set JAVA_EXE=%JAVA_HOME%/bin/java.exe"));
        assertTrue(script.contains("gradle\\wrapper\\gradle-wrapper.jar"));
        assertTrue(script.contains("org.gradle.wrapper.GradleWrapperMain %*"));
        assertTrue(properties.contains("gradle-8.9-bin.zip"));
        assertTrue(
                properties.contains(
                        "distributionSha256Sum=d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab"));
    }
}
