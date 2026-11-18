package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LauncherAgentTransferProcessTest {
    @Test
    void systemServiceUsesItsOwnExactProcessAdmission() {
        assertEquals(
                "com.qinggan.systemservice",
                LauncherAgent.selectProcess("com.qinggan.systemservice", null, null, 1000));
        assertNull(
                LauncherAgent.selectProcess("com.qinggan.systemservice:other", null, null, 1000));
        assertNull(LauncherAgent.selectProcess("foreign", "com.qinggan.systemservice", null, 1000));
    }
}
