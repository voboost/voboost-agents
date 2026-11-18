package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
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
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentPlan;
import ru.voboost.agents.AgentPlanUpdate;
import ru.voboost.agents.AgentRuntimeController;
import ru.voboost.agents.AgentStatusDocument;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.keyboard.en.KeyboardEnAgent;

/**
 * review-1530 G3: the POSITIVE EN→RU→EN ownership chain through the
 * production {@link AgentRuntimeController} driving the real
 * {@link KeyboardEnAgent}/{@link KeyboardRuAgent} on the second process
 * identity — the acceptance the fail-closed per-flip leaf
 * (KeyboardRuSecondTargetControllerOwnershipTest) cannot prove by design.
 *
 * <p>The controller path stays production: reconcile drives the real
 * resolver instances, slot lifecycle, stop-before-replacement sequencing,
 * generation bookkeeping and status publication. The AgentContext
 * construction is bound to the existing host fixture seam
 * (AgentFixtureContexts.createWithHooks through the review-1530 G3
 * package-private ContextFactory) so the real hook installation succeeds
 * on the host JVM without ART. A delegating fixture explicitly declares the
 * journaled host adapters safe for in-place cleanup; production keyboard
 * agents still require process replacement. No ART unhook or physical
 * process recreation is claimed here. Proven per flip: the OLD owner unhooks
 * BEFORE the new owner installs its first hook (no registration overlap),
 * the new owner installs its COMPLETE required hook set, the OEM input
 * keeps working, exactly one terminal ACTIVE/ready outcome publishes per
 * generation, and both-owners desired documents are rejected.</p>
 *
 * <p>Primary/second process isolation stays proven: this leaf runs the
 * controller for com.qinggan.app.qgime.second only, with its own resolver
 * and publisher; the primary identity variant lives in the root
 * controller fixtures and sibling primary chain tests.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = KeyboardRuSecondImeProcessApplication.class)
public class KeyboardRuSecondTargetControllerOwnershipPositiveTest {

    private static final Set<String> IDS =
            new HashSet<>(Arrays.asList("keyboard-ru", "keyboard-en"));

    /**
     * Combined host hook bridge: serves BOTH real agents' hook profiles
     * (EN: saveInputMode + switchModeForUserKey; RU adds processKey +
     * getSoftKeyboard). The unhook order journal proves the old owner
     * fully unhooks before the new owner's first install.
     */
    private static final class JournalHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();
        final List<String> journal = new ArrayList<>();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            try {
                HookCallback cb = (HookCallback) callback;
                cb.setBackup((Method) target);
                callbacks.put(target.getName(), cb);
                journal.add("hook:" + target.getName());
                String member = target.getName();
                if ("processKey".equals(member)) {
                    ImeHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("saveInputMode".equals(member)) {
                    InputModeSaveHookAdapter.install(
                            target, cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("switchModeForUserKey".equals(member)) {
                    SwitchModeForUserKeyHookAdapter.install(
                            target, cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("getSoftKeyboard".equals(member)) {
                    SoftKeyPoolHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                return (Method) target;
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("positive-ownership-callback-missing", missing);
            }
        }

        @Override
        public boolean unhook(Member target) {
            journal.add("unhook:" + target.getName());
            String member = target.getName();
            if ("processKey".equals(member)) {
                ImeHookAdapter.Registry.clear();
            }
            if ("saveInputMode".equals(member)) {
                InputModeSaveHookAdapter.clear();
            }
            if ("switchModeForUserKey".equals(member)) {
                SwitchModeForUserKeyHookAdapter.clear();
            }
            if ("getSoftKeyboard".equals(member)) {
                SoftKeyPoolHookAdapter.Registry.clear();
            }
            return true;
        }

        /** Names of the hooks currently installed through this bridge. */
        java.util.Set<String> installedHandles() {
            return new HashSet<>(callbacks.keySet());
        }

        void reset() {
            // review-1948 H3: reset clears the JOURNAL ONLY — the callback
            // map stays armed (unhook entries still journal against live
            // registrations; the per-flip ownership asserts snapshot
            // installedHandles() BEFORE the flip, not after a clear()).
            journal.clear();
        }
    }

    /** Real-agent resolver: real instances, real public entries. */
    private static final class RealAgentResolver implements AgentRuntimeController.AgentResolver {
        @Override
        public Agent create(String id) {
            if ("keyboard-en".equals(id)) return new SafeFixtureAgent(new KeyboardEnAgent());
            if ("keyboard-ru".equals(id)) return new SafeFixtureAgent(new KeyboardRuAgent());
            throw new IllegalArgumentException("unexpected-agent-id:" + id);
        }
    }

    /** The journaled host adapters can safely unhook; this does not claim ART teardown safety. */
    private static final class SafeFixtureAgent implements AgentAsync {
        private final AgentAsync delegate;

        SafeFixtureAgent(AgentAsync delegate) {
            this.delegate = delegate;
        }

        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        @Override
        public AgentStartHandle startAsync(AgentContext context, long generation,
                AgentReadinessCallback callback) throws Throwable {
            return delegate.startAsync(context, generation, callback);
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            delegate.onConfigChanged(config);
        }

        @Override
        public void stop() {
            delegate.stop();
        }
    }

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

    private JournalHooks hooks;
    private CapturingPublisher publisher;
    private AgentRuntimeController controller;

    @Before
    public void setUp() throws Exception {
        SkbPool.getInstance().resetCachedSkb();
        ImeHookAdapter.Registry.clear();
        InputModeSaveHookAdapter.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SoftKeyPoolHookAdapter.Registry.clear();
        Robolectric.flushForegroundThreadScheduler();

        ShadowApplication.setProcessName(SecondImeIdentity.SECOND_APPLICATION_ID);

        hooks = new JournalHooks();
        publisher = new CapturingPublisher();
        controller = AgentFixtureContexts.controllerWithHooks(
                SecondImeIdentity.SECOND_APPLICATION_ID,
                new RealAgentResolver(),
                publisher,
                "generation",
                "catalog",
                RuntimeEnvironment.getApplication(),
                KeyboardRuSecondTargetControllerOwnershipPositiveTest.class.getClassLoader(),
                SecondImeIdentity.SECOND_APPLICATION_ID,
                hooks);
    }

    @After
    public void tearDown() throws Exception {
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
                AgentPlan.parse(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), IDS,
                        "generation", "catalog");
    }

    private AgentStatusDocument.Entry activeEntry(String agentId) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
        while (System.nanoTime() < deadline) {
            Robolectric.flushForegroundThreadScheduler();
            AgentStatusDocument last = publisher.last();
            if (last != null) {
                for (AgentStatusDocument.Entry entry : last.agents()) {
                    if (agentId.equals(entry.id())) {
                        if ("active".equals(entry.state()) && "ready".equals(entry.reason())) {
                            return entry;
                        }
                        if ("failed".equals(entry.state())) {
                            throw new AssertionError(agentId + " failed: " + entry.reason());
                        }
                    }
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError(agentId + " never reached an active/ready outcome");
    }

    private static void assertRuledSurface(boolean owned, int expectedPool) throws Exception {
        assertEquals("glob hook registration must match the owning agent", owned,
                SwitchModeForUserKeyHookAdapter.installed());
        java.lang.reflect.Field cache = SkbPool.class.getDeclaredField("mSoftKeyboards");
        cache.setAccessible(true);
        java.util.Vector<?> vector = (java.util.Vector<?>) cache.get(SkbPool.getInstance());
        assertEquals("the RU pool cache count must match the owner", expectedPool, vector.size());
    }

    @Test
    public void controllerFlipsEnRuEnOwnershipWithUnhookBeforeInstallAndWorkingOemInput()
            throws Exception {
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID,
                RuntimeEnvironment.getApplication().getPackageName());

        // The conflicting both-owners desired document is rejected whole:
        // zero live agent slots, nothing hooked.
        assertFalse("the both-owner desired document must be rejected",
                controller.reconcile(valid(1, "keyboard-en", "keyboard-ru")));
        for (AgentStatusDocument doc : publisher.documents) {
            assertEquals("a rejected document owns no agent slot: " + doc,
                    0, doc.agents().size());
        }
        assertFalse("no hook may survive a rejected document",
                SwitchModeForUserKeyHookAdapter.installed());
        publisher.documents.clear();
        hooks.reset();

        // Generation 2: keyboard-en ACTIVE through the REAL production
        // controller path — the full successful lifecycle, complete hook
        // set, one terminal ACTIVE/ready outcome.
        assertTrue(controller.reconcile(valid(2, "keyboard-en")));
        final AgentStatusDocument.Entry firstEnEntry = activeEntry("keyboard-en");
        Robolectric.flushForegroundThreadScheduler();
        assertTrue("the real EN save hook is armed", InputModeSaveHookAdapter.installed());
        assertTrue("the real EN globe hook is armed", SwitchModeForUserKeyHookAdapter.installed());
        assertFalse("no processKey registration belongs to EN",
                ImeHookAdapter.Registry.installed());
        assertFalse("no pool registration belongs to EN",
                SoftKeyPoolHookAdapter.Registry.installed());
        assertRuledSurface(true, 0);

        // The OEM input keeps working under the EN owner: KEY_Q commits "q"
        // through a real InputConnection exactly as the stock slice does.
        android.view.inputmethod.BaseInputConnection enConnection =
                new android.view.inputmethod.BaseInputConnection(
                        new android.widget.EditText(RuntimeEnvironment.getApplication()), true);
        android.view.KeyEvent enEvent =
                new android.view.KeyEvent(1000L, 1000L, android.view.KeyEvent.ACTION_DOWN,
                        android.view.KeyEvent.KEYCODE_Q, 0);
        assertTrue(new com.qinggan.app.qgime.EnglishInputProcessor()
                .processKey(enConnection, enEvent, false, true));
        assertEquals("the EN owner must commit the literal English glyph on KEY_Q",
                "q", String.valueOf(enConnection.getEditable()));

        // Generation 3: flip to keyboard-ru. The OLD EN owner must fully
        // unhook BEFORE the RU owner installs its first hook: no overlap,
        // journal proves the sequencing. review-1948 H3: the unhook proof is
        // the COMPLETE set of handles the EN owner installed (snapshotted
        // before the flip), not merely a non-prefix journal prefix.
        final Set<String> enOwnedHandles = hooks.installedHandles();
        assertTrue("the EN owner must have its hook set armed before the flip",
                !enOwnedHandles.isEmpty());
        hooks.reset();
        assertTrue(controller.reconcile(valid(3, "keyboard-ru")));
        Robolectric.flushForegroundThreadScheduler();
        final AgentStatusDocument.Entry ruEntry = activeEntry("keyboard-ru");
        int firstInstall = indexOr(hooks.journal, 0, "hook:");
        assertTrue("the flip must perform a real cleanup pass before the RU installs: "
                        + hooks.journal,
                firstInstall > 0);
        Set<String> unhookedByCleanup = new HashSet<>();
        for (int i = 0; i < firstInstall; i++) {
            String entry = hooks.journal.get(i);
            assertTrue("old-owner cleanup must precede the first new install: "
                            + hooks.journal,
                    entry.startsWith("unhook:"));
            unhookedByCleanup.add(entry.substring("unhook:".length()));
        }
        assertEquals("every EN-owned handle must be fully unhooked before the RU owner's "
                        + "first install (no partial cleanup): " + hooks.journal,
                enOwnedHandles, unhookedByCleanup);
        assertTrue("the full RU hook set must be armed", ImeHookAdapter.Registry.installed());
        assertTrue(SoftKeyPoolHookAdapter.Registry.installed());
        assertTrue(InputModeSaveHookAdapter.installed());
        assertTrue(SwitchModeForUserKeyHookAdapter.installed());

        // Flipping to RU via the real OEM globe entry keeps the globe
        // registration owned by the RU owner. review-1948 H3: the concrete
        // visible-keyboard/pool content proof lives in the mandatory
        // KeyboardRuOemSkbLoaderTest.skbPoolCachesSoftKeyboardsByIdAndResetClears
        // and KeyboardRuImeOemProcessKeySliceTest.hookedRuLayoutCommitsJcukenGlyphThroughRealInputConnection
        // leaves — this controller leaf claims ownership/lifecycle only and
        // no longer over-claims "the RU pool entry must build" (the builder
        // runs on the device against the real OEM objects).
        com.qinggan.app.qgime.InputModeSwitcher.getInstance().switchModeForUserKey(-2, false);
        Robolectric.flushForegroundThreadScheduler();
        assertTrue("the globe registration must stay owned by the RU owner after the flip",
                SwitchModeForUserKeyHookAdapter.installed());

        // The OEM input keeps working under the RU owner: the same keyCode
        // now goes through the RU processKey hook chain and must commit the
        // literal JCUKEN glyph (review-1948 H3 — a stock English pass-through
        // here means the RU owner never owned the key path).
        android.view.inputmethod.BaseInputConnection ruConnection =
                new android.view.inputmethod.BaseInputConnection(
                        new android.widget.EditText(RuntimeEnvironment.getApplication()), true);
        android.view.KeyEvent ruEvent =
                new android.view.KeyEvent(1000L, 1000L, android.view.KeyEvent.ACTION_DOWN,
                        android.view.KeyEvent.KEYCODE_Q, 0);
        assertTrue(new com.qinggan.app.qgime.EnglishInputProcessor()
                .processKey(ruConnection, ruEvent, false, true));
        assertEquals("the RU owner must commit the literal JCUKEN glyph on KEY_Q",
                "й", String.valueOf(ruConnection.getEditable()));

        // Generation 4: flip back to EN — the fresh EN lifecycle unhooks
        // the RU owner's complete set first, the EN owner installs again
        // and every registration ends owned solely by EN. review-1948 H3:
        // the same complete-set unhook proof as the EN→RU flip.
        final Set<String> ruOwnedHandles = hooks.installedHandles();
        assertTrue("the RU owner must have its hook set armed before the flip-back",
                !ruOwnedHandles.isEmpty());
        hooks.reset();
        assertTrue(controller.reconcile(valid(4, "keyboard-en")));
        Robolectric.flushForegroundThreadScheduler();
        final AgentStatusDocument.Entry finalEnEntry = activeEntry("keyboard-en");
        int firstInstallAgain = indexOr(hooks.journal, 0, "hook:");
        assertTrue("the flip-back must perform a real cleanup pass before the EN installs: "
                        + hooks.journal,
                firstInstallAgain > 0);
        Set<String> unhookedByFlipBack = new HashSet<>();
        for (int i = 0; i < firstInstallAgain; i++) {
            String entry = hooks.journal.get(i);
            assertTrue("RU-owner cleanup must precede the EN re-install: " + hooks.journal,
                    entry.startsWith("unhook:"));
            unhookedByFlipBack.add(entry.substring("unhook:".length()));
        }
        assertEquals("every RU-owned handle must be fully unhooked before the EN owner's "
                        + "re-install (no partial cleanup): " + hooks.journal,
                ruOwnedHandles, unhookedByFlipBack);
        assertTrue("the EN globe hook owns the globe after the flip-back",
                SwitchModeForUserKeyHookAdapter.installed());
        assertFalse("the RU processKey hook must be gone after the flip-back",
                ImeHookAdapter.Registry.installed());
        assertFalse("the RU pool hook must be gone after the flip-back",
                SoftKeyPoolHookAdapter.Registry.installed());
        assertRuledSurface(true, 0);

        // review-1948 H3: the terminal EN owner must still own the literal
        // English glyph — the same stock commit path as generation 2.
        android.view.inputmethod.BaseInputConnection enAgainConnection =
                new android.view.inputmethod.BaseInputConnection(
                        new android.widget.EditText(RuntimeEnvironment.getApplication()), true);
        android.view.KeyEvent enAgainEvent =
                new android.view.KeyEvent(1000L, 1000L, android.view.KeyEvent.ACTION_DOWN,
                        android.view.KeyEvent.KEYCODE_Q, 0);
        assertTrue(new com.qinggan.app.qgime.EnglishInputProcessor()
                .processKey(enAgainConnection, enAgainEvent, false, true));
        assertEquals("the terminal EN owner must commit the literal English glyph on KEY_Q",
                "q", String.valueOf(enAgainConnection.getEditable()));

        // review-tail-2212 H3: lifecycle generations of the EN and RU
        // instances must be strictly increasing across the three successful
        // flips — a reused lifecycleGeneration on an owner replacement would
        // mean a stale instance identity, not merely a reordered document.
        assertTrue("the first EN lifecycle generation must be positive",
                firstEnEntry.lifecycleGeneration() > 0);
        assertTrue("the RU lifecycle generation must strictly exceed the first EN one: "
                        + ruEntry,
                ruEntry.lifecycleGeneration() > firstEnEntry.lifecycleGeneration());
        assertTrue("the final EN lifecycle generation must strictly exceed the RU one: "
                        + finalEnEntry,
                finalEnEntry.lifecycleGeneration() > ruEntry.lifecycleGeneration());

        // review-tail-2212 H3: documentGeneration only proves the ordering of
        // the desired/status documents the test fed to the controller — it is
        // not an instance-identity proof (that is lifecycleGeneration above).
        long lastGeneration = Long.MIN_VALUE;
        for (AgentStatusDocument doc : publisher.documents) {
            assertTrue("status document generation must not regress: " + doc,
                    doc.documentGeneration() >= lastGeneration);
            lastGeneration = doc.documentGeneration();
        }
        assertEquals("the last published generation must be the flip-back generation",
                4L, lastGeneration);
    }

    private static int indexOr(List<String> journal, int fallback, String prefix) {
        for (int i = 0; i < journal.size(); i++) {
            if (journal.get(i).startsWith(prefix)) return i;
        }
        return fallback;
    }
}
