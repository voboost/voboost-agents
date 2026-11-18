package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.ui.Events;
import ru.voboost.ui.Registration;
import ru.voboost.ui.UninstallCopy;

/**
 * JVM tests of the customer-side uninstall state machine: the button click
 * reserves the one-shot gate and publishes exactly one bus request, terminal
 * results update busy state, cancel and delivery failure reopen the
 * gate, and an accepted request latches started for the panel lifetime.
 */
class SettingsUninstallTest {

    @Test
    void deliveryFailureUsesTransientNotificationAndLeavesDescriptionStable() {
        List<String> notifications = new ArrayList<>();
        Registration tap = Events.get().on("ui-qinggan", "toast", notifications::add);
        try {
            SettingsUninstall uninstall = new SettingsUninstall();
            uninstall.onClick();
            uninstall.onResult("confirmed");
            assertTrue(uninstall.busy());
            uninstall.onResult("unavailable");
            uninstall.onResult("unavailable");
            assertFalse(uninstall.busy());
            assertEquals(1, notifications.size());
            assertEquals(
                    UninstallCopy.retryableError(ru.voboost.ui.SystemLanguage.current()),
                    notifications.get(0));
            assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
        } finally {
            tap.close();
        }
    }

    private final List<String> requests = new ArrayList<>();
    private Registration requestTap;

    @BeforeEach
    void tapRequestBus() {
        requests.clear();
        requestTap =
                Events.get()
                        .on(
                                SettingsUninstall.REQUEST_OWNER,
                                SettingsUninstall.REQUEST_KEY,
                                new java.util.function.Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        requests.add(value);
                                    }
                                });
    }

    @AfterEach
    void untap() {
        requestTap.close();
    }

    @Test
    void clickReservesTheGateAndPublishesExactlyOneRequest() {
        SettingsUninstall uninstall = new SettingsUninstall();
        assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
        uninstall.onClick();
        assertEquals(1, requests.size());
        assertEquals("request", requests.get(0));
        assertEquals(UninstallCopy.description("ru"), uninstall.description("ru"));
        // One-shot: a second click while awaiting publishes nothing.
        uninstall.onClick();
        assertEquals(1, requests.size());
    }

    @Test
    void acceptedOrBusyLatchesStartedForThePanelLifetime() {
        SettingsUninstall uninstall = new SettingsUninstall();
        uninstall.onClick();
        uninstall.onResult("busy");
        assertTrue(uninstall.started());
        assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
        // Everything after the latch is ignored, including cancel.
        uninstall.onResult("cancelled");
        assertTrue(uninstall.started());
        uninstall.onClick();
        assertEquals(1, requests.size());
    }

    @Test
    void cancelReopensTheGateAndReturnsTheIdleDescription() {
        SettingsUninstall uninstall = new SettingsUninstall();
        uninstall.onClick();
        uninstall.onResult("cancelled");
        assertFalse(uninstall.started());
        assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
        // A retry after cancel publishes a fresh request.
        uninstall.onClick();
        assertEquals(2, requests.size());
    }

    @Test
    void deliveryFailureKeepsTheRetryableStatusAndReopensTheGate() {
        SettingsUninstall uninstall = new SettingsUninstall();
        uninstall.onClick();
        uninstall.onResult("unavailable");
        assertEquals(UninstallCopy.description("ru"), uninstall.description("ru"));
        assertFalse(uninstall.started());
        uninstall.onClick();
        assertEquals(2, requests.size());
        assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
        // wrong-peer is equally undelivered: retry stays possible.
        uninstall.onResult("wrong-peer");
        assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
    }

    @Test
    void progressStartsOnlyAfterConfirmationAndFailureRestoresClickableLabel() {
        SettingsUninstall uninstall = new SettingsUninstall();
        assertFalse(uninstall.busy());
        uninstall.onClick();
        assertFalse(uninstall.busy());
        uninstall.onResult("confirmed");
        assertTrue(uninstall.busy());
        assertFalse(uninstall.started());
        uninstall.onClick();
        assertEquals(1, requests.size());
        uninstall.onResult("unavailable");
        assertFalse(uninstall.busy());
        uninstall.onClick();
        assertEquals(2, requests.size());
        uninstall.onResult("confirmed");
        uninstall.onResult("accepted");
        assertTrue(uninstall.busy());
        assertTrue(uninstall.started());
    }

    @Test
    void unknownResultValuesFailClosedIntoTheRetryableState() {
        SettingsUninstall uninstall = new SettingsUninstall();
        uninstall.onClick();
        uninstall.onResult("garbage");
        assertEquals(UninstallCopy.description("en"), uninstall.description("en"));
        assertFalse(uninstall.started());
    }
}
