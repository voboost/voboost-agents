package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class AgentOemDriverIdentityTest {
    @Test
    void rejectsWrongHashBeforeStartingAProcess() throws Exception {
        Path directory = Files.createTempDirectory("oem-driver-pin-");
        Path executable = directory.resolve("driver");
        Path marker = directory.resolve("driver.started");
        String previous = System.getProperty("oemDriverSha");
        try {
            Files.write(
                    executable,
                    "#!/bin/sh\nprintf launched > \"$0.started\"\nexit 0\n"
                            .getBytes(StandardCharsets.UTF_8));
            assertTrue(executable.toFile().setExecutable(true, true));
            System.setProperty("oemDriverSha", new String(new char[64]).replace('\0', '0'));
            IllegalStateException failure =
                    assertThrows(
                            IllegalStateException.class,
                            new org.junit.jupiter.api.function.Executable() {
                                @Override
                                public void execute() throws Throwable {
                                    AgentOemDaemonClient.start(executable);
                                }
                            });
            assertEquals("driver executable sha256 mismatch", failure.getMessage());
            assertFalse(Files.exists(marker), "a rejected executable must never run");
        } finally {
            if (previous == null) System.clearProperty("oemDriverSha");
            else System.setProperty("oemDriverSha", previous);
            Files.deleteIfExists(marker);
            Files.deleteIfExists(executable);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    void acceptsExactBytesAndRejectsMutationAndInvalidPins() throws Exception {
        Path directory = Files.createTempDirectory("oem-driver-bytes-");
        Path executable = directory.resolve("driver");
        Path link = directory.resolve("linked-driver");
        String expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        try {
            Files.write(executable, "abc".getBytes(StandardCharsets.UTF_8));
            assertTrue(executable.toFile().setExecutable(true, true));
            AgentOemDaemonClient.verifyExecutable(executable, expected);
            for (String invalid :
                    new String[] {
                        null, "", expected.substring(1), expected.toUpperCase(java.util.Locale.ROOT)
                    }) {
                assertThrows(
                        IllegalStateException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                AgentOemDaemonClient.verifyExecutable(executable, invalid);
                            }
                        });
            }
            Files.write(executable, "abcd".getBytes(StandardCharsets.UTF_8));
            assertThrows(
                    IllegalStateException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        @Override
                        public void execute() throws Throwable {
                            AgentOemDaemonClient.verifyExecutable(executable, expected);
                        }
                    });
            Files.write(executable, "abc".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(link, executable);
            assertThrows(
                    IllegalStateException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        @Override
                        public void execute() throws Throwable {
                            AgentOemDaemonClient.verifyExecutable(link, expected);
                        }
                    });
        } finally {
            Files.deleteIfExists(link);
            Files.deleteIfExists(executable);
            Files.deleteIfExists(directory);
        }
    }
}
