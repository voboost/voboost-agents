package ru.voboost.agents.steering.mediaappswitcher;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SteeringMediaAppSwitcherScannerTest {
    @Test
    void excludesOnlyEmptyAndKnownOemPackageNamespaces() {
        assertTrue(SteeringMediaAppSwitcherScanner.excludedPackage(null));
        assertTrue(SteeringMediaAppSwitcherScanner.excludedPackage(""));
        assertTrue(SteeringMediaAppSwitcherScanner.excludedPackage("com.qinggan.app.music"));
        assertTrue(SteeringMediaAppSwitcherScanner.excludedPackage("com.pateo.radio"));
        assertTrue(SteeringMediaAppSwitcherScanner.excludedPackage("com.android.bluetooth"));
        assertTrue(SteeringMediaAppSwitcherScanner.excludedPackage("com.qinggan.app.music.child"));
        assertFalse(SteeringMediaAppSwitcherScanner.excludedPackage("com.qingganx.music"));
        assertFalse(SteeringMediaAppSwitcherScanner.excludedPackage("com.tencent.wecarflowplayer"));
        assertFalse(SteeringMediaAppSwitcherScanner.excludedPackage("com.android.bluetoothplayer"));
        assertFalse(SteeringMediaAppSwitcherScanner.excludedPackage("ru.yandex.music"));
        assertFalse(SteeringMediaAppSwitcherScanner.excludedPackage("com.spotify.music"));
    }
}
