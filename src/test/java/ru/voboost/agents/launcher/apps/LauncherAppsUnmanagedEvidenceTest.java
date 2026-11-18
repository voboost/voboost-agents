package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LauncherAppsUnmanagedEvidenceTest {
    @Test
    void nestedBridgeAndPayloadCallbacksShareOneIdentityReceipt() {
        LauncherAppsUnmanagedEvidence evidence = new LauncherAppsUnmanagedEvidence();
        Object bean = new Object();
        assertTrue(evidence.claim(bean, 2));
        assertFalse(evidence.claim(bean, 2));
        assertFalse(evidence.claim(bean, 2));
        assertFalse(evidence.claim(bean, 2));
        assertTrue(evidence.claim(bean, 3));
    }

    @Test
    void equalBeansRemainDistinctAndLimitResetsWithGeneration() {
        LauncherAppsUnmanagedEvidence evidence = new LauncherAppsUnmanagedEvidence();
        assertFalse(evidence.claim(null, 2));
        for (int i = 0; i < 16; i++) assertTrue(evidence.claim(new String("same"), 2));
        assertFalse(evidence.claim(new Object(), 2));
        assertTrue(evidence.claim(new Object(), 3));
    }
}
