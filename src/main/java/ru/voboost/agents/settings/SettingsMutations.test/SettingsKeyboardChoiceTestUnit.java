package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.SectionSpec;

final class SettingsKeyboardChoiceTestUnit {
    @Test
    void failedNeighborYieldsToSavedAlternativeInBothDirections() throws Exception {
        for (String selected : new String[] {"keyboard-en", "keyboard-ru"}) {
            try (Session session = new Session(selected)) {
                session.failNeighbor = true;
                assertFalse(SettingsMutations.submit("checkbox", session.neighbor + ":true"));
                assertTrue(session.checked(session.neighbor));
                session.terminals.drainPermits();
                assertTrue(SettingsMutations.submit("checkbox", selected + ":true"));
                session.awaitSelected();
                assertTrue(session.checked(selected));
                SettingsMutations.readDesired("checkbox", session.neighbor);
                session.awaitTerminal();
                assertFalse(
                        session.checked(session.neighbor),
                        "saved alternative must release older failed input");
                assertTrue(session.checked(selected));
                assertFalse(SettingsMutations.PENDING_ROW.hasFailure());
                // A reopened host starts from authoritative owner reads, not retained local
                // choices.
                SettingsMutations.clearForTest();
                session.terminals.drainPermits();
                SettingsMutations.readDesired("checkbox", selected);
                SettingsMutations.readDesired("checkbox", session.neighbor);
                session.awaitTerminal();
                session.awaitTerminal();
                assertTrue(session.checked(selected));
                assertFalse(session.checked(session.neighbor));
                assertFalse(session.uiChecked(session.neighbor));
                assertTrue(session.uiChecked(selected));
            }
        }
    }

    @Test
    void newerConflictingEditKeepsItsFenceInBothDirections() throws Exception {
        for (String selected : new String[] {"keyboard-en", "keyboard-ru"}) {
            try (Session session = new Session(selected)) {
                session.holdSelected = true;
                assertTrue(SettingsMutations.submit("checkbox", selected + ":true"));
                assertTrue(SettingsMutations.submit("checkbox", session.neighbor + ":true"));
                assertFalse(
                        session.checked(selected),
                        "latest pending choice excludes earlier keyboard immediately");
                assertTrue(session.checked(session.neighbor));
                session.receipts.put(
                        session.selectedRequest,
                        session.receipt(session.selectedRequest, selected, true));
                session.awaitSelected();
                assertTrue(SettingsMutations.inFlight("checkbox", session.neighbor + ":true"));
                assertTrue(session.checked(session.neighbor));
            }
        }
    }

    @Test
    void staleConflictReceiptAndOwnerReadCannotResurrectEarlierChoice() {
        for (String selected : new String[] {"keyboard-en", "keyboard-ru"}) {
            String neighbor = "keyboard-en".equals(selected) ? "keyboard-ru" : "keyboard-en";
            SettingsPendingCheckbox pending = new SettingsPendingCheckbox();
            long old = pending.begin(neighbor, "checkbox/" + neighbor + ":true");
            long latest = pending.begin(selected, "checkbox/" + selected + ":true");
            assertTrue(pending.saved(latest, selected, 2L, true));
            pending.supersedeConflictingChoices(
                    latest, 2L, java.util.Collections.singletonList(neighbor));
            assertFalse(pending.saved(old, neighbor, 1L, true));
            long staleRead = pending.beginRead(neighbor, "checkbox/" + neighbor + ":");
            assertFalse(pending.saved(staleRead, neighbor, 1L, true));
            pending.complete(staleRead, true);
            assertFalse(pending.choice(neighbor, false, 1L));
            long currentRead = pending.beginRead(neighbor, "checkbox/" + neighbor + ":");
            assertTrue(pending.saved(currentRead, neighbor, 2L, false));
            assertFalse(pending.choice(neighbor, true, 1L));
        }
    }

    @Test
    void newerFailedConflictingEditSurvivesOlderSavedReceiptInBothDirections() throws Exception {
        for (String selected : new String[] {"keyboard-en", "keyboard-ru"}) {
            try (Session session = new Session(selected)) {
                session.holdSelected = true;
                assertTrue(SettingsMutations.submit("checkbox", selected + ":true"));
                session.failNeighbor = true;
                assertFalse(SettingsMutations.submit("checkbox", session.neighbor + ":true"));
                assertFalse(
                        session.checked(selected),
                        "failed delivery must not roll back the latest selection");
                session.receipts.put(
                        session.selectedRequest,
                        session.receipt(session.selectedRequest, selected, true));
                session.awaitSelected();
                assertTrue(session.checked(session.neighbor));
                assertTrue(SettingsMutations.PENDING_ROW.hasFailure());
            }
        }
    }

    private static final class Session implements AutoCloseable {
        final String selected;
        final String neighbor;
        final Map<Long, String> receipts = new ConcurrentHashMap<>();
        final Semaphore terminals = new Semaphore(0);
        final SettingsPanelModel model;
        final SettingsMutations.Listener listener;
        volatile long selectedRequest;
        volatile boolean failNeighbor;
        volatile boolean holdSelected;

