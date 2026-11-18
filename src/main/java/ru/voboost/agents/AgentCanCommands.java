package ru.voboost.agents;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Objects;
import java.util.Set;

import org.json.JSONException;
import org.json.JSONObject;

/** Closed semantic commands; only the daemon chooses vehicle state and restoration policy. */
public final class AgentCanCommands {
    private static final int MAX_BYTES = 4096;

    private AgentCanCommands() {}

    public enum Phase {
        OFFERED,
        EXECUTE,
        CANCELLED
    }

    public enum Result {
        ACCEPTED,
        CANCELLED,
        FAILED,
        UNKNOWN
    }

    /** One immutable daemon-issued command, independent of event delivery retries. */
    public static final class Identity {
        public final String ownerSession, bootId, source, state;
        public final long commandId, revision;
        public final int value;

        private Identity(JSONObject object) throws JSONException {
            fields(
                    object,
                    "ownerSession",
                    "bootId",
                    "source",
                    "commandId",
                    "revision",
                    "state",
                    "value");
            ownerSession = text(object.get("ownerSession"));
            bootId = text(object.get("bootId"));
            source = text(object.get("source"));
            state = text(object.get("state"));
            commandId = positive(object.get("commandId"));
            revision = positive(object.get("revision"));
            long observed = integer(object.get("value"));
            if (!ownerSession.matches("[0-9a-f]{32}")
                    || !bootId.matches(
                            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                    || !source.matches("[a-z0-9][a-z0-9-]{0,95}")
                    || !state.matches("[A-Z][A-Z0-9_]{0,95}")
                    || observed < 0
                    || observed > 255) {
                throw invalid();
            }
            value = (int) observed;
        }

        JSONObject json() throws JSONException {
            return new JSONObject()
                    .put("ownerSession", ownerSession)
                    .put("bootId", bootId)
                    .put("source", source)
                    .put("commandId", commandId)
                    .put("revision", revision)
                    .put("state", state)
                    .put("value", value);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Identity)) return false;
            Identity that = (Identity) other;
            return commandId == that.commandId
                    && revision == that.revision
                    && value == that.value
                    && ownerSession.equals(that.ownerSession)
                    && bootId.equals(that.bootId)
                    && source.equals(that.source)
                    && state.equals(that.state);
        }

