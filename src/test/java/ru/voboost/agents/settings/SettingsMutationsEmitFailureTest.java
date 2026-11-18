package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.Events;
import ru.voboost.ui.Registration;

/**
 * JVM surface of the settings mutation channel: on a bare JVM the agent pipe is absent, so an emit
 * retains the user's checkbox choice and records a visible failure without registering a pending
 * request.
 */
class SettingsMutationsEmitFailureTest {

    @Test
    void submitFailsClosedWithoutPendingAndRecordsFailureWithoutTheAgentPipe() throws Exception {
        drainPending(); // any leftovers from a previous run
        SettingsMutations.clearForTest();
        SettingsMutations.submit("checkbox", "agent-a:true");

        // emit on JVM is native-absent -> requestId < 0 -> no pending row.
        assertEquals(true, pendingIsEmpty());
        assertEquals(true, SettingsMutations.PENDING_ROW.hasFailure());
        assertEquals(true, SettingsMutations.PENDING_ROW.choice("agent-a", false));
        SettingsMutations.clearForTest();
    }

    @Test
    void rejectedStartupWriteUsesToastAndLeavesConfirmedValue() {
        SettingsMutations.clearForTest();
        final List<String> notices = new ArrayList<>();
        Registration registration =
                Events.get()
                        .on(
                                "ui-qinggan",
                                "toast",
                                new java.util.function.Consumer<String>() {
                                    @Override
                                    public void accept(String text) {
                                        notices.add(text);
                                    }
                                });
        try {
            assertEquals(false, SettingsMutations.submit("radio", "voboost-startup:none"));
            assertEquals(
                    "interface",
                    SettingsMutations.pendingRadioValue("voboost-startup", "interface"));
            assertEquals(1, notices.size());
            assertEquals(
                    "Startup mode: save setting — the request could not be sent to the service. Try"
                            + " again.",
                    notices.get(0));
        } finally {
            registration.close();
            SettingsMutations.clearForTest();
        }
    }

    private static boolean pendingIsEmpty() throws Exception {
        java.lang.reflect.Field field = SettingsMutations.class.getDeclaredField("PENDING");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<Long, ?> pending = (Map<Long, ?>) field.get(null);
        return pending.isEmpty();
    }

    private static void drainPending() throws Exception {
        java.lang.reflect.Field field = SettingsMutations.class.getDeclaredField("PENDING");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<Long, ?> pending = (Map<Long, ?>) field.get(null);
        pending.clear();
    }
}
