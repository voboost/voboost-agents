package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * JVM lifecycle matrix for the customer-side settings agent: the tab is published only from a
 * confirmed projection, every confirmed change re-publishes the same (owner, surface, tab) mount
 * as an upsert, and stop retracts the registration exactly once.
 */
class SettingsAgentLifecycleTest {

    @Test
    void panelBuiltBeforeANewerClickRebuildsItsPendingSelectionBeforePublishing() throws Exception {
        final SettingsAgent agent = started();
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot("zh", "interface")));
        final java.lang.reflect.Method publish =
                SettingsAgent.class.getDeclaredMethod("publishUi", AgentContext.class);
        publish.setAccessible(true);
        final AgentContext context = AgentContext.create("settings", new JSONObject());
        final java.util.concurrent.atomic.AtomicReference<Throwable> failure =
                new java.util.concurrent.atomic.AtomicReference<>();
        Thread staleBuild =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    publish.invoke(agent, context);
                                } catch (Throwable error) {
                                    failure.set(error);
                                }
                            }
                        });
        long token = -1;
        try {
            synchronized (agent) {
                staleBuild.start();
                long deadline =
                        System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
                while (staleBuild.getState() != Thread.State.BLOCKED
                        && System.nanoTime() < deadline) Thread.yield();
                assertEquals(
                        Thread.State.BLOCKED,
                        staleBuild.getState(),
                        "the old panel must be built before the newer input");
                token =
                        SettingsMutations.PENDING_ROW.begin(
                                "voboost-startup", "radio/voboost-startup:none");
            }
            staleBuild.join(3000);
            assertEquals(false, staleBuild.isAlive());
            assertNull(failure.get());
            assertEquals(
                    "none",
                    confirmedStartup(),
                    "the published radio keeps the newer pending choice");
            assertEquals(
                    "interface",
                    AgentProfileState.latest().startup(),
                    "pending selection cannot change confirmed text");
        } finally {
            if (token >= 0) SettingsMutations.PENDING_ROW.complete(token);
            SettingsMutations.clearForTest();
            agent.stop();
        }
    }

    @Test
    void languageRepublishNeverWithdrawsTheLiveTab() throws Exception {
        SettingsAgent agent = started();
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot("ru", "interface")));
        final java.util.concurrent.atomic.AtomicInteger gaps =
                new java.util.concurrent.atomic.AtomicInteger();
        Registration observer =
                State.get()
                        .observe(
                                new java.util.function.Consumer<java.util.List<Mount>>() {
                                    @Override
                                    public void accept(java.util.List<Mount> mounts) {
                                        boolean found = false;
                                        for (Mount mount : mounts)
                                            if ("voboost".equals(mount.tab())) found = true;
                                        if (!found) gaps.incrementAndGet();
                                    }
                                });
        try {
            AgentProfileState.publish(
                    AgentProfile.fromConfirmedSnapshot(snapshot("en", "interface")));
            assertEquals(
                    0, gaps.get(), "language repaint must upsert before closing its old handle");
        } finally {
            observer.close();
            agent.stop();
        }
    }

    @AfterEach
    void resetSharedFixtures() {
        // Every test stops its agent, which retracts the mount it published; the profile bus is
        // the only cross-test static that needs a reset (State has no core-only clearer).
        AgentProfileState.clear();
    }

    @Test
    void startRejectsAMissingContextAndADoubleStart() throws Exception {
        final SettingsAgent agent = new SettingsAgent();
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.start(null);
                    }
                });

        agent.start(AgentContext.create("settings", new JSONObject()));

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.start(AgentContext.create("settings", new JSONObject()));
                    }
                },
                "the overlapping lifecycle must fail closed while cleanup is pending");

        agent.stop();
    }

    @Test
    void startWithoutAConfirmedProjectionPublishesNoTab() throws Exception {
        SettingsAgent agent = started();

        assertNull(voboostMount(), "no false defaults before the first confirmed delivery");

        agent.stop();

        assertNull(voboostMount());
    }

    @Test
    void confirmedProjectionPublishesExactlyOneUpsertableTabMount() throws Exception {
        SettingsAgent agent = started();

        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot("ru", "hidden")));

        Mount mount = voboostMount();
        assertNotNull(mount, "the confirmed projection must publish the voboost tab");
        assertEquals(1, voboostMountCount());
        assertEquals(10, mount.position());

        // A confirmed change re-publishes the SAME mount identity (upsert, not a second tab).
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot("en", "interface")));

        assertEquals(1, voboostMountCount());
        assertEquals("interface", confirmedStartup());

        // Config refresh reconciles the same clock: still one mount.
        agent.onConfigChanged(AgentContext.create("settings", new JSONObject()).config());

        assertEquals(1, voboostMountCount());

        agent.stop();

        assertNull(voboostMount(), "stop must retract the published tab");
        assertEquals(0, State.get().latest().size());
    }

    @Test
    void stopIsIdempotentAndUnsubscribesTheProjectionListener() throws Exception {
        SettingsAgent agent = started();

        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot("ru", "interface")));
        assertNotNull(voboostMount());

        agent.stop();
        agent.stop();

        int mountsAfterStop = voboostMountCount();
        // A post-stop confirmed delivery must NOT resurrect the tab.
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot("en", "hidden")));
        assertNull(voboostMount(), "a stopped agent must not observe further projections");
        assertEquals(mountsAfterStop, voboostMountCount());
    }

    private SettingsAgent started() throws JSONException {
        SettingsAgent agent = new SettingsAgent();
        agent.start(AgentContext.create("settings", new JSONObject()));
        return agent;
    }

    private static int voboostMountCount() {
        int count = 0;
        for (Mount candidate : State.get().latest()) {
            if (isVoboostTab(candidate)) count++;
        }
        return count;
    }

    private static Mount voboostMount() {
        for (Mount candidate : State.get().latest()) {
            if (isVoboostTab(candidate)) return candidate;
        }
        return null;
    }

    private static boolean isVoboostTab(Mount candidate) {
        return "settings".equals(candidate.owner())
                && "settings".equals(candidate.surface())
                && "voboost".equals(candidate.tab());
    }

    private static String confirmedStartup() {
        for (Mount candidate : State.get().latest()) {
            if (isVoboostTab(candidate) && candidate.panel() != null) {
                for (ru.voboost.ui.SectionSpec section : candidate.panel().sections()) {
                    for (ru.voboost.ui.Field field : section.fields()) {
                        if (field instanceof ru.voboost.ui.RadioSpec
                                && "startup".equals(((ru.voboost.ui.RadioSpec) field).key())) {
                            return ((ru.voboost.ui.RadioSpec) field).selected();
                        }
                    }
                }
            }
        }
        return null;
    }

    private static String snapshot(String language, String startup) throws JSONException {
        JSONObject document = new JSONObject();
        document.put("documentGeneration", 1);
        JSONObject projection = new JSONObject();
        projection.put("startup", startup);
        projection.put(
                "entries",
                new JSONArray()
                        .put(entry("agent-a", "stable", "interface", 0, true))
                        .put(entry("agent-b", "stable", "vehicle", 1, false)));
        document.put("profile", projection);
        return document.toString();
    }

    private static JSONObject entry(
            String id, String status, String category, int order, boolean enabled)
            throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("status", status);
        value.put("category", category);
        value.put("order", order);
        value.put("applicability", "supported");
        value.put("title", title(id + " по-русски", "Voboost " + id));
        value.put("description", title("Описание " + id, "Description " + id));
        value.put("activation", new JSONObject().put("type", "checkbox").put("default", enabled));
        value.put("disables", new JSONArray());
        value.put("options", new JSONArray());
        value.put("values", new JSONObject().put("enabled", enabled));
        return value;
    }

    private static JSONObject title(String ru, String en) throws JSONException {
        JSONObject label = new JSONObject();
        label.put("ru", ru);
        label.put("en", en);
        return label;
    }
}
