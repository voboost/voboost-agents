package ru.voboost.agents.settings.engineeringmenu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsEngineeringMenuPolicyTest {
    private final SettingsEngineeringMenuPolicy policy = new SettingsEngineeringMenuPolicy();

    @Test
    void onlyExactEmptyEnabledConfigIsAccepted() {
        assertTrue(SettingsEngineeringMenuPolicy.acceptsConfig(true, "{}"));
        assertTrue(SettingsEngineeringMenuPolicy.acceptsConfig(true, "{ }"));
        assertFalse(SettingsEngineeringMenuPolicy.acceptsConfig(false, "{}"));
        assertFalse(SettingsEngineeringMenuPolicy.acceptsConfig(true, null));
        assertFalse(SettingsEngineeringMenuPolicy.acceptsConfig(true, "[]"));
        assertFalse(SettingsEngineeringMenuPolicy.acceptsConfig(true, "{\"enabled\":true}"));
        assertFalse(SettingsEngineeringMenuPolicy.acceptsConfig(true, "{\"x\":null}"));
        assertFalse(SettingsEngineeringMenuPolicy.acceptsConfig(true, "{\"x\":{}}"));
    }

    @Test
    void typeOneAndTwoOpenOnlyTheirDestinationAndSuppressOverlay() {
        FakeDestination hardware = new FakeDestination(1, true);
        SettingsEngineeringMenuPolicy.Result hardwareResult = policy.apply(true, true, hardware);
        assertTrue(hardwareResult.suppressOriginal);
        assertEquals("type-1-opened", hardwareResult.outcome);
        assertEquals(1, hardware.hardwareOpens);
        assertEquals(0, hardware.clientOpens);

        FakeDestination client = new FakeDestination(2, true);
        SettingsEngineeringMenuPolicy.Result clientResult = policy.apply(true, true, client);
        assertTrue(clientResult.suppressOriginal);
        assertEquals("type-2-opened", clientResult.outcome);
        assertEquals(0, client.hardwareOpens);
        assertEquals(1, client.clientOpens);
    }

    @Test
    void typeZeroThreeAndFutureTypesAreExactPassThrough() {
        for (int type : new int[] {0, 3, -1, 4, Integer.MAX_VALUE}) {
            FakeDestination destination = new FakeDestination(type, true);
            SettingsEngineeringMenuPolicy.Result result = policy.apply(true, true, destination);
            assertFalse(result.suppressOriginal, String.valueOf(type));
            assertEquals("type-pass-through", result.outcome, String.valueOf(type));
            assertNull(result.terminalReason, String.valueOf(type));
            assertEquals(0, destination.hardwareOpens + destination.clientOpens);
        }
    }

    @Test
    void unavailableActivityPreservesOverlayAndRemainsNonterminal() {
        FakeDestination destination = new FakeDestination(1, false);
        SettingsEngineeringMenuPolicy.Result result = policy.apply(true, true, destination);

        assertFalse(result.suppressOriginal);
        assertEquals("destination-unavailable", result.outcome);
        assertNull(result.terminalReason);
        assertEquals(0, destination.hardwareOpens);
    }

    @Test
    void failedDestinationPreservesOverlayAndArmsTerminalFailure() {
        FakeDestination destination = new FakeDestination(2, true);
        destination.throwOnOpen = true;
        SettingsEngineeringMenuPolicy.Result result = policy.apply(true, true, destination);

        assertFalse(result.suppressOriginal);
        assertEquals("original-fallback", result.outcome);
        assertEquals("destination-invoke-failed", result.terminalReason);
    }

    @Test
    void stoppedAndUnexpectedThreadCallbacksPassThrough() {
        FakeDestination stopped = new FakeDestination(1, true);
        SettingsEngineeringMenuPolicy.Result stoppedResult = policy.apply(false, true, stopped);
        assertFalse(stoppedResult.suppressOriginal);
        assertNull(stoppedResult.terminalReason);
        assertEquals(0, stopped.hardwareOpens);

        FakeDestination wrongThread = new FakeDestination(1, true);
        SettingsEngineeringMenuPolicy.Result threadResult = policy.apply(true, false, wrongThread);
        assertFalse(threadResult.suppressOriginal);
        assertEquals("unexpected-thread", threadResult.terminalReason);
        assertEquals(0, wrongThread.hardwareOpens);
    }

    @Test
    void nullDestinationPassesThroughWithoutInvokingAnything() {
        SettingsEngineeringMenuPolicy.Result result = policy.apply(true, true, null);
        assertFalse(result.suppressOriginal);
        assertEquals("destination-unavailable", result.outcome);
        assertNull(result.terminalReason);
    }

    private static final class FakeDestination
            implements SettingsEngineeringMenuPolicy.Destination {
        final int type;
        final boolean available;
        int hardwareOpens;
        int clientOpens;
        boolean throwOnOpen;

        FakeDestination(int type, boolean available) {
            this.type = type;
            this.available = available;
        }

        @Override
        public int validationType() {
            return type;
        }

        @Override
        public boolean activityAvailable() {
            return available;
        }

        @Override
        public void openHardware() throws Exception {
            if (throwOnOpen) throw new Exception("hardware-failed");
            hardwareOpens++;
        }

        @Override
        public void openClient() throws Exception {
            if (throwOnOpen) throw new Exception("client-failed");
            clientOpens++;
        }
    }
}
