package ru.voboost.agents.settings.engineeringmenu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;

class SettingsEngineeringMenuOwnershipTest {
    @Test
    void seamIsExclusiveToTheSettingsEngineeringMenuAgent() {
        assertNull(
                SettingsEngineeringMenuOwnership.conflictReason(
                        SettingsEngineeringMenuOwnership.AGENT_ID,
                        SettingsEngineeringMenuOwnership.SEAM));
        assertEquals(
                SettingsEngineeringMenuOwnership.CONFLICT_REASON,
                SettingsEngineeringMenuOwnership.conflictReason(
                        "future-validation-agent", SettingsEngineeringMenuOwnership.SEAM));
        assertNull(
                SettingsEngineeringMenuOwnership.conflictReason(
                        "future-validation-agent", "another-process::Other.method()V"));
    }

    @Test
    void nonInstalledHandleRollsBackAndNeverEnablesCallbacks() {
        SettingsEngineeringMenuOwnership ownership = new SettingsEngineeringMenuOwnership();
        FakeUnhook handle = new FakeUnhook(false);

        assertFalse(ownership.install(handle));
        assertEquals(1, handle.unhookCalls);
        assertFalse(ownership.callbackEnabled());
        assertFalse(ownership.ownsHook());
    }

    @Test
    void releaseArmsPassThroughBeforeIdempotentUnhook() {
        SettingsEngineeringMenuOwnership ownership = new SettingsEngineeringMenuOwnership();
        FakeUnhook handle = new FakeUnhook(true);

        assertTrue(ownership.install(handle));
        assertTrue(ownership.callbackEnabled());
        ownership.armPassThrough();
        assertFalse(ownership.callbackEnabled());
        assertTrue(ownership.release());
        assertTrue(ownership.release());
        assertEquals(1, handle.unhookCalls);
        assertFalse(ownership.ownsHook());
    }

    @Test
    void failedUnhookRetainsCleanupOwnershipForRetry() {
        SettingsEngineeringMenuOwnership ownership = new SettingsEngineeringMenuOwnership();
        FakeUnhook handle = new FakeUnhook(true);
        handle.throwOnce = true;
        assertTrue(ownership.install(handle));

        assertFalse(ownership.release());
        assertFalse(ownership.callbackEnabled());
        assertTrue(ownership.ownsHook());
        assertTrue(ownership.release());
        assertEquals(2, handle.unhookCalls);
        assertFalse(ownership.ownsHook());
    }

    @Test
    void secondInstallCannotCreateACompetingHook() {
        SettingsEngineeringMenuOwnership ownership = new SettingsEngineeringMenuOwnership();
        assertTrue(ownership.install(new FakeUnhook(true)));
        final FakeUnhook competing = new FakeUnhook(true);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        ownership.install(competing);
                    }
                });
        assertFalse(competing.installed());
        assertEquals(1, competing.unhookCalls);
    }

    private static final class FakeUnhook implements HookHandle {
        boolean installed;
        int unhookCalls;
        boolean throwOnce;

        FakeUnhook(boolean installed) {
            this.installed = installed;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            unhookCalls++;
            if (throwOnce) {
                throwOnce = false;
                throw new IllegalStateException("unhook-failed");
            }
            installed = false;
        }
    }
}
