package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LauncherAppsPackageLifecycleReceiverTest {
    @Test
    void replacingRemovalDoesNotCreateAFalsePackageGap() {
        LauncherAppsPackageLifecycleGeneration generations =
                new LauncherAppsPackageLifecycleGeneration(4);

        assertNull(
                generations.request(
                        "pkg", LauncherAppsPackageLifecycleGeneration.Event.REMOVED, true));
        assertEquals(4, generations.requestedGeneration());
        LauncherAppsPackageLifecycleGeneration.Request replaced =
                generations.request(
                        "pkg", LauncherAppsPackageLifecycleGeneration.Event.REPLACED, false);
        assertEquals(5, replaced.generation());
        assertTrue(replaced.invalidatedPackages().contains("pkg"));
    }

    @Test
    void broadcastBurstAccumulatesPackagesUnderMonotonicGenerations() {
        LauncherAppsPackageLifecycleGeneration generations =
                new LauncherAppsPackageLifecycleGeneration(10);

        assertEquals(
                11,
                generations
                        .request("first", LauncherAppsPackageLifecycleGeneration.Event.ADDED, false)
                        .generation());
        assertEquals(
                12,
                generations
                        .request(
                                "second",
                                LauncherAppsPackageLifecycleGeneration.Event.CHANGED,
                                false)
                        .generation());
        LauncherAppsPackageLifecycleGeneration.Request drained = generations.snapshotAndClear();
        assertEquals(12, drained.generation());
        assertEquals(
                java.util.Arrays.asList("first", "second"),
                new java.util.ArrayList<String>(drained.invalidatedPackages()));
        assertTrue(generations.snapshotAndClear().invalidatedPackages().isEmpty());
    }

    @Test
    void invalidEventsDoNotAdvanceGeneration() {
        LauncherAppsPackageLifecycleGeneration generations =
                new LauncherAppsPackageLifecycleGeneration(1);
        assertNull(
                generations.request(
                        null, LauncherAppsPackageLifecycleGeneration.Event.ADDED, false));
        assertNull(
                generations.request("", LauncherAppsPackageLifecycleGeneration.Event.ADDED, false));
        assertNull(generations.request("pkg", null, false));
        assertEquals(1, generations.requestedGeneration());
    }
}
