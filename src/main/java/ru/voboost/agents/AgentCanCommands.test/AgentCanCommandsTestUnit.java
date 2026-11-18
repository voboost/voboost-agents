package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentCanCommandsTestUnit {
    static final String SOURCE = "vehicle-drive-forced-ev";
    static final String OWNER = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    static final String BOOT = "11111111-1111-4111-8111-111111111111";

    @Test
    void observationReceiptIsSourceBoundAndNeverBecomesACommand() throws Exception {
        JSONObject receipt =
                new JSONObject()
                        .put("status", "native-vehicle-observed")
                        .put("source", SOURCE)
                        .put("bootId", BOOT);
        assertNull(AgentCanCommands.command(SOURCE, receipt.toString()));
        receipt.put("source", "vehicle-drive-pedestrian-warning");
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, receipt.toString()));
        receipt.put("source", SOURCE).put("bootId", "unknown");
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, receipt.toString()));
    }

    static JSONObject identity(long id, int value) throws Exception {
        return new JSONObject()
                .put("ownerSession", OWNER)
                .put("bootId", BOOT)
                .put("source", SOURCE)
                .put("commandId", id)
                .put("revision", 3)
                .put("state", "IVI_SOC_MODESET")
                .put("value", value);
    }

    static String command(String phase, long id, int value) throws Exception {
        return new JSONObject()
                .put("status", "native-command")
                .put("source", SOURCE)
                .put(
                        "command",
                        new JSONObject()
                                .put("schemaVersion", 1)
                                .put("identity", identity(id, value))
                                .put("phase", phase))
                .toString();
    }

    @Test
    void acceptsAllClosedPhasesWithoutConvertingAnOfferIntoExecution() throws Exception {
        for (String phase : new String[] {"offered", "execute", "cancelled"}) {
            AgentCanCommands.Command actual =
                    AgentCanCommands.command(SOURCE, command(phase, 9, 5));
            assertEquals(phase.toUpperCase(java.util.Locale.ROOT), actual.phase.name());
            assertEquals(9, actual.identity.commandId);
            assertEquals(5, actual.identity.value);
        }
        assertEquals(
                AgentCanCommands.command(SOURCE, command("offered", 9, 5)).identity,
                AgentCanCommands.command(SOURCE, command("execute", 9, 5)).identity);
    }

    @Test
    void rejectsUnknownFieldsAndDuplicateMembersBeforeAnyExecution() throws Exception {
        JSONObject extra = new JSONObject(command("execute", 9, 5));
        extra.getJSONObject("command").getJSONObject("identity").put("pid", 900);
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, extra.toString()));
        String duplicate =
                command("execute", 9, 5).replace("\"revision\":3", "\"revision\":3,\"revision\":4");
        assertThrows(
                IllegalArgumentException.class, () -> AgentCanCommands.command(SOURCE, duplicate));
        JSONObject wrong = new JSONObject(command("execute", 9, 5)).put("other", true);
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, wrong.toString()));
    }

    @Test
    void rejectsSourceSessionBootIntegerAndValueConfusion() throws Exception {
        Object[][] changes = {
            {"ownerSession", "wrong"},
            {"bootId", "WRONG"},
            {"source", "other"},
            {"commandId", 0},
            {"revision", 1.5},
            {"state", "lowercase"},
            {"value", -1},
            {"value", 256}
        };
        for (Object[] change : changes) {
            JSONObject body = new JSONObject(command("execute", 9, 5));
            body.getJSONObject("command")
                    .getJSONObject("identity")
                    .put((String) change[0], change[1]);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> AgentCanCommands.command(SOURCE, body.toString()),
                    change[0].toString());
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command("other", command("execute", 9, 5)));
    }

    @Test
    void idleReportedAndUnavailableOutcomesNeverContainAnExecutionGrant() throws Exception {
        assertNull(AgentCanCommands.command(SOURCE, "{\"status\":\"unavailable\"}"));
        assertNull(
                AgentCanCommands.command(
                        SOURCE,
                        new JSONObject()
                                .put("status", "native-command")
                                .put("source", SOURCE)
                                .put("command", JSONObject.NULL)
                                .toString()));
        assertNull(
                AgentCanCommands.command(
                        SOURCE,
                        new JSONObject()
                                .put("status", "native-command-reported")
                                .put("identity", identity(9, 5))
                                .put("result", "accepted")
                                .toString()));
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, "{\"status\":\"applied\"}"));
    }

    @Test
    void registrationBindsSourceAndRejectsPidAndBooleanCoercion() throws Exception {
        JSONObject receipt =
                new JSONObject()
                        .put("ownerSession", OWNER)
                        .put("bootId", BOOT)
                        .put("source", SOURCE)
                        .put("pid", 20)
                        .put("endpointEpoch", 3)
                        .put("available", true);
        JSONObject root =
                new JSONObject()
                        .put("status", "native-transport-registered")
                        .put("receipt", receipt);
        assertNull(AgentCanCommands.command(SOURCE, root.toString()));
        receipt.put("pid", 1);
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, root.toString()));
        receipt.put("pid", 20).put("available", "true");
        assertThrows(
                IllegalArgumentException.class,
                () -> AgentCanCommands.command(SOURCE, root.toString()));
    }
}
