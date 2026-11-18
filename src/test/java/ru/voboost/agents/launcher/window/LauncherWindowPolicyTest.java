package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherWindowPolicyTest {
    private static LauncherWindowPolicy.Bounds rect(int l, int t, int r, int b) {
        return new LauncherWindowPolicy.Bounds(l, t, r, b);
    }

    @Test
    void originalAppsRequireUnprivilegedUidAndNeverExposeProtectedSurfaces() {
        assertTrue(LauncherWindowPolicy.originalEligible(10050, "com.qinggan.music", false));
        assertTrue(LauncherWindowPolicy.originalEligible(1000, "com.qinggan.music", false));
        assertFalse(LauncherWindowPolicy.originalEligible(999, "com.qinggan.music", false));
        assertFalse(LauncherWindowPolicy.originalEligible(1000, "com.qinggan.app.setting", false));
        assertFalse(
                LauncherWindowPolicy.originalEligible(
                        1000, "com.example.app", "system_server", false));
        assertFalse(LauncherWindowPolicy.originalEligible(10050, "com.qinggan.app.setting", false));
        assertFalse(LauncherWindowPolicy.originalEligible(10050, "com.android.systemui", false));
        assertFalse(LauncherWindowPolicy.originalEligible(10050, "com.example.keyboard", true));
    }

    @Test
    void actualNativeBarsDefineAreaWithoutFixedPixelsOrDoubleInsets() {
        LauncherWindowPolicy.Bounds display = rect(0, 0, 2560, 1100);
        LauncherWindowPolicy.Bounds area =
                LauncherWindowPolicy.workArea(
                        display,
                        Arrays.asList(rect(0, 0, 173, 1100), rect(0, 0, 173, 1100)),
                        Arrays.asList(rect(0, 0, 2560, 73), rect(173, 0, 2560, 73)));
        assertEquals(rect(173, 73, 2560, 1100), area);
    }

    @Test
    void nonDockWindowOfSameOemTypeCannotDefineReservedStrip() {
        assertEquals(
                rect(145, 50, 1920, 720),
                LauncherWindowPolicy.workArea(
                        rect(0, 0, 1920, 720),
                        Arrays.asList(rect(400, 50, 1500, 720), rect(0, 0, 145, 720)),
                        Collections.singletonList(rect(145, 0, 1920, 50))));
    }

    @Test
    void missingBarsOrOutOfDisplayFramesFailBeforeApplicationMutation() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    public void execute() {
                        LauncherWindowPolicy.workArea(
                                rect(0, 0, 1920, 720),
                                Collections.<LauncherWindowPolicy.Bounds>emptyList(),
                                Collections.singletonList(rect(0, 0, 1920, 50)));
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    public void execute() {
                        LauncherWindowPolicy.workArea(
                                rect(0, 0, 1920, 720),
                                Collections.singletonList(rect(-1, 0, 145, 720)),
                                Collections.singletonList(rect(0, 0, 1920, 50)));
                    }
                });
    }

    @Test
    void displayModesUseNativeBarsAndFullscreenDoesNotRequireBars() {
        LauncherWindowPolicy.Bounds display = rect(0, 0, 1920, 720);
        java.util.List<LauncherWindowPolicy.Bounds> docks =
                Collections.singletonList(rect(0, 0, 145, 720));
        java.util.List<LauncherWindowPolicy.Bounds> statuses =
                Collections.singletonList(rect(145, 0, 1920, 50));
        assertEquals(
                rect(145, 50, 1920, 720),
                LauncherWindowPolicy.displayArea(
                        display,
                        docks,
                        statuses,
                        ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode.FIT));
        assertEquals(
                rect(145, 0, 1920, 720),
                LauncherWindowPolicy.displayArea(
                        display,
                        docks,
                        statuses,
                        ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode.LEFT_INSET));
        assertEquals(
                rect(145, 0, 1920, 720),
                LauncherWindowPolicy.displayArea(
                        display,
                        docks,
                        Collections.emptyList(),
                        ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode.LEFT_INSET));
        assertEquals(
                display,
                LauncherWindowPolicy.displayArea(
                        display,
                        Collections.emptyList(),
                        Collections.emptyList(),
                        ru.voboost.agents.launcher.apps.LauncherAppsConfig.DisplayMode.FULLSCREEN));
    }

    @Test
    void userApplicationsEligibleButSystemUpdatesKeyboardAndIsolatedUidExcluded() {
        assertTrue(LauncherWindowPolicy.eligible(10001, 0, false));
        assertTrue(LauncherWindowPolicy.eligible(110001, 0, false));
        assertFalse(LauncherWindowPolicy.eligible(1000, 0, false));
        assertFalse(LauncherWindowPolicy.eligible(99001, 0, false));
        assertFalse(LauncherWindowPolicy.eligible(10001, 1, false));
        assertFalse(LauncherWindowPolicy.eligible(10001, 128, false));
        assertFalse(LauncherWindowPolicy.eligible(10001, 0, true));
    }
}
