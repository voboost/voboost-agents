package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class LauncherAgentProcessTest {
    @Test
    void systemServerDoesNotRequireBoundApplication() {
        assertEquals(
                "system_server", LauncherAgent.selectProcess("system_server", null, null, 1000));
        assertEquals(
                "system_server",
                LauncherAgent.selectProcess(
                        null,
                        null,
                        "system_server\0ignored".getBytes(StandardCharsets.UTF_8),
                        1000));
    }

    @Test
    void kernelFallbackRequiresExactSystemIdentityAndBoundedTermination() {
        assertNull(
                LauncherAgent.selectProcess(
                        null, null, "system_server\0".getBytes(StandardCharsets.UTF_8), 10001));
        assertNull(
                LauncherAgent.selectProcess(
                        null, null, "system_server".getBytes(StandardCharsets.UTF_8), 1000));
        assertNull(
                LauncherAgent.selectProcess(
                        null, null, "system_server_fake\0".getBytes(StandardCharsets.UTF_8), 1000));
        assertNull(LauncherAgent.selectProcess(null, null, new byte[257], 1000));
    }

    @Test
    void platformIdentityCannotBeOverriddenByAnotherApplication() {
        assertEquals(
                "com.qinggan.app.launcher",
                LauncherAgent.selectProcess(
                        "com.qinggan.app.launcher", "com.qinggan.app.setting", null, 1000));
        assertNull(LauncherAgent.selectProcess("foreign", "com.qinggan.app.setting", null, 1000));
        assertEquals(
                "com.qinggan.app.setting",
                LauncherAgent.selectProcess(null, "com.qinggan.app.setting", null, 1000));
    }
}