        Session(String selected) throws Exception {
            this.selected = selected;
            neighbor = "keyboard-en".equals(selected) ? "keyboard-ru" : "keyboard-en";
            SettingsMutations.clearForTest();
            AgentProfile projection = projection();
            AgentProfileState.publish(projection);
            model = SettingsPanelModel.fromProjection(projection);
            listener =
                    new SettingsMutations.Listener() {
                        @Override
                        public void onMutationTerminal() {
                            terminals.release();
                        }
                    };
            SettingsMutations.addTerminalListener(listener);
            SettingsMutations.installSeams(
                    new SettingsMutations.Clock() {
                        @Override
                        public long now() {
                            return 0L;
                        }
                    },
                    new SettingsMutations.AckTransport() {
                        @Override
                        public String poll(long id) {
                            return receipts.remove(id);
                        }
                    });
            AgentEvents.installNativeBridge(
                    new AgentEvents.NativeBridge() {
                        @Override
                        public void emit(long id, String source, String type, String payload) {
                            if ("desired-read".equals(type)) {
                                try {
                                    String agent =
                                            new JSONObject(payload.substring("field:".length()))
                                                    .getString("agent");
                                    receipts.put(
                                            id,
                                            receipt(
                                                    id,
                                                    agent,
                                                    agent.equals(Session.this.selected)));
                                } catch (Exception failure) {
                                    throw new AssertionError(failure);
                                }
                            } else if (payload.equals(Session.this.selected + ":true")) {
                                selectedRequest = id;
                                if (!holdSelected)
                                    receipts.put(id, receipt(id, Session.this.selected, true));
                            } else if (failNeighbor) {
                                throw new IllegalStateException("unavailable transport");
                            }
                        }

                        @Override
                        public String takeMutationAck(long id) {
                            fail("Saved must not depend on applied snapshots");
                            return null;
                        }
                    });
        }

        boolean checked(String id) {
            return SettingsMutations.PENDING_ROW.choice(id, false, 1L);
        }

        boolean uiChecked(String id) {
            for (SectionSpec section :
                    SettingsPanelSpec.panelFor(model, new SettingsUninstall()).sections()) {
                for (Field field : section.fields()) {
                    if (field instanceof CheckboxSpec && id.equals(((CheckboxSpec) field).key())) {
                        return ((CheckboxSpec) field).checked();
                    }
                }
            }
            throw new AssertionError("missing checkbox " + id);
        }

        void awaitSelected() throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (SettingsMutations.inFlight("checkbox", selected + ":true")) {
                long remaining = deadline - System.nanoTime();
                assertTrue(remaining > 0 && terminals.tryAcquire(remaining, TimeUnit.NANOSECONDS));
            }
            terminals.drainPermits();
        }

        void awaitTerminal() throws Exception {
            assertTrue(terminals.tryAcquire(2, TimeUnit.SECONDS), "receipt must complete");
        }

        String receipt(long id, String agent, boolean value) {
            return "{\"requestId\":"
                    + id
                    + ",\"userRevision\":2,\"disposition\":\"saved\",\"field\":{\"kind\":\"enabled\",\"agent\":\""
                    + agent
                    + "\"},\"value\":"
                    + value
                    + "}";
        }

        @Override
        public void close() {
            SettingsMutations.removeTerminalListener(listener);
            SettingsMutations.clearForTest();
            AgentProfileState.clear();
            AgentEvents.installNativeBridge(null);
            SettingsMutations.installSeams(
                    new SettingsMutations.Clock() {
                        @Override
                        public long now() {
                            return System.nanoTime() / 1_000_000L;
                        }
                    },
                    new SettingsMutations.AckTransport() {
                        @Override
                        public String poll(long id) {
                            return AgentEvents.takeSaved(id);
                        }
                    });
        }
    }

    private static AgentProfile projection() throws Exception {
        JSONArray entries = new JSONArray();
        for (String id : new String[] {"keyboard-en", "keyboard-ru"}) {
            String other = "keyboard-en".equals(id) ? "keyboard-ru" : "keyboard-en";
            entries.put(
                    new JSONObject()
                            .put("id", id)
                            .put("category", "interface")
                            .put("status", "stable")
                            .put("order", entries.length())
                            .put("applicability", "supported")
                            .put("title", new JSONObject().put("en", id).put("ru", id))
                            .put("description", new JSONObject().put("en", id).put("ru", id))
                            .put(
                                    "activation",
                                    new JSONObject().put("type", "checkbox").put("default", false))
                            .put("disables", new JSONArray().put(other))
                            .put("options", new JSONArray())
                            .put("values", new JSONObject().put("enabled", false)));
        }
        return AgentProfile.fromConfirmedSnapshot(
                new JSONObject()
                        .put("documentGeneration", 1)
                        .put(
                                "profile",
                                new JSONObject()
                                        .put("startup", "interface")
                                        .put("entries", entries))
                        .toString());
    }
}
