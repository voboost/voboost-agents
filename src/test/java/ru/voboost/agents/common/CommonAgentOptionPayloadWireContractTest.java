package ru.voboost.agents.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.settings.SettingsMenuPolicy;

/**
 * review-069 R7 wire contract: the option E-line body is ONE string built
 * in ONE place. The Settings panel radio rows and every agent's own
 * canonical submitter route through {@link CommonAgentOptionPayload}; this test
 * pins both entry points to the exact daemon-facing format
 * {@code agent-id/option-key:value} so a per-agent drift (different
 * separators, different token discipline) cannot compile silently.
 */
class CommonAgentOptionPayloadWireContractTest {

    @Test
    void settingsAndAgentEntryPointsProduceTheIdenticalWireBody() {
        String fromCommon =
                CommonAgentOptionPayload.optionPayload(
                        "vehicle-drive-outing", "exit-target", "home");
        String fromSettingsFacade =
                SettingsMenuPolicy.optionPayload("vehicle-drive-outing", "exit-target", "home");
        assertEquals("vehicle-drive-outing/exit-target:home", fromCommon);
        assertEquals(fromCommon, fromSettingsFacade, "facade and shared helper must agree");
    }

    private static Executable payloadCall(
            final String agentId, final String key, final String value) {
        return new Executable() {
            @Override
            public void execute() {
                CommonAgentOptionPayload.optionPayload(agentId, key, value);
            }
        };
    }

    @Test
    void tokenDisciplineIsSharedNotPerCallSite() {
        assertThrows(
                IllegalArgumentException.class,
                payloadCall("agent id", "k", "v"),
                "spaces are not slug tokens");
        assertThrows(
                IllegalArgumentException.class,
                payloadCall("a", "k/", "v"),
                "payload separator inside a token is ambiguous");
        assertThrows(
                IllegalArgumentException.class,
                payloadCall("a", "k", "v:"),
                "value separator inside a token is ambiguous");
        assertThrows(IllegalArgumentException.class, payloadCall(null, "k", "v"), "null agent id");
        assertThrows(IllegalArgumentException.class, payloadCall("a", "", "v"), "empty option key");
        String longToken = new String(new char[129]).replace('\0', 'a');
        assertThrows(
                IllegalArgumentException.class,
                payloadCall(longToken, "k", "v"),
                "over-128 token rejected");
        assertEquals("a-b-1/c-2:x", CommonAgentOptionPayload.optionPayload("a-b-1", "c-2", "x"));
    }
}
