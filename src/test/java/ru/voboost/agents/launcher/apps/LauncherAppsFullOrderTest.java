package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class LauncherAppsFullOrderTest {
    private static Set<String> set(String... tokens) {
        return new HashSet<>(Arrays.asList(tokens));
    }

    @Test
    void hiddenAndUnavailableSlotsSurviveVisibleDragAndProcessReconstruction() {
        LauncherAppsFullOrder order =
                new LauncherAppsFullOrder(Arrays.asList("A", "H", "B", "T", "C"));
        LauncherAppsFullOrder moved =
                order.reorder(Arrays.asList("C", "A", "B"), set("H"), set("A", "B", "C", "H"));
        assertEquals(Arrays.asList("C", "H", "A", "T", "B"), moved.tokens());
        LauncherAppsFullOrder restored = new LauncherAppsFullOrder(moved.tokens());
        assertEquals(
                Arrays.asList("C", "H", "A", "T", "B"),
                restored.project(Collections.emptySet(), set("A", "B", "C", "H", "T")).tokens());
    }

    @Test
    void reinstallKeepsTombstonePositionAndNewItemsAppendWithoutDuplicates() {
        LauncherAppsFullOrder order = new LauncherAppsFullOrder(Arrays.asList("A", "removed", "B"));
        assertEquals(
                Arrays.asList("A", "B"),
                order.project(Collections.emptySet(), set("A", "B")).tokens());
        LauncherAppsFullOrder appended = order.append(Arrays.asList("A", "B", "C", "removed"));
        assertEquals(Arrays.asList("A", "removed", "B", "C"), appended.tokens());
    }

    @Test
    void concurrentMembershipChangeAndDuplicateIdentityRejectBeforeMutation() {
        LauncherAppsFullOrder order = new LauncherAppsFullOrder(Arrays.asList("A", "H", "B"));
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        order.reorder(Arrays.asList("A", "X"), set("H"), set("A", "H", "B"));
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        order.reorder(Arrays.asList("A", "A"), set("H"), set("A", "H", "B"));
                    }
                });
        assertEquals(Arrays.asList("A", "H", "B"), order.tokens());
    }

    @Test
    void hidingEverythingKeepsAllRestorationSlots() {
        LauncherAppsFullOrder order = new LauncherAppsFullOrder(Arrays.asList("A", "B"));
        LauncherAppsFullOrder next =
                order.reorder(Collections.emptyList(), set("A", "B"), set("A", "B"));
        assertTrue(next.project(set("A", "B"), set("A", "B")).tokens().isEmpty());
        assertEquals(Arrays.asList("A", "B"), next.tokens());
    }
}
