package ru.voboost.agents.vehicle.restore.drive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class VehicleRestoreDriveAgentTestUnit {
    enum Free {
        A9_NXP,
        A9_8155,
        A11_DOMESTIC,
        A11_EXPORT;

        boolean publishesMode() {
            return this == A11_DOMESTIC || this == A11_EXPORT;
        }

        Map<String, Integer> guestBundle() {
            Map<String, Integer> stock = new LinkedHashMap<>();
            stock.put(VehicleRestoreDriveStartup.DRIVE_MODE, 1);
            stock.put(VehicleRestoreDriveStartup.STEERING, 2);
            stock.put(VehicleRestoreDriveStartup.PROPULSION, 1);
            if (!publishesMode()) stock.put("IB_MODE_SET", 1);
            if (this != A11_DOMESTIC) stock.put(VehicleRestoreDriveStartup.REGENERATION, 4);
            return stock;
        }
    }

    @ParameterizedTest
    @EnumSource(Free.class)
    void comfortIsInFirstAndOnlyDrivePacket(Free family) {
        VehicleRestoreDriveStartup startup =
                new VehicleRestoreDriveStartup(VehicleRestoreDrivePreset.COMFORT);
        List<Integer> drivePackets = new ArrayList<>();
        List<Integer> energyPackets = new ArrayList<>();
        if (family == Free.A9_NXP) energyPackets.add(1);
        Map<String, Integer> original = family.guestBundle();
        Map<String, Integer> wire = startup.firstBundle(original);
        drivePackets.add(wire.get(VehicleRestoreDriveStartup.DRIVE_MODE));
        assertEquals(Arrays.asList(2), drivePackets);
        assertEquals(family == Free.A9_NXP ? Arrays.asList(1) : Arrays.asList(), energyPackets);
        assertEquals(1, original.get(VehicleRestoreDriveStartup.DRIVE_MODE).intValue());
        assertEquals(2, wire.get(VehicleRestoreDriveStartup.STEERING).intValue());
        assertEquals(2, wire.get(VehicleRestoreDriveStartup.PROPULSION).intValue());
        assertEquals(original.keySet(), wire.keySet());
        if (wire.containsKey(VehicleRestoreDriveStartup.REGENERATION)) {
            assertEquals(3, wire.get(VehicleRestoreDriveStartup.REGENERATION).intValue());
        }
        if (family.publishesMode()) {
            assertEquals(2, startup.publishedMode(1));
            assertEquals(5, startup.ambientColor(19));
            assertEquals(23, startup.ambientColor(23));
        }
        assertSame(original, startup.firstBundle(original));
    }

    @ParameterizedTest
    @EnumSource(Free.class)
    void noRecordLeavesStockAndIntentionalEcoIsARecord(Free family) {
        Map<String, Integer> original = family.guestBundle();
        VehicleRestoreDriveStartup absent =
                new VehicleRestoreDriveStartup(VehicleRestoreDrivePreset.fromState(null));
        assertSame(original, absent.firstBundle(original));
        VehicleRestoreDriveStartup eco =
                new VehicleRestoreDriveStartup(VehicleRestoreDrivePreset.fromState("1"));
        assertEquals(original, eco.firstBundle(original));
        assertTrue(eco.applied());
    }

    @Test
    void incompatiblePayloadDoesNotUseTheSavedPresetLaterInSameStart() {
        Map<String, Integer> missingSteering = Free.A9_8155.guestBundle();
        missingSteering.remove(VehicleRestoreDriveStartup.STEERING);
        VehicleRestoreDriveStartup startup =
                new VehicleRestoreDriveStartup(VehicleRestoreDrivePreset.SPORT);
        assertSame(missingSteering, startup.firstBundle(missingSteering));
        Map<String, Integer> normal = Free.A9_8155.guestBundle();
        assertSame(normal, startup.firstBundle(normal));
        assertEquals(1, startup.publishedMode(1));
    }

    @Test
    void capturesFreshDriverFeedbackAndRejectsSupersededOrExpiredSelections() {
        VehicleRestoreDriveSelection selection = new VehicleRestoreDriveSelection();
        VehicleRestoreDriveSelection.Request stale = selection.begin(2, 1, 500);
        VehicleRestoreDriveSelection.Request sport = selection.begin(3, 1, 550);
        assertFalse(selection.confirm(stale, 2, 575));
        assertFalse(selection.confirm(sport, 2, 600));
        assertTrue(selection.confirm(sport, 3, 650));
        assertFalse(selection.confirm(sport, 3, 651));
        VehicleRestoreDriveSelection.Request eco = selection.begin(1, 3, 700);
        assertFalse(selection.confirm(eco, 1, 2400));
        VehicleRestoreDriveSelection.Request same = selection.begin(1, 1, 2401);
        assertFalse(selection.confirm(same, 1, 2402));
        selection.invalidate();
        assertFalse(selection.current(same, 2403));
    }
}
