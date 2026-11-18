package ru.voboost.agents.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.Mount;
import ru.voboost.ui.State;

/** Checks publication order and ownership across concurrent updates and agent lifecycles. */
class SettingsPublicationOrderingTest {

    @AfterEach
    void resetSharedFixtures() {
        AgentProfileState.clear();
    }

    @Test
    void delayedOldProjectionCannotReplaceNewer() throws Exception {
        SettingsAgent agent = new SettingsAgent();
        agent.start(AgentContext.create("settings", new JSONObject()));

        // Revision 1 published: the fence records it.
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(1, "hidden")));
        assertEquals("hidden", confirmedStartup());

        // Revision 2 published: the newer confirmed model wins.
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(2, "interface")));
        assertEquals("interface", confirmedStartup());

        // A delayed OLD snapshot (revision 1, already superseded) arrives
        // through the bus: the newer publication must survive.
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(1, "hidden")));
        assertEquals(
                "interface", confirmedStartup(), "a stale lower revision must not repaint the tab");

        agent.stop();
        assertNull(voboostMount());
    }

    @Test
    void stopBetweenBuildAndPublishLeavesNoMount() throws Exception {
        SettingsAgent agent = new SettingsAgent();
        agent.start(AgentContext.create("settings", new JSONObject()));

        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(1, "hidden")));
        assertNotNull(voboostMount(), "the pre-stop publication must be visible");

        // Stop, then deliver a NEWER confirmed snapshot on the dead agent: no
        // mount may be resurrected after the stop.
        agent.stop();
        AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(2, "interface")));
        assertNull(voboostMount(), "no publication may appear after a stop");
        assertEquals(0, State.get().latest().size());
    }

    @Test
    void concurrentProjectionWaitsForTheCurrentPublication() throws Exception {
        final BlockingPublisher publisher = new BlockingPublisher();
        final SettingsAgent agent = new SettingsAgent(publisher);
        agent.start(AgentContext.create("settings", new JSONObject()));
        Thread first = publishInThread(snapshot(1, "hidden"));
        try {
            org.junit.jupiter.api.Assertions.assertTrue(
                    publisher.entered.await(3, java.util.concurrent.TimeUnit.SECONDS));
            AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(2, "interface")));
            publisher.release.countDown();
            first.join(3000);
            org.junit.jupiter.api.Assertions.assertFalse(first.isAlive());
            assertEquals(2, publisher.calls.get());
            assertEquals("interface", confirmedStartup());
            agent.stop();
            assertNull(voboostMount(), "stop must close the latest publication");
        } finally {
            publisher.release.countDown();
            first.join(3000);
            agent.stop();
        }
    }

    @Test
    void stopDuringPublicationClosesItsLateRegistration() throws Exception {
        final BlockingPublisher publisher = new BlockingPublisher();
        final SettingsAgent agent = new SettingsAgent(publisher);
        agent.start(AgentContext.create("settings", new JSONObject()));
        Thread first = publishInThread(snapshot(1, "hidden"));
        try {
            org.junit.jupiter.api.Assertions.assertTrue(
                    publisher.entered.await(3, java.util.concurrent.TimeUnit.SECONDS));
            agent.stop();
            publisher.release.countDown();
            first.join(3000);
            org.junit.jupiter.api.Assertions.assertFalse(first.isAlive());
            assertNull(voboostMount());
        } finally {
            publisher.release.countDown();
            first.join(3000);
            agent.stop();
        }
    }

    @Test
    void restartDrainsTheNewLifecycleAfterAnOldPublication() throws Exception {
        final BlockingPublisher publisher = new BlockingPublisher();
        final SettingsAgent agent = new SettingsAgent(publisher);
        agent.start(AgentContext.create("settings", new JSONObject()));
        Thread first = publishInThread(snapshot(1, "hidden"));
        try {
            org.junit.jupiter.api.Assertions.assertTrue(
                    publisher.entered.await(3, java.util.concurrent.TimeUnit.SECONDS));
            agent.stop();
            agent.start(AgentContext.create("settings", new JSONObject()));
            AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(snapshot(2, "interface")));
            publisher.release.countDown();
            first.join(3000);
            org.junit.jupiter.api.Assertions.assertFalse(first.isAlive());
            assertEquals("interface", confirmedStartup());
            agent.stop();
            assertNull(voboostMount());
        } finally {
            publisher.release.countDown();
            first.join(3000);
            agent.stop();
        }
    }

    private static Thread publishInThread(final String document) {
        Thread thread =
                new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                AgentProfileState.publish(
                                        AgentProfile.fromConfirmedSnapshot(document));
                            }
                        });
        thread.start();
        return thread;
    }

    private static final class BlockingPublisher implements SettingsAgent.Publisher {
        final java.util.concurrent.CountDownLatch entered =
                new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch release =
                new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger calls =
                new java.util.concurrent.atomic.AtomicInteger();

        @Override
        public ru.voboost.ui.Registration publish(AgentContext context, ru.voboost.ui.Panel panel) {
            if (calls.incrementAndGet() == 1) {
                entered.countDown();
                try {
                    if (!release.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                        throw new IllegalStateException("publication-test-deadline");
                    }
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(failure);
                }
            }
            return context.ui()
                    .show("settings", "voboost")
                    .position(10)
                    .title(ru.voboost.ui.Lang.of("ru", "Voboost", "en", "Voboost"))
                    .panel(panel)
                    .publish();
        }
    }

    private static String confirmedStartup() {
        Mount mount = voboostMount();
        if (mount == null) return null;
        for (ru.voboost.ui.SectionSpec section : mount.panel().sections()) {
            for (ru.voboost.ui.Field field : section.fields()) {
                if (field instanceof ru.voboost.ui.RadioSpec
                        && "startup".equals(((ru.voboost.ui.RadioSpec) field).key())) {
                    return ((ru.voboost.ui.RadioSpec) field).selected();
                }
            }
        }
        return null;
    }

    private static Mount voboostMount() {
        for (Mount candidate : State.get().latest()) {
            if ("settings".equals(candidate.owner())
                    && "settings".equals(candidate.surface())
                    && "voboost".equals(candidate.tab())) {
                return candidate;
            }
        }
        return null;
    }

    private static String snapshot(long revision, String language) throws JSONException {
        JSONObject document = new JSONObject();
        document.put("documentGeneration", revision);
        JSONObject projection = new JSONObject();
        projection.put("startup", language);
        projection.put(
                "entries",
                new JSONArray()
                        .put(entry("agent-a", "interface", 0, true))
                        .put(entry("agent-b", "vehicle", 1, false)));
        document.put("profile", projection);
        return document.toString();
    }

    private static JSONObject entry(String id, String category, int order, boolean enabled)
            throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("status", "stable");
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