        @Override
        public int hashCode() {
            return Objects.hash(ownerSession, bootId, source, commandId, revision, state, value);
        }
    }

    public static final class Command {
        public final Identity identity;
        public final Phase phase;

        private Command(JSONObject object) throws JSONException {
            fields(object, "schemaVersion", "identity", "phase");
            if (integer(object.get("schemaVersion")) != 1) throw invalid();
            identity = new Identity(object.getJSONObject("identity"));
            String phase = text(object.get("phase"));
            if ("offered".equals(phase)) this.phase = Phase.OFFERED;
            else if ("execute".equals(phase)) this.phase = Phase.EXECUTE;
            else if ("cancelled".equals(phase)) this.phase = Phase.CANCELLED;
            else throw invalid();
        }
    }

    /** Local JNI snapshots, not synchronous owner IPC or proof that the vehicle applied a command. */
    public interface Channel {
        long epoch();

        String take(String source);

        String peek(String source);

        boolean ready(String source, boolean available);

        boolean observe(String source, int acc, String state, int value, long sampledBootMs);

        boolean report(Identity identity, String operation);
    }

    public static Channel channel() {
        return new Channel() {
            @Override
            public long epoch() {
                return AgentEvents.vehicleCommandTransportEpoch();
            }

            @Override
            public String take(String source) {
                return AgentEvents.takeVehicleCommand(source);
            }

            @Override
            public String peek(String source) {
                return AgentEvents.peekVehicleCommand(source);
            }

            @Override
            public boolean ready(String source, boolean available) {
                try {
                    String event =
                            new JSONObject()
                                    .put("operation", "ready")
                                    .put("available", available)
                                    .toString();
                    return AgentEvents.emitVehicleCommand(source, event) > 0;
                } catch (JSONException failure) {
                    throw new IllegalStateException(failure);
                }
            }

            @Override
            public boolean observe(
                    String source, int acc, String state, int value, long sampledBootMs) {
                try {
                    JSONObject observation =
                            new JSONObject()
                                    .put("acc", acc)
                                    .put("state", state)
                                    .put("value", value)
                                    .put("sampledBootMs", sampledBootMs);
                    return AgentEvents.emitVehicleCommand(
                                    source,
                                    new JSONObject()
                                            .put("operation", "observe")
                                            .put("observation", observation)
                                            .toString())
                            > 0;
                } catch (JSONException failure) {
                    throw new IllegalStateException(failure);
                }
            }

            @Override
            public boolean report(Identity identity, String operation) {
                if (!new HashSet<>(
                                Arrays.asList(
                                        "claim", "accepted", "cancelled", "failed", "unknown"))
                        .contains(operation)) throw invalid();
                try {
                    String event =
                            new JSONObject()
                                    .put("operation", operation)
                                    .put("identity", identity.json())
                                    .toString();
                    return AgentEvents.emitVehicleCommand(identity.source, event) > 0;
                } catch (JSONException failure) {
                    throw new IllegalStateException(failure);
                }
            }
        };
    }

    /** Returns a command only from its exact source-bound command outcome; null means no grant. */
    public static Command command(String source, String raw) {
        if (raw == null) return null;
        try {
            JSONObject outcome = object(raw);
            String status = text(outcome.get("status"));
            if ("unavailable".equals(status)) {
                fields(outcome, "status");
                return null;
            }
            if ("native-vehicle-observed".equals(status)) {
                fields(outcome, "status", "source", "bootId");
                if (!source.equals(text(outcome.get("source")))
                        || !text(outcome.get("bootId"))
                                .matches(
                                        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
                    throw invalid();
                return null;
            }
            if ("native-command".equals(status)) {
                fields(outcome, "status", "source", "command");
                if (!source.equals(outcome.get("source"))) throw invalid();
                if (outcome.get("command") == JSONObject.NULL) return null;
                Command command = new Command(outcome.getJSONObject("command"));
                if (!source.equals(command.identity.source)) throw invalid();
                return command;
            }
            if ("native-transport-registered".equals(status)) {
                fields(outcome, "status", "receipt");
                JSONObject receipt = outcome.getJSONObject("receipt");
                fields(
                        receipt,
                        "ownerSession",
                        "bootId",
                        "source",
                        "pid",
                        "endpointEpoch",
                        "available");
                if (!source.equals(receipt.get("source"))
                        || !text(receipt.get("ownerSession")).matches("[0-9a-f]{32}")
                        || !text(receipt.get("bootId"))
                                .matches(
                                        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                        || positive(receipt.get("pid")) <= 1
                        || positive(receipt.get("pid")) > Integer.MAX_VALUE
                        || positive(receipt.get("endpointEpoch")) <= 0
                        || !(receipt.get("available") instanceof Boolean)) throw invalid();
                return null;
            }
            if ("native-command-reported".equals(status)) {
                fields(outcome, "status", "identity", "result");
                Identity identity = new Identity(outcome.getJSONObject("identity"));
                if (!source.equals(identity.source)
                        || !new HashSet<>(
                                        Arrays.asList("accepted", "cancelled", "failed", "unknown"))
                                .contains(text(outcome.get("result")))) throw invalid();
                return null;
            }
            throw invalid();
        } catch (JSONException failure) {
            throw new IllegalArgumentException("can-command-envelope-invalid", failure);
        }
    }

    static boolean current(Channel channel, String source, Identity identity) {
        if (channel.epoch() == 0) return false;
        Command command = command(source, channel.peek(source));
        return command != null
                && command.phase == Phase.EXECUTE
                && command.identity.equals(identity);
    }

    private static JSONObject object(String raw) throws JSONException {
        if (raw.isEmpty() || raw.length() > MAX_BYTES) throw invalid();
        AgentJsonValidator.validate(raw);
        return new JSONObject(raw);
    }

    private static void fields(JSONObject object, String... expected) {
        Set<String> actual = new HashSet<>();
        Iterator<String> names = object.keys();
        while (names.hasNext()) actual.add(names.next());
        if (!actual.equals(new HashSet<>(Arrays.asList(expected)))) throw invalid();
    }

    private static String text(Object value) {
        if (!(value instanceof String)) throw invalid();
        return (String) value;
    }

    private static long integer(Object value) {
        if (!(value instanceof Integer) && !(value instanceof Long)) throw invalid();
        return ((Number) value).longValue();
    }

    private static long positive(Object value) {
        long result = integer(value);
        if (result <= 0) throw invalid();
        return result;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("can-command-envelope-invalid");
    }
}
