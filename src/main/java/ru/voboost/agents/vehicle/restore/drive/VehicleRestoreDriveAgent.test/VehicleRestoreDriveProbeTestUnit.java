package ru.voboost.agents.vehicle.restore.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentLog;
import ru.voboost.agents.AgentLogCapture;

class VehicleRestoreDriveProbeTestUnit {
    /** The captured records of one event, each as its level and decoded body. */
    private static List<Object[]> event(AgentLogCapture capture, String event) throws Exception {
        List<Object[]> found = new ArrayList<>();
        synchronized (capture.entries) {
            for (Object[] entry : capture.entries) {
                String message = (String) entry[1];
                JSONObject record = new JSONObject(message.substring(message.indexOf('{')));
                if (event.equals(record.optString("event")))
                    found.add(new Object[] {entry[0], record});
            }
        }
        return found;
    }

    private static JSONObject fields(List<Object[]> event, int index) {
        return ((JSONObject) event.get(index)[1]).getJSONObject("fields");
    }

    private static List<Integer> levels(List<Object[]> event) {
        List<Integer> levels = new ArrayList<>();
        for (Object[] record : event) levels.add((Integer) record[0]);
        return levels;
    }

    @Test
    void pepsKeepsTheFirstSixAndEveryNewDecision() throws Exception {
        try (AgentLogCapture capture = new AgentLogCapture()) {
            VehicleRestoreDriveProbe probe = new VehicleRestoreDriveProbe("vehicle-restore-drive");
            int[] frame = {0x6a, 8, 2, 0, 0, 0, 0, 0, 1, 2, 3};
            // A thousand identical callbacks are six records, whatever the callback rate.
            for (int i = 0; i < 1000; i++) probe.peps(Boolean.TRUE, true, "skip", 2, frame, 1234);
            List<Object[]> events = event(capture, "guest-drive.peps");
            assertEquals(6, events.size());
            JSONObject first = (JSONObject) events.get(0)[1];
            assertEquals("skip", first.getString("outcome"));
            assertEquals("vehicle-restore-drive", first.getString("agent"));
            assertEquals(2, fields(events, 0).getInt("acc"));
            assertTrue(fields(events, 0).getBoolean("isGuest"));
            assertTrue(fields(events, 0).getBoolean("preset"));
            assertEquals("6a08020000000000+11", fields(events, 0).getString("frame"));
            assertEquals(1234, fields(events, 0).getLong("observedAtBootMs"));
            assertEquals(Collections.nCopies(6, AgentLog.DEBUG), levels(events));
            // A new decision is a new fact; the same decision afterwards is not.
            probe.peps(Boolean.FALSE, true, "restore", 1, null, 1235);
            events = event(capture, "guest-drive.peps");
            assertEquals(7, events.size());
            assertEquals("restore", ((JSONObject) events.get(6)[1]).getString("outcome"));
            assertFalse(fields(events, 6).getBoolean("isGuest"));
            assertEquals("absent", fields(events, 6).getString("frame"));
            for (int i = 0; i < 1000; i++)
                probe.peps(Boolean.FALSE, true, "restore", 1, null, 1236);
            assertEquals(7, event(capture, "guest-drive.peps").size());
            // A refused account interface is reported as unknown, never as a guess.
            probe.peps(null, false, "no-preset", -1, new int[0], 1237);
            events = event(capture, "guest-drive.peps");
            assertEquals(8, events.size());
            assertEquals("unknown", fields(events, 7).getString("isGuest"));
            assertEquals("empty", fields(events, 7).getString("frame"));
            assertFalse(fields(events, 7).getBoolean("preset"));
            assertEquals(-1, fields(events, 7).getInt("acc"));
        }
    }

    @Test
    void bundleKeepsItsFirstSixRecordsWithIntegersOnly() throws Exception {
        try (AgentLogCapture capture = new AgentLogCapture()) {
            VehicleRestoreDriveProbe probe = new VehicleRestoreDriveProbe("vehicle-restore-drive");
            int[] values = {1, 2, 1, VehicleRestoreDriveProbe.ABSENT};
            for (int i = 0; i < 1000; i++) probe.bundle(true, false, values, 5000 + i);
            List<Object[]> events = event(capture, "guest-drive.bundle");
            assertEquals(6, events.size());
            assertTrue(fields(events, 0).getBoolean("inTransition"));
            assertFalse(fields(events, 0).getBoolean("arg0Null"));
            assertEquals(1, fields(events, 0).getInt("DRIVING_MODE_SET"));
            assertEquals(2, fields(events, 0).getInt("EPS_MODE_SET"));
            assertEquals(1, fields(events, 0).getInt("PROP_MODE_SET"));
            assertEquals("absent", fields(events, 0).getString("HUM_ENERGY_PTREGEN_LEVL"));
            assertEquals(5000, fields(events, 0).getLong("observedAtBootMs"));
            assertEquals(7, fields(events, 0).length());
            assertEquals(Collections.nCopies(6, AgentLog.DEBUG), levels(events));
        }
    }
}
