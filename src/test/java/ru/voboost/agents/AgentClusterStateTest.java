package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentClusterStateTest {
    @Test
    void clearInvalidatesListenersAndIdenticalReplayRestoresVisibleState() throws Exception {
        AgentClusterProjectionFixture.reset();
        final int[] invalidations = {0};
        AgentClusterState.Listener listener =
                new AgentClusterState.Listener() {
                    @Override
                    public void onSnapshot(AgentClusterState.Snapshot snapshot) {
                        if (snapshot == null) ++invalidations[0];
                    }
                };
        AgentClusterState.subscribe(listener);
        try {
            String valid = AgentClusterProjectionFixture.snapshot(100, 1, 1, true, "applied");
            assertTrue(AgentClusterState.publishSnapshot(valid));
            long publication = AgentClusterState.latest().publication;
            AgentClusterState.clear();
            assertNull(AgentClusterState.latest());
            assertEquals(1, invalidations[0]);
            assertFalse(
                    AgentClusterState.publishSnapshot(
                            AgentClusterProjectionFixture.snapshot(99, 1, 1, true, "applied")));
            assertTrue(AgentClusterState.publishSnapshot(valid));
            assertNotNull(AgentClusterState.latest());
            assertTrue(AgentClusterState.latest().publication > publication);
        } finally {
            AgentClusterState.unsubscribe(listener);
        }
    }

    @Test
    void acceptsProducerTargetRows() throws Exception {
        AgentClusterProjectionFixture.reset();
        JSONObject snapshot =
                new JSONObject(
                        AgentClusterProjectionFixture.snapshot(1, 1, 0, true, "waiting-process"));
        JSONObject row = snapshot.getJSONArray("agents").getJSONObject(0);
        row.put("process", JSONObject.NULL);
        row.put(
                "targets",
                new org.json.JSONArray()
                        .put(
                                new JSONObject()
                                        .put("id", row.getString("id"))
                                        .put("targetProcess", "gauge")
                                        .put("state", "waiting-process")
                                        .put("reason", "awaiting-qnx-target-ack")
                                        .put("process", JSONObject.NULL)));
        assertTrue(AgentClusterState.publishSnapshot(snapshot.toString()));
    }

    @Test
    void rejectsInvalidTargetEvidence() throws Exception {
        AgentClusterProjectionFixture.reset();
        String good = AgentClusterProjectionFixture.snapshot(10, 1, 1, true, "applied");
        JSONObject forged = new JSONObject(good);
        forged.getJSONArray("agents")
                .getJSONObject(0)
                .getJSONArray("targets")
                .getJSONObject(0)
                .put("state", "waiting-process");
        assertFalse(AgentClusterState.publishSnapshot(forged.toString()));
        forged = new JSONObject(good);
        forged.getJSONArray("agents")
                .getJSONObject(0)
                .getJSONArray("targets")
                .getJSONObject(0)
                .put("id", "other");
        assertFalse(AgentClusterState.publishSnapshot(forged.toString()));
        assertTrue(AgentClusterState.publishSnapshot(good));
    }

    @Test
    void appliedRequiresIdleDelivery() throws Exception {
        AgentClusterProjectionFixture.reset();
        for (String state : new String[] {"pending", "setup-required", "unavailable", "failed"}) {
            JSONObject snapshot =
                    new JSONObject(
                            AgentClusterProjectionFixture.snapshot(1100, 1, 1, true, "applied"));
            snapshot.put("deliveryState", state);
            assertFalse(AgentClusterState.publishSnapshot(snapshot.toString()), state);
            assertNull(AgentClusterState.latest());
        }
        assertTrue(
                AgentClusterState.publishSnapshot(
                        AgentClusterProjectionFixture.snapshot(1100, 1, 1, true, "applied")));
    }

    @Test
    void rejectsMalformedSnapshotFieldsAndKeepsConfirmedAuthority() throws Exception {
        AgentClusterProjectionFixture.reset();
        String valid = AgentClusterProjectionFixture.snapshot(1000, 1, 1, true, "waiting-ui");
        assertTrue(AgentClusterState.publishSnapshot(valid));
        for (String field :
                new String[] {
                    "schemaVersion",
                    "domain",
                    "snapshotRevision",
                    "catalogSha256",
                    "generationId",
                    "desiredRevision",
                    "desiredSha256",
                    "observationRevision",
                    "bootId",
                    "daemonEpoch",
                    "deliveryState",
                    "agents"
                }) {
            JSONObject bad = new JSONObject(valid);
            bad.remove(field);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()), field);
            bad = new JSONObject(valid);
            bad.put(field, false);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()), field);
        }
        for (String field :
                new String[] {"snapshotRevision", "desiredRevision", "observationRevision"})
            for (Object n : new Object[] {-1, 1.5, 9007199254740992L}) {
                JSONObject bad = new JSONObject(valid);
                bad.put("snapshotRevision", 1001);
                bad.put(field, n);
                assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
            }
        for (String field :
                new String[] {"catalogSha256", "desiredSha256", "generationId", "daemonEpoch"}) {
            JSONObject bad = new JSONObject(valid);
            bad.put("snapshotRevision", 1001);
            bad.put(field, "invalid");
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        JSONObject bad = new JSONObject(valid);
        bad.put("extra", 1);
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        bad = new JSONObject(valid);
        bad.put("bootId", "");
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        bad = new JSONObject(valid);
        bad.put("deliveryState", "delivered");
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        for (String field :
                new String[] {"id", "enabled", "options", "state", "reason", "process"}) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).remove(field);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        for (Object id :
                new Object[] {"", "wrong.id", new String(new char[97]).replace('\0', 'a')}) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).put("id", id);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        for (String reason :
                new String[] {"", "bad\nreason", new String(new char[129]).replace('\0', 'a')}) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).put("reason", reason);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        for (String key :
                new String[] {"wrong.key", "", new String(new char[65]).replace('\0', 'a')}) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).getJSONObject("options").put(key, "x");
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        for (Object value :
                new Object[] {
                    "", false, "bad\nvalue", new String(new char[257]).replace('\0', 'a')
                }) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).getJSONObject("options").put("mode", value);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        bad = new JSONObject(valid);
        for (int i = 0; i < 17; ++i)
            bad.getJSONArray("agents").getJSONObject(0).getJSONObject("options").put("k" + i, "x");
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        bad = new JSONObject(valid);
        bad.getJSONArray("agents").put(bad.getJSONArray("agents").getJSONObject(0));
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        bad = new JSONObject(valid);
        for (int i = 0; i < 65; ++i) bad.getJSONArray("agents").put(new JSONObject());
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        for (String field :
                new String[] {
                    "pid",
                    "birthIdentity",
                    "executableSha256",
                    "endpointEpoch",
                    "lifecycleGeneration"
                }) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).getJSONObject("process").remove(field);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        bad = new JSONObject(valid);
        bad.getJSONArray("agents").getJSONObject(0).put("process", 12);
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        bad = new JSONObject(valid);
        bad.getJSONArray("agents").getJSONObject(0).put("state", "invented");
        assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        for (String field : new String[] {"id", "state", "reason"}) {
            bad = new JSONObject(valid);
            bad.getJSONArray("agents").getJSONObject(0).put(field, false);
            assertFalse(AgentClusterState.publishSnapshot(bad.toString()));
        }
        assertEquals(1000, AgentClusterState.latest().snapshotRevision);
        assertFalse(AgentClusterState.publishSnapshot(null));
        assertFalse(AgentClusterState.publishSnapshot("{}"));
        assertFalse(AgentClusterState.publishSnapshot(new String(new char[1024 * 1024 + 1])));
        AgentClusterState.Listener failing =
                new AgentClusterState.Listener() {
                    @Override
                    public void onSnapshot(AgentClusterState.Snapshot snapshot) {
                        throw new IllegalStateException();
                    }
                };
        AgentClusterState.subscribe(null);
        AgentClusterState.subscribe(failing);
        assertTrue(
                AgentClusterState.publishSnapshot(
                        AgentClusterProjectionFixture.snapshot(1001, 2, 0, false, "disabled")));
        AgentClusterState.unsubscribe(failing);
    }

    @Test
    void rejectsMalformedAuthorityAndStaleSnapshotsAcrossReboot() throws Exception {
        AgentClusterProjectionFixture.reset();
        String waiting = AgentClusterProjectionFixture.snapshot(100, 1, 0, true, "waiting-ui");
        assertTrue(AgentClusterState.publishSnapshot(waiting));
        assertEquals(
                "waiting-ui", AgentClusterState.latest().row("cluster-vehicle-status-fuel").state);
        assertTrue(AgentClusterState.publishSnapshot(waiting));
        assertFalse(
                AgentClusterState.publishSnapshot(
                        AgentClusterProjectionFixture.snapshot(99, 2, 2, true, "applied")));
        assertFalse(
                AgentClusterState.publishSnapshot(
                        AgentClusterProjectionFixture.snapshot(100, 2, 2, true, "applied")));
        JSONObject invalid =
                new JSONObject(AgentClusterProjectionFixture.snapshot(101, 2, 2, true, "applied"));
        invalid.put("bootId", JSONObject.NULL);
        assertFalse(AgentClusterState.publishSnapshot(invalid.toString()));
        invalid =
                new JSONObject(AgentClusterProjectionFixture.snapshot(101, 2, 2, true, "applied"));
        invalid.put("desiredSha256", AgentClusterProjectionFixture.HASH);
        assertFalse(AgentClusterState.publishSnapshot(invalid.toString()));
        String applied = AgentClusterProjectionFixture.snapshot(101, 2, 2, true, "applied");
        assertTrue(AgentClusterState.publishSnapshot(applied));
        assertEquals(
                "applied", AgentClusterState.latest().row("cluster-vehicle-status-fuel").state);
        JSONObject reboot =
                new JSONObject(
                        AgentClusterProjectionFixture.snapshot(102, 2, 0, true, "waiting-process"));
        reboot.put("bootId", "boot-2");
        assertTrue(AgentClusterState.publishSnapshot(reboot.toString()));
        assertEquals(
                "waiting-process",
                AgentClusterState.latest().row("cluster-vehicle-status-fuel").state);
        AgentClusterState.clear();
        assertFalse(AgentClusterState.publishSnapshot(applied));
        assertNull(AgentClusterState.latest());
    }
}
