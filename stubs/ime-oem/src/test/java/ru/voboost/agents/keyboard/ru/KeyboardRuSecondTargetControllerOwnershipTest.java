package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;

import com.qinggan.app.qgime.ImeHookAdapter;
import com.qinggan.app.qgime.InputModeSaveHookAdapter;
import com.qinggan.app.qgime.SecondImeIdentity;
import com.qinggan.app.qgime.SkbPool;
import com.qinggan.app.qgime.SoftKeyPoolHookAdapter;
import com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentPlan;
import ru.voboost.agents.AgentPlanUpdate;
import ru.voboost.agents.AgentRuntimeController;
import ru.voboost.agents.AgentStatusDocument;
import ru.voboost.agents.keyboard.en.KeyboardEnAgent;
import ru.voboost.reflect.Reflect;

/**
 * review-0901 F3: EN→RU→EN OWNERSHIP flips through the production
 * {@link AgentRuntimeController} driving the REAL agents —
 * {@link KeyboardEnAgent} and {@link KeyboardRuAgent} created by the
 * resolver and started through their real startAsync on the SECOND process
 * identity — in addition to the generic fake-resolver sequence fixture in
 * the root project (AgentRuntimeControllerTest.secondProcessOwnsItsIdentity...).
 *
 * <p>Host-JVM boundary (declared, same as every green chain leaf): the
 * production LSPlant hook installation needs ART + libimplant.so, so a
 * real agent driven through the production controller path reaches the
 * real second-target selector (the full structural match on
 * package+process com.qinggan.app.qgime.second) and then STOPS fail-closed
 * at the first hook install — exactly one terminal failed outcome, zero
 * registrations, no partial start. The successful complete lifecycles
 * (hooks armed through the existing createWithHooks host seam) are proven
 * separately in KeyboardRuSecondTargetVisibleKeyboardChainTest and
 * KeyboardEnPublicOemLifecycleChainSecondTargetTest; this leaf proves the
 * part only the production controller path can prove: the real production
 * context starts the real agents on the real second identity, every
 * failed start leaves the OEM surface untouched (fail-closed, no partial
 * ownership), the conflicting both-owners desired document is REJECTED
 * with no agent started at all, and the EN→RU→EN flips each drive exactly
 * one fresh real lifecycle with its own generation.</p>
 *
 * <p>Host loader authority: the production dynamic resolution
 * (ActivityThread.currentApplication) requires the host loader authority
 * to be the sandbox loader; the Robolectric SDK sandbox pins the
 * production hostAuthority heuristic to the JDK AppClassLoader, so the
 * test re-pins it to the sandbox loader through the same reflection
 * save/set/restore precedent as ReflectRequiredTailsTest (mirroring the
 * production native-selected host reference role). Process name: the
 * second process's own name is set through the Robolectric
 * ShadowApplication.setProcessName seam — the value the second APK's own
 * manifest would report. No agent private state is fabricated anywhere.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = KeyboardRuSecondImeProcessApplication.class)
public class KeyboardRuSecondTargetControllerOwnershipTest {

    private static final Set<String> IDS =
            new HashSet<>(Arrays.asList("keyboard-ru", "keyboard-en"));

    /** Real-agent resolver: real instances, real public entries. */
    private static final class RealAgentResolver implements AgentRuntimeController.AgentResolver {
        @Override
        public Agent create(String id) {
            if ("keyboard-en".equals(id)) return new KeyboardEnAgent();
            if ("keyboard-ru".equals(id)) return new KeyboardRuAgent();
            throw new IllegalArgumentException("unexpected-agent-id:" + id);
        }
    }

    /** Captures controller status snapshots. */
    private static final class CapturingPublisher implements AgentRuntimeController.StatusPublisher {
        final List<AgentStatusDocument> documents = new ArrayList<>();

        @Override
        public void publish(AgentStatusDocument document) {
            documents.add(document);
        }

        AgentStatusDocument last() {
            return documents.isEmpty() ? null : documents.get(documents.size() - 1);
        }
    }

    private CapturingPublisher publisher;
    private AgentRuntimeController controller;
    private ClassLoader savedAuthority;

    @Before
    public void setUp() throws Exception {
        SkbPool.getInstance().resetCachedSkb();
        ImeHookAdapter.Registry.clear();
        InputModeSaveHookAdapter.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SoftKeyPoolHookAdapter.Registry.clear();
        Robolectric.flushForegroundThreadScheduler();

        // Host loader authority: save/restore precedent (ReflectRequiredTailsTest).
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        savedAuthority = (ClassLoader) field.get(null);
        // The production native-selected host reference role: the sandbox
        // loader that owns the android runtime classes and the application.
        field.set(null, KeyboardRuSecondTargetControllerOwnershipTest.class.getClassLoader());

        // The second process's own process name (its manifest value).
        ShadowApplication.setProcessName(SecondImeIdentity.SECOND_APPLICATION_ID);

        publisher = new CapturingPublisher();
        controller = new AgentRuntimeController(
                SecondImeIdentity.SECOND_APPLICATION_ID,
                new RealAgentResolver(),
                publisher,
                "generation",
                "catalog");
    }

    @After
    public void tearDown() throws Exception {
        Field field = Reflect.class.getDeclaredField("hostAuthority");
        field.setAccessible(true);
        field.set(null, savedAuthority);
        ImeHookAdapter.Registry.clear();
        InputModeSaveHookAdapter.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SoftKeyPoolHookAdapter.Registry.clear();
        SkbPool.getInstance().resetCachedSkb();
        Robolectric.flushForegroundThreadScheduler();
    }

    private static AgentPlanUpdate.ValidDesiredAgents valid(long generation, String... ids) {
        StringBuilder entries = new StringBuilder();
        for (String id : ids) {
            if (entries.length() > 0) entries.append(',');
            entries.append("{\"id\":\"").append(id)
                    .append("\",\"enabled\":true,\"config\":{}}");
        }
        String json =
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                        + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                        + generation
                        + ",\"uninstallCleanup\":false,\"runtimeFacts\":{"
                        + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                        + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                        + "\"market\":{\"value\":\"china\"}},\"agents\":["
                        + entries
                        + "]}";
        return (AgentPlanUpdate.ValidDesiredAgents)
                AgentPlan.parse(json.getBytes(StandardCharsets.UTF_8), IDS,
                        "generation", "catalog");
    }

    private static String detailsOf(AgentStatusDocument doc, String agentId) {
        for (AgentStatusDocument.Entry entry : doc.agents()) {
            if (agentId.equals(entry.id())) return String.valueOf(entry.details());
        }
        return "none";
    }

    private void awaitTerminal(String agentId) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
        while (System.nanoTime() < deadline) {
            Robolectric.flushForegroundThreadScheduler();
            AgentStatusDocument last = publisher.last();
            if (last != null) {
                for (AgentStatusDocument.Entry entry : last.agents()) {
                    if (agentId.equals(entry.id())
                            && ("failed".equals(entry.state())
                                    || ("active".equals(entry.state())
                                            && "ready".equals(entry.reason())))) {
                        return;
                    }
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError(agentId + " never reached a terminal outcome");
    }

    private AgentStatusDocument.Entry entry(String agentId) {
        AgentStatusDocument last = publisher.last();
        assertNotNull("the controller published at least one status document", last);
        for (AgentStatusDocument.Entry candidate : last.agents()) {
            if (agentId.equals(candidate.id())) return candidate;
        }
        throw new AssertionError("no status entry for " + agentId);
    }

    /** No adapter registration, no RU keyboard object in the pool cache Vector. */
    private static void assertSurfaceStockClean() throws Exception {
        assertFalse("no save-adapter registration may survive any controller outcome",
                InputModeSaveHookAdapter.installed());
        assertFalse("no globe-adapter registration may survive any controller outcome",
                SwitchModeForUserKeyHookAdapter.installed());
        assertFalse("no processKey dispatch registration may survive any controller outcome",
                ImeHookAdapter.Registry.installed());
        assertFalse("no pool dispatch registration may survive any controller outcome",
                SoftKeyPoolHookAdapter.Registry.installed());
        Field cache = SkbPool.class.getDeclaredField("mSoftKeyboards");
        cache.setAccessible(true);
        Object vector = cache.get(SkbPool.getInstance());
        assertNotNull("the pool cache vector field reads cleanly", vector);
        assertTrue("the pool cache stays empty without a successful start",
                ((java.util.Vector<?>) vector).isEmpty());
    }

    @Test
    public void controllerFlipsEnRuEnOwnershipThroughRealAgentsFailClosedPerFlip()
            throws Exception {
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID,
                RuntimeEnvironment.getApplication().getPackageName());

        // The conflicting both-owners desired document is rejected whole:
        // the controller fail-stops with zero live agent slots — no real
        // agent was started (no slot, no published agent entry at all).
        assertFalse("the both-owner desired document must be rejected",
                controller.reconcile(valid(1, "keyboard-en", "keyboard-ru")));
        for (AgentStatusDocument doc : publisher.documents) {
            assertEquals("a rejected document owns no agent slot: " + doc,
                    0, doc.agents().size());
        }
        publisher.documents.clear();
        assertSurfaceStockClean();

        // Generation 2: keyboard-en alone — the REAL agent goes through the
        // production controller context: the real selector must structurally
        // match the second package+process identity and the real init must
        // resolve the real corpus — then the first real hook install stops
        // fail-closed on the host JVM (no ART), exactly one terminal failed
        // outcome, and the OEM surface stays completely stock.
        assertTrue(controller.reconcile(valid(2, "keyboard-en")));
        awaitTerminal("keyboard-en");
        AgentStatusDocument.Entry en = entry("keyboard-en");
        assertEquals("failed", en.state());
        assertEquals("the real EN start failed exactly at the declared "
                        + "host-JVM hook boundary (details=" + detailsOf(publisher.last(),
                        "keyboard-en") + ")",
                "keyboard-en-start-failed", en.reason());
        assertSurfaceStockClean();

        // Generation 3: flip to keyboard-ru — the controller retires the
        // failed EN slot and the REAL RU agent runs its own full lifecycle
        // attempt (its own lifecycleGeneration); same fail-closed tail.
        assertTrue(controller.reconcile(valid(3, "keyboard-ru")));
        awaitTerminal("keyboard-ru");
        AgentStatusDocument.Entry ru = entry("keyboard-ru");
        assertEquals("failed", ru.state());
        assertTrue("the real RU start failed at the declared host-JVM hook "
                        + "boundary, not at selection (reason=" + ru.reason()
                        + " details=" + detailsOf(publisher.last(), "keyboard-ru") + ")",
                "keyboard-ru-start-failed".equals(ru.reason())
                        || "keyboard-ru-required-hook-profile-incomplete".equals(ru.reason()));
        assertSurfaceStockClean();

        // Generation 4: flip back to keyboard-en — a FRESH real lifecycle
        // attempt (new lifecycleGeneration, the failed slots never leak).
        assertTrue(controller.reconcile(valid(4, "keyboard-en")));
        awaitTerminal("keyboard-en");
        AgentStatusDocument.Entry enAgain = entry("keyboard-en");
        assertEquals("failed", enAgain.state());
        assertEquals("keyboard-en-start-failed", enAgain.reason());
        assertTrue("each flip drove its own real lifecycle generation",
                enAgain.lifecycleGeneration() > en.lifecycleGeneration());
        assertSurfaceStockClean();

        // The stock OEM entry still behaves exactly as the untouched slice:
        // the stock English processor answers a KEY_Q press with latin "q".
        android.view.inputmethod.BaseInputConnection connection =
                new android.view.inputmethod.BaseInputConnection(
                        new android.widget.EditText(RuntimeEnvironment.getApplication()), true);
        android.view.KeyEvent event =
                new android.view.KeyEvent(1000L, 1000L, android.view.KeyEvent.ACTION_DOWN,
                        android.view.KeyEvent.KEYCODE_Q, 0);
        assertTrue(new com.qinggan.app.qgime.EnglishInputProcessor()
                .processKey(connection, event, false, true));
        assertEquals("q", String.valueOf(connection.getEditable()));
    }
}
