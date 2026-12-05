package ru.voboost.agents.vehicle.restore.drive;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentLogCapture;

/** The PEPS hook of P12 at the OEM boundary: a suppressed guard asks the OEM nothing. */
class VehicleRestoreDrivePepsTestUnit {
    /** The OEM answers of the frames, counted; the scripted values are what the OEM would say. */
    private static final class CountingOem implements VehicleRestoreDriveAgent.Oem {
        int accCalls;
        int guestCalls;
        int acc = 2;
        Boolean guest = Boolean.TRUE;

        @Override
        public int acc() {
            accCalls++;
            return acc;
        }

        @Override
        public Boolean guest() {
            guestCalls++;
            return guest;
        }
    }

    private static final int[] FRAME = {0x6a, 8, 2, 0, 0, 0, 0, 0, 1, 2, 3};

    /** The captured records of one event, each as its decoded body. */
    private static List<JSONObject> records(AgentLogCapture capture, String event)
            throws Exception {
        List<JSONObject> found = new ArrayList<>();
        synchronized (capture.entries) {
            for (Object[] entry : capture.entries) {
                String message = (String) entry[1];
                JSONObject record = new JSONObject(message.substring(message.indexOf('{')));
                if (event.equals(record.optString("event"))) found.add(record);
            }
        }
        return found;
    }

    private static JSONObject fields(JSONObject record) throws Exception {
        return record.getJSONObject("fields");
    }

    private static VehicleRestoreDriveStartup frame(
            VehicleRestoreDriveProbe probe,
            boolean active,
            VehicleRestoreDrivePreset saved,
            boolean inTransition,
            long bootMs,
            VehicleRestoreDriveAgent.Oem oem) {
        return VehicleRestoreDriveAgent.observePeps(
                probe, active, saved, inTransition, FRAME, bootMs, oem);
    }

    @Test
    void withoutAPresetTheOemIsNeverAskedAfterTheFirstRecords() throws Exception {
        try (AgentLogCapture capture = new AgentLogCapture()) {
            VehicleRestoreDriveProbe probe = new VehicleRestoreDriveProbe("vehicle-restore-drive");
            CountingOem oem = new CountingOem();
            // A thousand frames without a preset: six records, then silence. No restore is
            // possible, so the decision never depends on the OEM and nothing is asked for it.
            for (int i = 0; i < 1000; i++)
                assertNull(frame(probe, true, null, false, 1000 + i, oem));
            assertEquals(0, oem.accCalls);
            assertEquals(0, oem.guestCalls);
            List<JSONObject> records = records(capture, "guest-drive.peps");
            assertEquals(6, records.size());
            JSONObject first = records.get(0);
            assertEquals("no-preset", first.getString("outcome"));
            assertEquals(-1, fields(first).getInt("acc"));
            assertEquals("unknown", fields(first).getString("isGuest"));
            assertFalse(fields(first).getBoolean("preset"));
            // A decision change is still one record, and is still reached without the OEM.
            assertNull(frame(probe, false, null, false, 2000, oem));
            assertNull(frame(probe, true, null, false, 2001, oem));
            records = records(capture, "guest-drive.peps");
            assertEquals(8, records.size());
            assertEquals("inactive", records.get(6).getString("outcome"));
            assertEquals("no-preset", records.get(7).getString("outcome"));
            for (int i = 0; i < 1000; i++)
                assertNull(frame(probe, true, null, false, 3000 + i, oem));
            assertEquals(8, records(capture, "guest-drive.peps").size());
            assertEquals(0, oem.accCalls);
            assertEquals(0, oem.guestCalls);
        }
    }

