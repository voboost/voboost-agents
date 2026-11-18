package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Panel;

class LauncherApplicationsPanelTest {
    @Test
    void completedPreferenceFailuresDoNotConsumeLiveQueueOrPreventFreshRetry() throws Exception {
        LauncherApplicationsAgent agent = new LauncherApplicationsAgent(() -> 123L);
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "context",
                ru.voboost.agents.AgentContext.create("launcher", new org.json.JSONObject()));
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.fresh", "Fresh", "installed"))));
        java.lang.reflect.Field field =
                LauncherApplicationsAgent.class.getDeclaredField("pendingPreferences");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, LauncherApplicationsAgent.PreferencePending> pending =
                (java.util.Map<String, LauncherApplicationsAgent.PreferencePending>)
                        field.get(agent);
        for (int index = 0; index < 16; index++) {
            LauncherApplicationsAgent.PreferencePending failed =
                    new LauncherApplicationsAgent.PreferencePending(index, 240, "fit", 0);
            failed.operation.completed = failed.operation.failed = true;
            pending.put("i.failed" + index, failed);
        }
        java.util.concurrent.atomic.AtomicInteger emitted =
                new java.util.concurrent.atomic.AtomicInteger();
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long request, String source, String type, String value) {
                        emitted.incrementAndGet();
                    }

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            java.lang.reflect.Method submit =
                    LauncherApplicationsAgent.class.getDeclaredMethod(
                            "submitPreference",
                            String.class,
                            int.class,
                            String.class,
                            String.class);
            submit.setAccessible(true);
            submit.invoke(agent, "i.fresh", 240, "fit", "densityDpi");
            assertEquals(1, emitted.get());
            assertFalse(pending.get("i.fresh").operation.completed);
            submit.invoke(agent, "i.failed0", 300, "fit", "densityDpi");
            assertEquals(2, emitted.get());
            assertFalse(pending.get("i.failed0").operation.completed);
            assertTrue(pending.get("i.failed1").operation.failed);
        } finally {
            agent.stop();
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void applicationsMountRequiresCurrentGenerationInventory() throws Exception {
        LauncherApplicationsAgent agent = new LauncherApplicationsAgent(() -> 123L);
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "context",
                ru.voboost.agents.AgentContext.create("launcher", new org.json.JSONObject()));
        java.lang.reflect.Method publish =
                LauncherApplicationsAgent.class.getDeclaredMethod("publish");
        publish.setAccessible(true);
        java.lang.reflect.Field registration =
                LauncherApplicationsAgent.class.getDeclaredField("registration");
        registration.setAccessible(true);
        try {
            publish.invoke(agent);
            assertNull(registration.get(agent));
            setAgent(
                    agent,
                    "inventory",
                    new LauncherApplicationsInventory.Snapshot(
                            "snapshot", 1, Collections.emptyList()));
            publish.invoke(agent);
            assertNotNull(registration.get(agent));
            setAgent(agent, "inventory", null);
            publish.invoke(agent);
            assertNull(registration.get(agent));
        } finally {
            agent.stop();
        }
    }

    @Test
    void pendingRadiosKeepDesiredValuesAcrossStaleConfigAndBlockAdditionalUiEvents() {
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "App", "installed")));
        java.util.Map<String, LauncherApplicationsAgent.PreferencePending> pending =
                new java.util.HashMap<>();
        pending.put(
                "i.app",
                new LauncherApplicationsAgent.PreferencePending(
                        1, 240, "fullscreen", Long.MAX_VALUE));
        final java.util.concurrent.atomic.AtomicInteger changes =
                new java.util.concurrent.atomic.AtomicInteger();
        LauncherApplicationsAgent.Selection selection =
                new LauncherApplicationsAgent.Selection() {
                    public void select(String id, boolean visible) {}

                    public void selectPreference(String id, int dpi, String mode) {
                        changes.incrementAndGet();
                    }

                    public void selectDensity(int dpi) {
                        changes.incrementAndGet();
                    }
                };
        for (int revision = 0; revision < 2; revision++) {
            Panel panel =
                    LauncherApplicationsAgent.panel(
                            inventory,
                            new LauncherAppsConfig(),
                            Collections.emptyMap(),
                            "en",
                            selection,
                            Collections.singleton("i.app"),
                            300,
                            pending);
            ru.voboost.ui.RadioSpec global =
                    (ru.voboost.ui.RadioSpec) panel.sections().get(0).fields().get(0);
            ru.voboost.ui.RadioSpec scale =
                    (ru.voboost.ui.RadioSpec) panel.sections().get(1).fields().get(1);
            ru.voboost.ui.RadioSpec mode =
                    (ru.voboost.ui.RadioSpec) panel.sections().get(1).fields().get(2);
            assertEquals("300", global.selected());
            assertEquals("240", scale.selected());
            assertEquals("fit", mode.selected());
            assertFalse(global.enabled());
            assertFalse(scale.enabled());
            assertFalse(mode.enabled());
            ru.voboost.ui.Registration registration =
                    ru.voboost.agents.AgentContext.create(
                                    "pending-radio-test", new org.json.JSONObject())
                            .ui()
                            .show("settings", "applications")
                            .panel(panel)
                            .publish();
            try {
                ru.voboost.ui.Events.get().emit("pending-radio-test", global.key(), "160");
                ru.voboost.ui.Events.get().emit("pending-radio-test", scale.key(), "160");
                ru.voboost.ui.Events.get().emit("pending-radio-test", mode.key(), "fit");
                assertEquals(0, changes.get());
                assertEquals("240", scale.selected());
                assertEquals("fit", mode.selected());
            } finally {
                registration.close();
            }
        }
        pending.clear();
        Panel complete =
                LauncherApplicationsAgent.panel(
                        inventory,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "en",
                        selection,
                        Collections.singleton("i.app"),
                        null,
                        pending);
        assertTrue(
                ((ru.voboost.ui.RadioSpec) complete.sections().get(0).fields().get(0)).enabled());
        assertTrue(
                ((ru.voboost.ui.RadioSpec) complete.sections().get(1).fields().get(1)).enabled());
        assertTrue(
                ((ru.voboost.ui.RadioSpec) complete.sections().get(1).fields().get(2)).enabled());
    }

    @Test
    void pendingGlobalDensityInvalidatesPublishedFingerprintWithoutConfigChange() throws Exception {
        LauncherApplicationsAgent agent =
                new LauncherApplicationsAgent(
                        new LauncherApplicationsAgent.Clock() {
                            public long now() {
                                return 123L;
                            }
                        });
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot("snapshot", 1, Collections.emptyList()));
        setAgent(
                agent,
                "context",
                ru.voboost.agents.AgentContext.create("launcher", new org.json.JSONObject()));
        java.lang.reflect.Method publish =
                LauncherApplicationsAgent.class.getDeclaredMethod("publish");
        publish.setAccessible(true);
        try {
            publish.invoke(agent);
            java.lang.reflect.Field fingerprint =
                    LauncherApplicationsAgent.class.getDeclaredField("rendered");
            fingerprint.setAccessible(true);
            Object previous = fingerprint.get(agent);
            setAgent(agent, "requestedDensity", 300);
            setAgent(
                    agent,
                    "pendingDensity",
                    new LauncherApplicationsAgent.Pending(1, true, Long.MAX_VALUE));
            publish.invoke(agent);
            assertNotEquals(previous, fingerprint.get(agent));
        } finally {
            agent.stop();
        }
    }

    @Test
    void splitSectionTimeoutNeverManufacturesFreshRequests() throws Exception {
        final LauncherApplicationsAgent agent =
                new LauncherApplicationsAgent(
                        new LauncherApplicationsAgent.Clock() {
                            public long now() {
                                return 123;
                            }
                        });
        setAgent(
                agent,
                "context",
                ru.voboost.agents.AgentContext.create("launcher", new org.json.JSONObject()));
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot("snapshot", 2, Collections.emptyList()));
        java.lang.reflect.Field field = LauncherApplicationsAgent.class.getDeclaredField("pending");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        final java.util.Map<String, LauncherApplicationsAgent.Pending> pending =
                (java.util.Map<String, LauncherApplicationsAgent.Pending>) field.get(agent);
        LauncherApplicationsAgent.Pending group =
                new LauncherApplicationsAgent.Pending(1, false, 0);
        group.sectionKind = "installed";
        for (int index = 0; index < 20; index++) pending.put("i.app" + index, group);
        java.lang.reflect.Method split =
                LauncherApplicationsAgent.class.getDeclaredMethod(
                        "splitSectionIntent", String.class);
        split.setAccessible(true);
        split.invoke(agent, "i.app0");
        LauncherApplicationsAgent.Pending newest =
                new LauncherApplicationsAgent.Pending(2, true, Long.MAX_VALUE);
        newest.identity = "i.app0";
        pending.put("i.app0", newest);
        final java.util.concurrent.atomic.AtomicInteger emitted =
                new java.util.concurrent.atomic.AtomicInteger();
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long id, String source, String type, String payload) {
                        emitted.incrementAndGet();
                    }

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            java.lang.reflect.Method poll =
                    LauncherApplicationsAgent.class.getDeclaredMethod("pollPending");
            poll.setAccessible(true);
            poll.invoke(agent);
            java.lang.reflect.Method active =
                    LauncherApplicationsAgent.class.getDeclaredMethod("activeVisibilityRequests");
            active.setAccessible(true);
            assertTrue(((Integer) active.invoke(agent)) <= 16);
            assertEquals(0, emitted.get());
            assertSame(newest, pending.get("i.app0"));
        } finally {
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void failedSectionRetryCannotOverwriteNewerIndividualIntent() throws Exception {
        final LauncherApplicationsAgent agent =
                new LauncherApplicationsAgent(
                        new LauncherApplicationsAgent.Clock() {
                            public long now() {
                                return 123;
                            }
                        });
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        2,
                        Arrays.asList(
                                new LauncherApplicationsInventory.Item("i.a", "A", "installed"),
                                new LauncherApplicationsInventory.Item("i.b", "B", "installed"))));
        java.lang.reflect.Field field = LauncherApplicationsAgent.class.getDeclaredField("pending");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        final java.util.Map<String, LauncherApplicationsAgent.Pending> pending =
                (java.util.Map<String, LauncherApplicationsAgent.Pending>) field.get(agent);
        LauncherApplicationsAgent.Pending group =
                new LauncherApplicationsAgent.Pending(1, false, 0);
        group.sectionKind = "installed";
        group.completed = true;
        group.failed = true;
        pending.put("i.a", group);
        pending.put("i.b", group);
        java.lang.reflect.Method split =
                LauncherApplicationsAgent.class.getDeclaredMethod(
                        "splitSectionIntent", String.class);
        split.setAccessible(true);
        split.invoke(agent, "i.a");
        LauncherApplicationsAgent.Pending latest =
                new LauncherApplicationsAgent.Pending(2, true, Long.MAX_VALUE);
        latest.identity = "i.a";
        pending.put("i.a", latest);
        final java.util.List<String> emitted = new java.util.ArrayList<>();
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long id, String source, String type, String payload) {
                        emitted.add(type + payload);
                    }

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            java.lang.reflect.Method poll =
                    LauncherApplicationsAgent.class.getDeclaredMethod("pollPending");
            poll.setAccessible(true);
            poll.invoke(agent);
            assertTrue(emitted.isEmpty());
            assertFalse(pending.get("i.b").visible);
            assertTrue(pending.get("i.b").completed);
            assertSame(latest, pending.get("i.a"));
        } finally {
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void slowRetriesRespectSameActiveRequestCeiling() throws Exception {
        final LauncherApplicationsAgent agent =
                new LauncherApplicationsAgent(
                        new LauncherApplicationsAgent.Clock() {
                            public long now() {
                                return 123;
                            }
                        });
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot("snapshot", 2, Collections.emptyList()));
        java.lang.reflect.Field field = LauncherApplicationsAgent.class.getDeclaredField("pending");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, LauncherApplicationsAgent.Pending> pending =
                (java.util.Map<String, LauncherApplicationsAgent.Pending>) field.get(agent);
        for (int index = 0; index < 16; index++)
            pending.put(
                    "i.active" + index,
                    new LauncherApplicationsAgent.Pending(index + 1, false, Long.MAX_VALUE));
        LauncherApplicationsAgent.Pending failed =
                new LauncherApplicationsAgent.Pending(30, false, 0);
        failed.identity = "i.failed";
        failed.completed = true;
        failed.failed = true;
        pending.put(failed.identity, failed);
        final java.util.concurrent.atomic.AtomicInteger emitted =
                new java.util.concurrent.atomic.AtomicInteger();
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long id, String source, String type, String payload) {
                        emitted.incrementAndGet();
                    }

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            java.lang.reflect.Method poll =
                    LauncherApplicationsAgent.class.getDeclaredMethod("pollPending");
            poll.setAccessible(true);
            poll.invoke(agent);
            assertEquals(0, emitted.get());
            assertTrue(failed.completed);
            pending.get("i.active0").completed = true;
            poll.invoke(agent);
            assertEquals(0, emitted.get());
            assertTrue(failed.completed);
        } finally {
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void onlyStrictlyNewerKnownGenerationSupersedesCompletedIntent() {
        LauncherApplicationsAgent.Pending operation =
                new LauncherApplicationsAgent.Pending(1, false, 100);
        operation.completedGeneration = 7;
        assertFalse(operation.supersededBy(8));
        operation.completed = true;
        assertFalse(operation.supersededBy(-1));
        assertFalse(operation.supersededBy(6));
        assertFalse(operation.supersededBy(7));
        assertTrue(operation.supersededBy(8));
        operation.failed = true;
        assertFalse(operation.supersededBy(8));
        operation.completedGeneration = -1;
        assertFalse(operation.supersededBy(8));
    }

    @Test
    void staleAcknowledgementCannotCompleteNewerIntent() throws Exception {
        final LauncherApplicationsAgent agent = new LauncherApplicationsAgent();
        java.lang.reflect.Field running =
                LauncherApplicationsAgent.class.getDeclaredField("running");
        running.setAccessible(true);
        running.set(agent, true);
        java.lang.reflect.Field field = LauncherApplicationsAgent.class.getDeclaredField("pending");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        final java.util.Map<String, LauncherApplicationsAgent.Pending> pending =
                (java.util.Map<String, LauncherApplicationsAgent.Pending>) field.get(agent);
        LauncherApplicationsAgent.Pending old =
                new LauncherApplicationsAgent.Pending(1, false, Long.MAX_VALUE);
        final LauncherApplicationsAgent.Pending newest =
                new LauncherApplicationsAgent.Pending(2, true, Long.MAX_VALUE);
        pending.put("i.app", old);
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long request, String source, String type, String payload) {}

                    public String takeMutationAck(long request) {
                        synchronized (agent) {
                            pending.put("i.app", newest);
                        }
                        return "invalid-old-ack";
                    }
                });
        try {
            java.lang.reflect.Method poll =
                    LauncherApplicationsAgent.class.getDeclaredMethod("pollPending");
            poll.setAccessible(true);
            poll.invoke(agent);
            assertSame(newest, pending.get("i.app"));
            assertFalse(newest.completed);
            assertTrue(newest.visible);
        } finally {
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void pendingAndCompletedLocalIntentSurvivesStaleConfigWithoutRollback() {
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "App", "installed")));
        java.util.Map<String, LauncherApplicationsAgent.Pending> pending =
                new java.util.HashMap<>();
        LauncherApplicationsAgent.Pending operation =
                new LauncherApplicationsAgent.Pending(10, false, 100);
        pending.put("i.app", operation);
        LauncherApplicationsAgent.Selection selection =
                new LauncherApplicationsAgent.Selection() {
                    public void select(String id, boolean visible) {}
                };
        Panel busy =
                LauncherApplicationsAgent.panel(
                        inventory, new LauncherAppsConfig(), pending, "en", selection);
        CheckboxSpec row = (CheckboxSpec) busy.sections().get(1).fields().get(0);
        assertFalse(row.checked());
        assertFalse(row.enabled());
        assertFalse(busy.sections().get(1).headerCheckbox().enabled());
        operation.confirmed = true;
        operation.completed = true;
        Panel stale =
                LauncherApplicationsAgent.panel(
                        inventory, new LauncherAppsConfig(), pending, "en", selection);
        CheckboxSpec completed = (CheckboxSpec) stale.sections().get(1).fields().get(0);
        assertFalse(completed.checked());
        assertTrue(completed.enabled());
        LauncherApplicationsAgent.Pending latest =
                new LauncherApplicationsAgent.Pending(11, true, 200);
        pending.put("i.app", latest);
        operation.completed = true;
        Panel newest =
                LauncherApplicationsAgent.panel(
                        inventory, new LauncherAppsConfig(), pending, "en", selection);
        CheckboxSpec newestRow = (CheckboxSpec) newest.sections().get(1).fields().get(0);
        assertTrue(newestRow.checked());
        assertFalse(newestRow.enabled());
    }

    @Test
    void timeoutRetainsIntentWithoutManufacturingFreshUserActions() throws Exception {
        final LauncherApplicationsAgent agent =
                new LauncherApplicationsAgent(
                        new LauncherApplicationsAgent.Clock() {
                            public long now() {
                                return 123L;
                            }
                        });
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "context",
                ru.voboost.agents.AgentContext.create("launcher", new org.json.JSONObject()));
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot(
                        "new-snapshot",
                        8,
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "App", "installed"))));
        java.lang.reflect.Field field = LauncherApplicationsAgent.class.getDeclaredField("pending");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, LauncherApplicationsAgent.Pending> pending =
                (java.util.Map<String, LauncherApplicationsAgent.Pending>) field.get(agent);
        LauncherApplicationsAgent.Pending operation =
                new LauncherApplicationsAgent.Pending(1, false, 0);
        operation.identity = "i.app";
        pending.put("i.app", operation);
        final java.util.List<String> payloads = new java.util.ArrayList<>();
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long request, String source, String type, String payload) {
                        payloads.add(payload);
                    }

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            java.lang.reflect.Method poll =
                    LauncherApplicationsAgent.class.getDeclaredMethod("pollPending");
            poll.setAccessible(true);
            poll.invoke(agent);
            assertSame(operation, pending.get("i.app"));
            assertEquals(1, operation.attempts);
            assertTrue(operation.completed);
            assertTrue(operation.failed);
            assertFalse(operation.visible);
            assertTrue(payloads.isEmpty());
            operation.retryAt = 0;
            poll.invoke(agent);
            assertSame(operation, pending.get("i.app"));
            assertTrue(operation.completed);
            assertTrue(payloads.isEmpty());
        } finally {
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void savedReceiptCannotApplyOrReplaceAnotherRequest() {
        LauncherApplicationsAgent.Pending pending =
                new LauncherApplicationsAgent.Pending(20, false, 100);
        pending.saved("{\"requestId\":19,\"userRevision\":50,\"disposition\":\"saved\"}");
        assertEquals(0, pending.savedRevision);
        pending.saved("{\"requestId\":20,\"userRevision\":51,\"disposition\":\"superseded\"}");
        assertEquals(0, pending.savedRevision);
        pending.saved("{\"requestId\":20,\"userRevision\":52,\"disposition\":\"saved\"}");
        assertEquals(52, pending.savedRevision);
        assertFalse(pending.confirmed);
        assertFalse(pending.visible);
        assertEquals(LauncherApplicationsAgent.PendingState.WAIT, pending.state(false, false, 50));
    }

    @Test
    void preferencePayloadNamesOnlyTheLeafSelectedByTheUser() throws Exception {
        LauncherApplicationsAgent agent =
                new LauncherApplicationsAgent(
                        new LauncherApplicationsAgent.Clock() {
                            public long now() {
                                return 123L;
                            }
                        });
        setAgent(agent, "running", true);
        setAgent(agent, "config", new LauncherAppsConfig());
        setAgent(
                agent,
                "context",
                ru.voboost.agents.AgentContext.create("launcher", new org.json.JSONObject()));
        setAgent(
                agent,
                "inventory",
                new LauncherApplicationsInventory.Snapshot("rendered", 1, Collections.emptyList()));
        java.util.List<String> payloads = new java.util.ArrayList<>();
        ru.voboost.agents.AgentEvents.installNativeBridge(
                new ru.voboost.agents.AgentEvents.NativeBridge() {
                    public void emit(long request, String source, String type, String payload) {
                        payloads.add(payload);
                    }

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            java.lang.reflect.Method submit =
                    LauncherApplicationsAgent.class.getDeclaredMethod(
                            "submitPreference",
                            String.class,
                            int.class,
                            String.class,
                            String.class);
            submit.setAccessible(true);
            submit.invoke(agent, "i.app", 240, "fit", "densityDpi");
            org.json.JSONObject payload =
                    new org.json.JSONObject(payloads.get(0).substring("preference:".length()));
            assertEquals("densityDpi", payload.getString("key"));
            assertEquals(240, payload.getInt("densityDpi"));
        } finally {
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
            agent.stop();
        }
    }

    @Test
    void preferencePendingTracksOnlySelectedLeafAcrossSiblingChangeAndLateReceipt() {
        LauncherApplicationsAgent.PreferencePending density =
                new LauncherApplicationsAgent.PreferencePending(50, 240, "fit", "densityDpi", 100);
        LauncherAppsConfig.AppPreference applied =
                new LauncherAppsConfig.AppPreference(
                        LauncherAppsConfig.Density.DPI_240,
                        LauncherAppsConfig.DisplayMode.FULLSCREEN);
        assertTrue(density.matches(applied));
        assertEquals("fullscreen", density.overlay(applied).displayMode().wireName());
        LauncherApplicationsAgent.PreferencePending newer =
                new LauncherApplicationsAgent.PreferencePending(
                        51, 240, "left-inset", "displayMode", 200);
        LauncherAppsConfig.AppPreference concurrentlyScaled =
                new LauncherAppsConfig.AppPreference(
                        LauncherAppsConfig.Density.DPI_300, LauncherAppsConfig.DisplayMode.FIT);
        assertEquals(300, newer.overlay(concurrentlyScaled).densityDpi());
        assertEquals("left-inset", newer.overlay(concurrentlyScaled).displayMode().wireName());
        newer.operation.saved("{\"requestId\":50,\"userRevision\":80,\"disposition\":\"saved\"}");
        assertEquals(0, newer.operation.savedRevision);
        assertFalse(newer.matches(concurrentlyScaled));
        assertEquals("left-inset", newer.overlay(concurrentlyScaled).displayMode().wireName());
    }

    private static void setAgent(Object agent, String name, Object value) throws Exception {
        java.lang.reflect.Field field = LauncherApplicationsAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(agent, value);
    }

    @Test
    void originalsIgnoreExpansionAndHaveOnlyPlainCheckboxes() {
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Arrays.asList(
                                new LauncherApplicationsInventory.Item(
                                        "o.music", "Music", "original", "com.qinggan.music", 0),
                                new LauncherApplicationsInventory.Item(
                                        "o.folder", "Folder", "folder")));
        Panel panel =
                LauncherApplicationsAgent.panel(
                        inventory,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "en",
                        new LauncherApplicationsAgent.Selection() {
                            public void select(String id, boolean visible) {}
                        },
                        new java.util.HashSet<>(Arrays.asList("o.music", "o.folder")));
        assertEquals(2, panel.sections().get(2).fields().size());
        for (ru.voboost.ui.Field field : panel.sections().get(2).fields()) {
            assertTrue(field instanceof CheckboxSpec);
            assertFalse(((CheckboxSpec) field).hasDisclosure());
        }
    }

    @Test
    void sectionCheckboxesDispatchOnlyTheirOwnKindThroughPublicUiEvents() {
        final java.util.List<String> events = new java.util.ArrayList<>();
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Arrays.asList(
                                new LauncherApplicationsInventory.Item("i.app", "App", "installed"),
                                new LauncherApplicationsInventory.Item(
                                        "o.app", "Original", "original")));
        Panel panel =
                LauncherApplicationsAgent.panel(
                        inventory,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "en",
                        new LauncherApplicationsAgent.Selection() {
                            public void select(String id, boolean visible) {
                                fail("header must not emit an individual mutation");
                            }

                            public void selectSection(String kind, boolean visible) {
                                events.add(kind + ":" + visible);
                            }
                        });
        ru.voboost.ui.Registration registration =
                ru.voboost.agents.AgentContext.create(
                                "panel-header-test", new org.json.JSONObject())
                        .ui()
                        .show("settings", "applications")
                        .panel(panel)
                        .publish();
        try {
            ru.voboost.ui.Events.get()
                    .emit(
                            "panel-header-test",
                            panel.sections().get(1).headerCheckbox().key(),
                            "false");
            ru.voboost.ui.Events.get()
                    .emit(
                            "panel-header-test",
                            panel.sections().get(2).headerCheckbox().key(),
                            "true");
            assertEquals(Arrays.asList("installed:false", "original:true"), events);
        } finally {
            registration.close();
        }
    }

    @Test
    void expandingOneUserAppLeavesTheOtherCheckboxCollapsedAndActionsBelongToFirst() {
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Arrays.asList(
                                new LauncherApplicationsInventory.Item("i.a", "Alpha", "installed"),
                                new LauncherApplicationsInventory.Item(
                                        "i.b", "Beta", "installed")));
        Panel panel =
                LauncherApplicationsAgent.panel(
                        inventory,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "en",
                        new LauncherApplicationsAgent.Selection() {
                            public void select(String id, boolean visible) {}
                        },
                        Collections.singleton("i.a"));
        java.util.List<ru.voboost.ui.Field> fields = panel.sections().get(1).fields();
        assertEquals(6, fields.size());
        assertTrue(((CheckboxSpec) fields.get(0)).expanded());
        assertFalse(((CheckboxSpec) fields.get(5)).expanded());
        assertEquals("Stop", ((ru.voboost.ui.ButtonSpec) fields.get(3)).label().resolve("en"));
        assertEquals("Uninstall", ((ru.voboost.ui.ButtonSpec) fields.get(4)).label().resolve("en"));
    }

    @Test
    void independentlySortsSectionsAndKeepsFolderSingle() {
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Arrays.asList(
                                new LauncherApplicationsInventory.Item(
                                        "o.folder", "Folder", "folder"),
                                new LauncherApplicationsInventory.Item("i.z", "Zulu", "installed"),
                                new LauncherApplicationsInventory.Item("o.a", "Alpha", "original"),
                                new LauncherApplicationsInventory.Item(
                                        "i.a", "Alpha", "installed")));
        Panel panel =
                LauncherApplicationsAgent.panel(
                        inventory,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "en",
                        new LauncherApplicationsAgent.Selection() {
                            @Override
                            public void select(String identity, boolean visible) {}
                        });
        assertEquals(3, panel.sections().size());
        assertEquals("Launcher", panel.sections().get(0).title().resolve("en"));
        assertEquals("User applications", panel.sections().get(1).title().resolve("en"));
        assertEquals("Original applications", panel.sections().get(2).title().resolve("en"));
        assertEquals(2, panel.sections().get(1).fields().size());
        assertEquals(
                "Alpha",
                ((CheckboxSpec) panel.sections().get(1).fields().get(0)).label().resolve("en"));
        assertEquals(2, panel.sections().get(2).fields().size());
        assertEquals(
                "Folder",
                ((CheckboxSpec) panel.sections().get(2).fields().get(1)).label().resolve("en"));
    }

    @Test
    void expandedApplicationShowsInheritedScaleAndDisplayModeWithoutChangingVisibility() {
        LauncherApplicationsInventory.Snapshot inventory =
                new LauncherApplicationsInventory.Snapshot(
                        "snapshot",
                        1,
                        Collections.singletonList(
                                new LauncherApplicationsInventory.Item(
                                        "i.app", "Application", "installed")));
        Panel panel =
                LauncherApplicationsAgent.panel(
                        inventory,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "en",
                        new LauncherApplicationsAgent.Selection() {
                            @Override
                            public void select(String id, boolean visible) {}
                        },
                        Collections.singleton("i.app"));
        assertEquals(5, panel.sections().get(1).fields().size());
        CheckboxSpec checkbox = (CheckboxSpec) panel.sections().get(1).fields().get(0);
        assertTrue(checkbox.hasDisclosure());
        assertTrue(checkbox.expanded());
        assertTrue(checkbox.checked());
        ru.voboost.ui.RadioSpec scale =
                (ru.voboost.ui.RadioSpec) panel.sections().get(1).fields().get(1);
        assertEquals(Arrays.asList("0", "160", "210", "240", "300"), scale.options());
        assertEquals("0", scale.selected());
        ru.voboost.ui.RadioSpec display =
                (ru.voboost.ui.RadioSpec) panel.sections().get(1).fields().get(2);
        assertEquals(Arrays.asList("fit", "left-inset", "fullscreen"), display.options());
        assertEquals("fit", display.selected());
    }

    @Test
    void eventKeysFitTheSharedUiAbi() {
        assertTrue(LauncherApplicationsAgent.rowKey("i.app").matches("[a-z][a-z0-9-]{0,31}"));
        assertNotEquals(
                LauncherApplicationsAgent.rowKey("i.app"),
                LauncherApplicationsAgent.rowKey("i.other"));
    }

    @Test
    void absentInventoryDoesNotShowFalseDefaultRows() {
        Panel panel =
                LauncherApplicationsAgent.panel(
                        null,
                        new LauncherAppsConfig(),
                        Collections.emptyMap(),
                        "ru",
                        new LauncherApplicationsAgent.Selection() {
                            @Override
                            public void select(String identity, boolean visible) {}
                        });
        assertEquals(1, panel.sections().get(1).fields().size());
        assertTrue(panel.sections().get(2).fields().isEmpty());
        assertEquals(
                "Выберите сторонние приложения для отображения в лаунчере.",
                panel.sections().get(1).description().resolve("ru"));
        ru.voboost.ui.ButtonSpec loading =
                (ru.voboost.ui.ButtonSpec) panel.sections().get(1).fields().get(0);
        assertTrue(loading.busy());
        assertTrue(loading.busyText());
        assertEquals("Загрузка приложений…", loading.label().resolve("ru"));
    }

    @Test
    void inventoryFailureOffersRetryWithoutPuttingStatusIntoDescriptionsInAnyLocale() {
        final java.util.concurrent.atomic.AtomicInteger retries =
                new java.util.concurrent.atomic.AtomicInteger();
        LauncherApplicationsAgent.Selection selection =
                new LauncherApplicationsAgent.Selection() {
                    public void select(String identity, boolean visible) {}

                    public void reloadInventory() {
                        retries.incrementAndGet();
                    }
                };
        for (String language : Arrays.asList("en", "ru", "zh")) {
            Panel loading =
                    LauncherApplicationsAgent.panel(
                            null,
                            new LauncherAppsConfig(),
                            Collections.emptyMap(),
                            language,
                            selection);
            Panel failed =
                    LauncherApplicationsAgent.panel(
                            null,
                            new LauncherAppsConfig(),
                            Collections.emptyMap(),
                            language,
                            selection,
                            Collections.emptySet(),
                            null,
                            Collections.emptyMap(),
                            true);
            Panel ready =
                    LauncherApplicationsAgent.panel(
                            new LauncherApplicationsInventory.Snapshot(
                                    "ready", 1, Collections.emptyList()),
                            new LauncherAppsConfig(),
                            Collections.emptyMap(),
                            language,
                            selection);
            assertEquals(
                    loading.sections().get(1).description().resolve(language),
                    failed.sections().get(1).description().resolve(language));
            assertEquals(
                    loading.sections().get(1).description().resolve(language),
                    ready.sections().get(1).description().resolve(language));
            ru.voboost.ui.ButtonSpec retry =
                    (ru.voboost.ui.ButtonSpec) failed.sections().get(1).fields().get(0);
            assertFalse(retry.busy());
            ru.voboost.ui.Registration registration =
                    ru.voboost.agents.AgentContext.create(
                                    "inventory-retry-test", new org.json.JSONObject())
                            .ui()
                            .show("settings", "applications")
                            .panel(failed)
                            .publish();
            try {
                ru.voboost.ui.Events.get().emit("inventory-retry-test", retry.key(), "click");
            } finally {
                registration.close();
            }
            assertTrue(ready.sections().get(1).fields().isEmpty());
        }
        assertEquals(3, retries.get());
    }

    @Test
    void applicationsLanguageFollowsCarLocale() {
        assertEquals("en", LauncherApplicationsAgent.language(java.util.Locale.ENGLISH));
        assertEquals("zh", LauncherApplicationsAgent.language(java.util.Locale.SIMPLIFIED_CHINESE));
        assertEquals("en", LauncherApplicationsAgent.language(new java.util.Locale("ru", "RU")));
        assertEquals("en", LauncherApplicationsAgent.language(java.util.Locale.GERMAN));
    }

    @Test
    void publishedInventoryTimeoutNotifiesOnceAndStopOrRecoveryRevokesFailure() throws Exception {
        for (String transition : Arrays.asList("none", "stop", "recovery")) {
            final java.util.concurrent.atomic.AtomicLong time =
                    new java.util.concurrent.atomic.AtomicLong();
            final java.util.List<Runnable> mainQueue = new java.util.ArrayList<>();
            final java.util.List<String> toasts = new java.util.ArrayList<>();
            LauncherApplicationsAgent agent =
                    new LauncherApplicationsAgent(
                            new LauncherApplicationsAgent.Clock() {
                                public long now() {
                                    return time.get();
                                }
                            });
            ru.voboost.agents.AgentContext context =
                    ru.voboost.agents.AgentContext.create(
                            "inventory-timeout-test", new org.json.JSONObject());
            java.lang.reflect.Field scheduler = context.getClass().getDeclaredField("scheduler");
            scheduler.setAccessible(true);
            scheduler.set(
                    context,
                    new ru.voboost.agents.AgentScheduler() {
                        @Override
                        public boolean runOnMainThread(Runnable task) {
                            mainQueue.add(task);
                            return true;
                        }
                    });
            setAgent(agent, "running", true);
            setAgent(agent, "context", context);
            setAgent(agent, "config", new LauncherAppsConfig());
            java.lang.reflect.Method update =
                    LauncherApplicationsAgent.class.getDeclaredMethod(
                            "updateInventory", LauncherApplicationsInventory.Snapshot.class);
            update.setAccessible(true);
            ru.voboost.ui.Registration listener =
                    ru.voboost.ui.Events.get()
                            .on(
                                    "ui-qinggan",
                                    "toast",
                                    new java.util.function.Consumer<String>() {
                                        @Override
                                        public void accept(String value) {
                                            toasts.add(value);
                                        }
                                    });
            try {
                time.set(29999L);
                update.invoke(agent, new Object[] {null});
                assertTrue(mainQueue.isEmpty());
                time.set(30000L);
                update.invoke(agent, new Object[] {null});
                update.invoke(agent, new Object[] {null});
                assertEquals(0, mainQueue.size()); // An absent producer has never exposed a tab.
                setAgent(agent, "inventoryFailed", false);
                setAgent(agent, "registration", (ru.voboost.ui.Registration) () -> {});
                update.invoke(agent, new Object[] {null});
                update.invoke(agent, new Object[] {null});
                assertEquals(1, mainQueue.size());
                if ("stop".equals(transition)) agent.stop();
                else if ("recovery".equals(transition))
                    update.invoke(
                            agent,
                            new LauncherApplicationsInventory.Snapshot(
                                    "ready", 1, Collections.emptyList()));
                for (Runnable task : mainQueue) task.run();
                assertEquals("none".equals(transition) ? 1 : 0, toasts.size(), transition);
            } finally {
                listener.close();
                agent.stop();
            }
        }
    }

    @Test
    void confirmedMutationWaitsForItsAsynchronousConfigCallback() {
        LauncherApplicationsAgent.Pending operation =
                new LauncherApplicationsAgent.Pending(42, false, 100);
        operation.confirmed = true;
        assertEquals(LauncherApplicationsAgent.PendingState.WAIT, operation.state(true, false, 50));
        assertEquals(
                LauncherApplicationsAgent.PendingState.APPLIED, operation.state(false, false, 51));
        assertEquals(
                LauncherApplicationsAgent.PendingState.FAILED, operation.state(true, false, 100));
    }

    @Test
    void unconfirmedMutationCannotSucceedFromMatchingOldConfig() {
        LauncherApplicationsAgent.Pending operation =
                new LauncherApplicationsAgent.Pending(42, false, 100);
        assertEquals(
                LauncherApplicationsAgent.PendingState.WAIT, operation.state(false, false, 50));
        assertEquals(
                LauncherApplicationsAgent.PendingState.FAILED, operation.state(false, true, 51));
    }
}