    @Test
    void inactiveOrTransitionFramesAskNothingEvenWithAPreset() throws Exception {
        try (AgentLogCapture capture = new AgentLogCapture()) {
            VehicleRestoreDriveProbe probe = new VehicleRestoreDriveProbe("vehicle-restore-drive");
            CountingOem oem = new CountingOem();
            for (int i = 0; i < 1000; i++)
                assertNull(frame(probe, false, VehicleRestoreDrivePreset.COMFORT, false, i, oem));
            for (int i = 0; i < 1000; i++)
                assertNull(
                        frame(probe, true, VehicleRestoreDrivePreset.COMFORT, true, 1000 + i, oem));
            assertEquals(0, oem.accCalls);
            assertEquals(0, oem.guestCalls);
            List<JSONObject> records = records(capture, "guest-drive.peps");
            // Six inactive records, then one for the new decision; the same one afterwards is
            // silent.
            assertEquals(7, records.size());
            assertEquals("inactive", records.get(0).getString("outcome"));
            assertEquals("in-transition", records.get(6).getString("outcome"));
            assertTrue(fields(records.get(6)).getBoolean("preset"));
            assertEquals("unknown", fields(records.get(6)).getString("isGuest"));
            assertEquals(-1, fields(records.get(6)).getInt("acc"));
            assertEquals(0, oem.accCalls);
            assertEquals(0, oem.guestCalls);
        }
    }

    @Test
    void guardedFrameAsksEachAnswerOnceAndDecidesAsTheHeadGuardDid() throws Exception {
        try (AgentLogCapture capture = new AgentLogCapture()) {
            VehicleRestoreDriveProbe probe = new VehicleRestoreDriveProbe("vehicle-restore-drive");
            CountingOem oem = new CountingOem();
            VehicleRestoreDrivePreset comfort = VehicleRestoreDrivePreset.COMFORT;
            assertNull(frame(probe, true, null, false, 1, oem));
            // The preset appears: the guard runs, asks both answers once and skips on ACC = 2.
            assertNull(frame(probe, true, comfort, false, 2, oem));
            assertEquals(1, oem.accCalls);
            assertEquals(1, oem.guestCalls);
            List<JSONObject> records = records(capture, "guest-drive.peps");
            assertEquals(2, records.size());
            assertEquals("skip", records.get(1).getString("outcome"));
            assertEquals(2, fields(records.get(1)).getInt("acc"));
            assertTrue(fields(records.get(1)).getBoolean("isGuest"));
            // A guest outside ACC = 2 begins the restore of the saved preset.
            oem.acc = 1;
            VehicleRestoreDriveStartup startup = frame(probe, true, comfort, false, 3, oem);
            assertNotNull(startup);
            Map<String, Integer> stock = new LinkedHashMap<>();
            stock.put(VehicleRestoreDriveStartup.DRIVE_MODE, 1);
            stock.put(VehicleRestoreDriveStartup.STEERING, 2);
            stock.put(VehicleRestoreDriveStartup.PROPULSION, 1);
            assertEquals(
                    comfort.mode,
                    startup.firstBundle(stock)
                            .get(VehicleRestoreDriveStartup.DRIVE_MODE)
                            .intValue());
            assertEquals(
                    "restore", records(capture, "guest-drive.peps").get(2).getString("outcome"));
            // A logged-in account or a refused interface skips, as before: no restore, no guess.
            oem.guest = Boolean.FALSE;
            assertNull(frame(probe, true, comfort, false, 4, oem));
            oem.guest = null;
            assertNull(frame(probe, true, comfort, false, 5, oem));
            records = records(capture, "guest-drive.peps");
            assertEquals(5, records.size());
            assertEquals("skip", records.get(3).getString("outcome"));
            assertFalse(fields(records.get(3)).getBoolean("isGuest"));
            assertEquals("skip", records.get(4).getString("outcome"));
            assertEquals("unknown", fields(records.get(4)).getString("isGuest"));
            // The sixth record is the last of this decision, but the guard keeps asking every
            // frame it runs, and a new decision is still one record.
            for (int i = 0; i < 1000; i++)
                assertNull(frame(probe, true, comfort, false, 6 + i, oem));
            assertEquals(6, records(capture, "guest-drive.peps").size());
            oem.guest = Boolean.TRUE;
            assertNotNull(frame(probe, true, comfort, false, 2006, oem));
            records = records(capture, "guest-drive.peps");
            assertEquals(7, records.size());
            assertEquals("restore", records.get(6).getString("outcome"));
            // Of 1006 frames the 1005 guarded ones asked each answer once; the one without a
            // preset asked nothing.
            assertEquals(1005, oem.accCalls);
            assertEquals(1005, oem.guestCalls);
        }
    }
}
