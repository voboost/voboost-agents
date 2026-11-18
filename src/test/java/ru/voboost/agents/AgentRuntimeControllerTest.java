package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentRuntimeControllerTest {
    @Test
    void unchangedReadinessStillPublishesFiftyFreshDocumentsWithoutRepeatedLogs() throws Exception {
        final List<String> logs = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        List<FakeAgent> created = new ArrayList<>();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);
        AgentLog.setSinkForTest(
                new AgentLog.Sink() {
                    public void write(long timestamp, int level, String source, String message) {
                        logs.add(source + ":" + message);
                    }
                });
        try {
            assertTrue(controller.reconcile(valid(1, "first")));
            int before = statuses.documents.size();
            logs.clear();
            java.lang.reflect.Method publish =
                    AgentRuntimeController.class.getDeclaredMethod("publishStatus");
            publish.setAccessible(true);
            for (int sample = 0; sample < 50; sample++) publish.invoke(controller);
            assertEquals(before + 50, statuses.documents.size());
            assertEquals(0, logs.size(), "unchanged readiness is not a new diagnostic event");
            assertTrue(controller.reconcile(valid(2, "first")));
            int changes = 0;
            for (String log : logs) if (log.contains("\"event\":\"status.change\"")) changes++;
            assertEquals(1, changes, "a new document generation owns its initial diagnostic");
            logs.clear();
            for (int sample = 0; sample < 50; sample++) publish.invoke(controller);
            assertEquals(0, logs.size());
            assertEquals(2, statuses.last().documentGeneration());
        } finally {
            AgentLog.setSinkForTest(null);
            controller.close();
        }
    }

    private static final Set<String> IDS =
            new HashSet<>(
                    Arrays.asList(
                            "first",
                            "second",
                            "vehicle-drive-forced-ev",
                            "vehicle-drive-pedestrian-warning",
                            "keyboard-ru",
                            "keyboard-en",
                            "settings",
                            "home-shortcuts-yandex",
                            "launcher-home-quick-apps",
                            "home-card-navigation"));

    @AfterEach
    void clearRegistry() {
        AgentContextRegistry.clear();
        AgentProfileState.clear();
    }

    private static AgentStartupApplication startupReceipt(long time) {
        return new AgentStartupApplication(
                AgentStartupApplication.Outcome.MATCHED_NOOP,
                "test-contract",
                "armed",
                Collections.singletonList(
                        new AgentStartupApplication.Semantic("forced-ev-active", true, true)),
                time);
    }

    private static AgentStartupApplication manySemanticsReceipt(String character) {
        List<AgentStartupApplication.Semantic> values = new ArrayList<>();
        for (int n = 0; n < 16; n++)
            values.add(new AgentStartupApplication.Semantic(n + character.repeat(90), true, true));
        return new AgentStartupApplication(
                AgentStartupApplication.Outcome.MATCHED_NOOP,
                "budget-contract",
                "armed",
                values,
                10);
    }

    @Test
    void optionalReceiptCannotOverflowDetailsOrBreakLaterReady() throws Exception {
        FakeAsyncAgent agent = new FakeAsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));
        agent.callback.application(manySemanticsReceipt("\u0001"));
        assertFalse(statuses.last().agents().get(0).details().has("startupApplication"));
        agent.callback.ready(new JSONObject().put("base", "kept"));
        assertEquals("active", statuses.last().agents().get(0).state());
        assertEquals("kept", statuses.last().agents().get(0).details().getString("base"));
        controller.close();
    }

    @Test
    void optionalReceiptsCannotOverflowWholeStatusDocument() throws Exception {
        Map<String, FakeAsyncAgent> agents = new LinkedHashMap<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                FakeAsyncAgent agent = new FakeAsyncAgent();
                                agents.put(id, agent);
                                return agent;
                            }
                        },
                        statuses);
        String[] ids = {"a", "b", "c", "d", "e", "f", "g", "h", "i"};
        controller.reconcile(
                validWithFacts(
                        1, AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"), ids));
        for (FakeAsyncAgent agent : agents.values())
            agent.callback.ready(new JSONObject().put("padding", "x".repeat(5000)));
        for (FakeAsyncAgent agent : agents.values())
            agent.callback.application(manySemanticsReceipt("x"));
        AgentStatusDocument document = statuses.last();
        assertEquals(9, document.agents().size());
        assertTrue(document.toBytes().length <= AgentStatusDocument.MAX_DOCUMENT_BYTES);
        for (AgentStatusDocument.Entry entry : document.agents()) {
            assertEquals("active", entry.state());
            assertEquals(5000, entry.details().getString("padding").length());
            assertFalse(entry.details().has("startupApplication"));
        }
        controller.close();
    }

    @Test
    void startupApplicationBeforeReadySurvivesReadyAndFirstReceiptIsImmutable() throws Exception {
        FakeAsyncAgent agent = new FakeAsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        assertTrue(controller.reconcile(valid(1, "first")));
        agent.callback.application(startupReceipt(10));
        assertFalse("active".equals(statuses.last().agents().get(0).state()));
        agent.callback.ready(new JSONObject());
        agent.callback.application(startupReceipt(20));
        JSONObject receipt =
                statuses.last().agents().get(0).details().getJSONObject("startupApplication");
        assertEquals(10, receipt.getLong("observedAtBootMs"));
        assertEquals("1", receipt.getString("documentGeneration"));
        assertEquals("active", statuses.last().agents().get(0).state());
        controller.close();
    }

    @Test
    void startupApplicationAfterReadyRejectedAcrossDocumentChangeAndStop() {
        FakeAsyncAgent agent = new FakeAsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        assertTrue(controller.reconcile(valid(1, "first")));
        agent.callback.ready(new JSONObject());
        agent.callback.application(startupReceipt(10));
        assertTrue(statuses.last().agents().get(0).details().has("startupApplication"));
        assertTrue(controller.reconcile(valid(2, "first")));
        agent.callback.application(startupReceipt(20));
        assertFalse(statuses.last().agents().get(0).details().has("startupApplication"));
        assertTrue(controller.reconcile(valid(3)));
        agent.callback.application(startupReceipt(30));
        assertTrue(statuses.last().agents().isEmpty());
        controller.close();
    }

    @Test
    void validEmptyStopsAgentsAndNewerSameContentReEnables() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);

        assertTrue(controller.reconcile(valid(1, "first")));
        assertEquals("active", statuses.last().agents().get(0).state());
        assertTrue(controller.reconcile(valid(2)));
        assertEquals(1, created.get(0).stops);
        assertTrue(statuses.last().agents().isEmpty());
        assertTrue(controller.reconcile(valid(3, "first")));
        assertEquals(2, created.size());
        assertEquals(3, statuses.last().documentGeneration());
    }

    /**
     * A10 -> D11 -> A10: a held older acknowledgement replayed after a newer desired
     * document became active must not stop the live D11 slots, clear the accepted hash,
     * or move the observed generation. The same-generation hash conflict still stops
     * everything (equivocation remains fail-closed).
     */
    @Test
    void staleAcknowledgementReplayAfterNewerDocumentKeepsCurrentRuntimeActive() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);

        assertTrue(controller.reconcile(valid(10, "first")));
        assertEquals(1, created.get(0).starts);
        assertTrue(controller.reconcile(valid(11, "first")));
        assertEquals(1, created.get(0).starts);
        assertEquals(11, controller.documentGeneration());

        // Held A10 ACK applied after D11 became active: no stop, no failure status.
        assertFalse(controller.reconcile(valid(10, "first")));
        assertTrue(
                controller.confirmMutation(valid(10, "first")),
                "a superseded correlated acknowledgement confirms persistence, not rollback");
        assertEquals(0, created.get(0).stops);
        assertEquals(11, controller.documentGeneration());
        assertNotNull(controller.acceptedHash());
        assertEquals("active", statuses.last().agents().get(0).state());

        // Identical replay of the current document remains an accepted no-op.
        assertTrue(controller.reconcile(valid(11, "first")));
        assertEquals(0, created.get(0).stops);

        // Same-generation different-hash equivocation still fails closed.
        assertFalse(controller.reconcile(valid(11, "second")));
        assertEquals(1, created.get(0).stops);
        assertNull(controller.acceptedHash());
        assertFalse(controller.confirmMutation(valid(10, "first")));
    }

    @Test
    void daemonCheckboxPresenceStartsStableAgentsWithEmptyOptionSlices() {
        for (String id :
                Arrays.asList(
                        "vehicle-drive-forced-ev",
                        "vehicle-drive-pedestrian-warning",
                        "keyboard-ru",
                        "keyboard-en")) {
            List<FakeAgent> created = new ArrayList<>();
            CapturingPublisher statuses = new CapturingPublisher();
            AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);

            assertTrue(controller.reconcile(valid(1, id)), id);
            assertEquals(1, created.size(), id);
            assertEquals(1, created.get(0).starts, id);
            assertTrue(created.get(0).startedConfig.enabled(), id);
            assertEquals("{}", created.get(0).startedConfig.raw(), id);
            assertEquals("active", statuses.last().agents().get(0).state(), id);
        }
    }

    @Test
    void unchangedAgentsUpdateInPlaceWhenOtherAgentsAreAddedOrRemoved() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);

        assertTrue(controller.reconcile(valid(1, "first")));
        FakeAgent first = created.get(0);

        assertTrue(controller.reconcile(valid(2, "first", "second")));
        FakeAgent second = created.get(1);
        assertEquals(1, first.starts);
        assertEquals(0, first.stops);
        assertEquals(1, first.configChanges);

        assertTrue(controller.reconcile(valid(3, "second")));
        assertEquals(1, first.stops);
        assertEquals(0, second.stops);
        assertEquals(1, second.configChanges);
    }

    @Test
    void runtimeFactChangeRestartsContextInsteadOfUpdatingItInPlace() {
        List<FakeAgent> created = new ArrayList<>();
        AgentRuntimeController controller =
                controller(new CreatingResolver(created), new CapturingPublisher());

        assertTrue(
                controller.reconcile(
                        validWithFacts(
                                1,
                                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                                "first")));
        assertTrue(
                controller.reconcile(
                        validWithFacts(
                                2,
                                AgentRuntimeFacts.known("8155", "dreamer", 9, "hybrid", "china"),
                                "first")));

        assertEquals(2, created.size());
        assertEquals(1, created.get(0).stops);
        assertEquals(0, created.get(0).configChanges);
    }

    @Test
    void russianToEnglishTransitionStopsDeclaredOwnerBeforeReplacementStarts() {
        assertDeclaredConflictTransition("keyboard-ru", "keyboard-en");
    }

    @Test
    void englishToRussianTransitionStopsDeclaredOwnerBeforeReplacementStarts() {
        assertDeclaredConflictTransition("keyboard-en", "keyboard-ru");
    }

    /**
     * review-069 R8 (naming fixed in review-0901 F3): each process owns its
     * own controller identity. Two processes — the primary IME process
     * com.qinggan.app.qgime and the SECOND IME process
     * com.qinggan.app.qgime.second, the real catalog targets (the retained
     * second-fixture passport: a separate package/process, same system
     * UID) — reconcile CONFLICTING desired keyboard owners — keyboard-ru
     * in one process, keyboard-en in the other — and neither process's
     * cleanup/replacement sequencing may leak into the other: each
     * process's agents stay started, each process has its own
     * cleanup-before-replacement order when its own desired flips, and the
     * conflicting desired in the OTHER process never stops THIS process's
     * live agent. GENERIC controller semantics (fake resolver/agents by
     * design); the real-agent second-target chains live in
     * KeyboardRuSecondTargetVisibleKeyboardChainTest and
     * KeyboardEnPublicOemLifecycleChainSecondTargetTest, and the real agents
     * driven through THIS production controller path on the second identity
     * (fail-closed per flip on the host JVM, declared native boundary) in
     * KeyboardRuSecondTargetControllerOwnershipTest.
     */
    @Test
    void secondProcessOwnsItsIdentityAndConflictingDesiredStaysScoped() {
        TransitionResolver primaryResolver = new TransitionResolver(null);
        CapturingPublisher primaryStatuses = new CapturingPublisher();
        AgentRuntimeController primary =
                new AgentRuntimeController(
                        "com.qinggan.app.qgime",
                        primaryResolver,
                        primaryStatuses,
                        "generation",
                        "catalog");

        TransitionResolver secondResolver = new TransitionResolver(null);
        CapturingPublisher secondStatuses = new CapturingPublisher();
        AgentRuntimeController second =
                new AgentRuntimeController(
                        "com.qinggan.app.qgime.second",
                        secondResolver,
                        secondStatuses,
                        "generation",
                        "catalog");

        // The primary process holds keyboard-en; the SECOND process holds
        // the conflicting keyboard-ru desired — its own source identity.
        assertTrue(primary.reconcile(valid(1, "keyboard-en")));
        assertTrue(second.reconcile(valid(1, "keyboard-ru")));
        assertEquals(0, primaryResolver.latest("keyboard-en").stops);
        assertEquals(1, secondResolver.latest("keyboard-ru").starts);

        // The second process's own cleanup-before-replacement order when
        // ITS desired flips to keyboard-en: stop:ru strictly before
        // start:en, no overlap — the same per-process sequencing the
        // single-process transition leaves pin.
        secondResolver.events.clear();
        assertTrue(second.reconcile(valid(2, "keyboard-en")));
        assertEquals(Arrays.asList("stop:keyboard-ru", "start:keyboard-en"), secondResolver.events);
        assertFalse(secondResolver.overlapDetected);

        // The conflicting desired living in the SECOND process never
        // stopped the PRIMARY process's keyboard-en agent.
        assertEquals(0, primaryResolver.latest("keyboard-en").stops);
        assertEquals("active", primaryStatuses.last().agents().get(0).state());
        assertEquals("active", secondStatuses.last().agents().get(0).state());
    }

    @Test
    void invalidCandidateStopsManagedEffectsAndKeepsFailureReason() {
        FakeAgent agent = new FakeAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));

        controller.reconcile(AgentPlanUpdate.invalid("hash", "invalid-desired-document"));

        assertEquals(1, agent.stops);
        assertEquals("failed", statuses.last().agents().get(0).state());
        assertEquals("invalid-desired-document", statuses.last().agents().get(0).reason());
    }

    @Test
    void removedDocumentStopsManagedEffects() {
        FakeAgent agent = new FakeAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));

        controller.reconcile(AgentPlanUpdate.removed());

        assertEquals(1, agent.stops);
        assertEquals("desired-document-removed", statuses.last().agents().get(0).reason());
    }

    @Test
    void sameValidBytesCanReEnableAfterAnInvalidCandidate() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);
        AgentPlanUpdate.ValidDesiredAgents desired = valid(1, "first");
        controller.reconcile(desired);
        controller.reconcile(AgentPlanUpdate.invalid("candidate", "invalid-desired-document"));

        assertTrue(controller.reconcile(desired));

        assertEquals(2, created.size());
        assertEquals("active", statuses.last().agents().get(0).state());
    }

    @Test
    void asynchronousReadinessIsFencedAcrossStop() {
        FakeAsyncAgent agent = new FakeAsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));
        assertEquals("waiting", statuses.last().agents().get(0).state());

        controller.reconcile(valid(2));
        agent.callback.ready(new JSONObject());

        assertEquals(1, agent.cancellations);
        assertTrue(statuses.last().agents().isEmpty());
    }

    @Test
    void coResidentAsyncResultsRemainIndependent() {
        FakeAsyncAgent first = new FakeAsyncAgent();
        FakeAsyncAgent second = new FakeAsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new PairResolver(first, second), statuses);
        controller.reconcile(valid(1, "first", "second"));

        first.callback.ready(new JSONObject());
        second.callback.failed("initial-sync-failed", new JSONObject());

        assertEquals(2, statuses.last().agents().size());
        assertEquals("active", statuses.last().agents().get(0).state());
        assertEquals("failed", statuses.last().agents().get(1).state());
        assertEquals("initial-sync-failed", statuses.last().agents().get(1).reason());
    }

    @Test
    void synchronousFailedCompletionCancelsTheReturnedStartHandle() {
        SynchronouslyFailingAsyncAgent agent = new SynchronouslyFailingAsyncAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);

        controller.reconcile(valid(1, "first"));

        assertEquals(1, agent.cancellations);
        assertEquals("failed", statuses.last().agents().get(0).state());
    }

    @Test
    void callbackFaultChannelPublishesRetryableClearAndTerminalStates() throws Exception {
        ContextCapturingAgent agent = new ContextCapturingAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));

        agent.context.reportRetryableFault(
                "font-patch", "font-patch-retryable", new JSONObject().put("failureAttempt", 1));
        assertTrue(statuses.awaitLatestReason("font-patch-retryable", 3, TimeUnit.SECONDS));
        assertEquals("active", statuses.last().agents().get(0).state());
        assertEquals(1, statuses.last().agents().get(0).details().getInt("failureAttempt"));

        agent.context.clearFault("font-patch");
        assertTrue(statuses.awaitLatestReason("ready", 3, TimeUnit.SECONDS));
        assertEquals("active", statuses.last().agents().get(0).state());

        agent.context.reportTerminalFault(
                "keyboard-hook",
                "keyboard-callback-failed",
                new JSONObject().put("event", "layout.update"));
        assertTrue(statuses.awaitLatestReason("keyboard-callback-failed", 3, TimeUnit.SECONDS));
        assertEquals("failed", statuses.last().agents().get(0).state());
    }

    @Test
    void stoppedLifecycleRejectsLateFaultAndFreshLifecycleStartsReady() throws Exception {
        List<ContextCapturingAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller =
                controller(
                        new AgentRuntimeController.AgentResolver() {
                            @Override
                            public Agent create(String id) {
                                ContextCapturingAgent agent = new ContextCapturingAgent();
                                created.add(agent);
                                return agent;
                            }
                        },
                        statuses);
        controller.reconcile(valid(1, "first"));
        AgentContext oldContext = created.get(0).context;
        controller.reconcile(valid(2));
        controller.reconcile(valid(3, "first"));

        oldContext.reportTerminalFault("late-hook", "late-callback-failed", new JSONObject());

        assertEquals(2, created.size());
        assertEquals("active", statuses.last().agents().get(0).state());
        assertEquals("ready", statuses.last().agents().get(0).reason());
        assertTrue(created.get(1).context != oldContext);
    }

    @Test
    void callbackFaultReasonAndDetailsAreBoundedBeforePublication() throws Exception {
        ContextCapturingAgent agent = new ContextCapturingAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));

        StringBuilder oversizedReason = new StringBuilder();
        StringBuilder oversizedDetails = new StringBuilder();
        for (int index = 0; index < 512; index++) oversizedReason.append('r');
        for (int index = 0; index < AgentStatusDocument.MAX_DETAILS_BYTES * 2; index++) {
            oversizedDetails.append('d');
        }
        agent.context.reportTerminalFault(
                "callback",
                oversizedReason.toString(),
                new JSONObject().put("payload", oversizedDetails.toString()));

        assertTrue(statuses.awaitLatestReason(repeat('r', 128), 3, TimeUnit.SECONDS));
        AgentStatusDocument.Entry entry = statuses.last().agents().get(0);
        assertEquals("failed", entry.state());
        assertTrue(
                entry.reason().getBytes(StandardCharsets.UTF_8).length
                        <= AgentStatusDocument.MAX_REASON_BYTES);
        assertTrue(entry.details().getBoolean("detailsDropped"));
    }

    @Test
    void settingsAgentStartObservesCandidateProjectionInsteadOfPreviousGeneration() {
        AgentProfile previous = projection("ru");
        AgentProfile candidate = projection("en");
        AgentProfileState.publish(previous);
        ProjectionCapturingAgent agent = new ProjectionCapturingAgent();
        AgentRuntimeController controller =
                controller(new FixedResolver(agent), new CapturingPublisher());

        assertTrue(controller.reconcile(validWithProjection(2, candidate, "settings")));

        assertSame(candidate, agent.projectionAtStart);
        assertSame(candidate, AgentProfileState.latest());
    }

    @Test
    void rejectedDocumentsRevokeSettingsProjectionWithoutPublishingTheirCandidate() {
        final List<AgentProfile> published = new ArrayList<>();
        AgentProfileState.Listener listener =
                new AgentProfileState.Listener() {
                    @Override
                    public void onProjection(AgentProfile projection) {
                        published.add(projection);
                    }
                };
        AgentProfileState.subscribe(listener);
        try {
            AgentRuntimeController controller =
                    controller(
                            new CreatingResolver(new ArrayList<FakeAgent>()),
                            new CapturingPublisher());
            AgentProfile accepted = projection("ru");
            assertTrue(controller.reconcile(validWithProjection(2, accepted, "settings")));
            assertEquals(1, published.size());

            assertTrue(!controller.reconcile(validWithProjection(1, projection("en"), "settings")));
            assertEquals(1, published.size());

            assertTrue(
                    !controller.reconcile(
                            validWithProjection(
                                    3,
                                    projection("en"),
                                    "settings",
                                    "keyboard-ru",
                                    "keyboard-en")));
            assertEquals(1, published.size());
            assertNull(AgentProfileState.latest());
        } finally {
            AgentProfileState.unsubscribe(listener);
        }
    }

    @Test
    void omittedSettingsDocumentRevokesThePreviousHostAndProfile() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);
        AgentProfile generationN = projection("ru");
        assertTrue(controller.reconcile(validWithProjection(1, generationN, "settings")));
        assertSame(generationN, AgentProfileState.latest());

        assertTrue(controller.reconcile(valid(2)));

        assertNull(AgentProfileState.latest());
        assertEquals(1, created.size());
        assertEquals(1, created.get(0).stops);
        assertTrue(statuses.last().agents().isEmpty());
        assertEquals(2, statuses.last().documentGeneration());
        assertNull(AgentContextRegistry.agent("settings"));
    }

    @Test
    void hiddenAndNoneProfilesCannotStartAFreshSettingsHost() {
        for (String startup : new String[] {"hidden", "none"}) {
            List<FakeAgent> created = new ArrayList<>();
            AgentRuntimeController controller =
                    controller(new CreatingResolver(created), new CapturingPublisher());
            AgentProfile profile =
                    AgentProfile.create(startup, new LinkedHashMap<String, Boolean>());
            assertFalse(controller.reconcile(validWithProjection(1, profile, "settings")));
            assertTrue(created.isEmpty());
            assertNull(AgentProfileState.latest());
            controller.close();
        }
    }

    @Test
    void liveSettingsPublishesCurrentStartupWithoutStartingAnotherLifecycle() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);
        assertTrue(controller.reconcile(validWithProjection(1, projection("en"), "settings")));
        int revision = 2;
        for (String startup : new String[] {"hidden", "interface", "none"}) {
            AgentProfile profile =
                    AgentProfile.create(startup, new LinkedHashMap<String, Boolean>());
            assertTrue(controller.reconcile(validWithProjection(revision++, profile, "settings")));
            assertSame(profile, AgentProfileState.latest());
            assertEquals(startup, AgentProfileState.latest().startup());
            assertEquals(1, created.size());
            assertEquals(0, created.get(0).stops);
            assertSame(created.get(0), AgentContextRegistry.agent("settings"));
            assertEquals(1, statuses.last().agents().get(0).lifecycleGeneration());
        }
        assertTrue(controller.reconcile(validUninstallCleanup(revision)));
        assertNull(AgentProfileState.latest());
        assertEquals(1, created.get(0).stops);
        controller.close();
    }

    @Test
    void waitingAndFailedSettingsCannotBeRestartedByARetainedProfile() {
        for (Agent agent :
                new Agent[] {new FakeAsyncAgent(), new SynchronouslyFailingAsyncAgent()}) {
            CountingFixedResolver resolver = new CountingFixedResolver(agent);
            AgentRuntimeController controller = controller(resolver, new CapturingPublisher());
            assertTrue(controller.reconcile(validWithProjection(1, projection("en"), "settings")));
            AgentProfile profile =
                    AgentProfile.create("hidden", new LinkedHashMap<String, Boolean>());
            assertFalse(controller.reconcile(validWithProjection(2, profile, "settings")));
            assertEquals(1, resolver.creations);
            assertNull(AgentProfileState.latest());
            controller.close();
        }
    }

    @Test
    void retainedSettingsCannotRestartForChangedFactsOrCleanup() {
        for (boolean cleanup : new boolean[] {false, true}) {
            List<FakeAgent> created = new ArrayList<>();
            AgentRuntimeController controller =
                    controller(new CreatingResolver(created), new CapturingPublisher());
            AgentPlanUpdate.ValidDesiredAgents initial =
                    validWithProjection(1, projection("en"), "settings");
            assertTrue(controller.reconcile(initial));
            AgentProfile profile =
                    AgentProfile.create("none", new LinkedHashMap<String, Boolean>());
            AgentRuntimeFacts facts =
                    cleanup
                            ? initial.runtimeFacts()
                            : AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china");
            assertFalse(
                    controller.reconcile(
                            new AgentPlanUpdate.ValidDesiredAgents(
                                    2,
                                    "generation",
                                    "catalog",
                                    "changed-facts-or-cleanup",
                                    initial.agents(),
                                    facts,
                                    profile,
                                    cleanup)));
            assertEquals(1, created.size());
            assertEquals(1, created.get(0).stops);
            assertNull(AgentProfileState.latest());
            controller.close();
        }
    }

    @Test
    void uninstallCleanupDocumentStopsTheLiveSettingsHost() {
        List<FakeAgent> created = new ArrayList<>();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new CreatingResolver(created), statuses);
        AgentProfile generationN = projection("ru");
        assertTrue(controller.reconcile(validWithProjection(1, generationN, "settings")));

        // The ephemeral uninstall disable-all document is the one omission
        // that must stop the resident settings host mid-session: the
        // privileged teardown has to prove a stopped host in this session.
        assertTrue(controller.reconcile(validUninstallCleanup(2)));

        assertNull(AgentProfileState.latest());
        assertEquals(1, created.size());
        assertEquals(1, created.get(0).stops);
        assertTrue(statuses.last().agents().isEmpty());
        assertNull(AgentContextRegistry.agent("settings"));
    }

    @Test
    void omittedProjectionCannotReactivateSettingsOrReuseGenerationN() {
        List<FakeAgent> created = new ArrayList<>();
        AgentRuntimeController controller =
                controller(new CreatingResolver(created), new CapturingPublisher());
        AgentProfile generationN = projection("ru");
        assertTrue(controller.reconcile(validWithProjection(1, generationN, "settings")));

        assertFalse(
                controller.reconcile(
                        validWithFacts(
                                2,
                                AgentRuntimeFacts.allUnknown(
                                        AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                                "settings")));

        assertNull(AgentProfileState.latest());
        assertEquals(1, created.size());
        assertEquals(1, created.get(0).stops);
    }

    @Test
    void failedStopPublishesPendingCleanupAndRetriesUntilConfirmed() throws Exception {
        RetryingStopAgent agent = new RetryingStopAgent(2);
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));

        controller.reconcile(valid(2));

        assertTrue(agent.cleaned.await(3, TimeUnit.SECONDS));
        assertEquals(3, agent.stops);
        assertTrue(statuses.sawReason("agent-cleanup-pending"));
        assertTrue(statuses.awaitEmpty(3, TimeUnit.SECONDS));
    }

    @Test
    void exhaustedCleanupRetriesRemainVisibleAsTerminalFailure() throws Exception {
        RetryingStopAgent agent = new RetryingStopAgent(Integer.MAX_VALUE);
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));

        controller.reconcile(valid(2));

        assertTrue(statuses.awaitReason("agent-cleanup-failed", 3, TimeUnit.SECONDS));
        assertEquals(4, agent.stops, "one stop plus three bounded cleanup attempts");
        assertEquals("agent-cleanup-failed", statuses.last().agents().get(0).reason());
    }

    @Test
    void sameIdReplacementWaitsForConfirmedCleanupThenStartsAutomatically() throws Exception {
        ControlledCleanupAgent first = new ControlledCleanupAgent();
        RestartResolver resolver = new RestartResolver(first);
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(resolver, statuses);
        controller.reconcile(valid(1, "first"));

        controller.reconcile(valid(2));
        controller.reconcile(valid(3, "first"));

        assertEquals(1, resolver.creations);
        assertTrue(statuses.sawReason("agent-cleanup-pending"));
        first.allowCleanup = true;
        assertTrue(resolver.replacementCreated.await(3, TimeUnit.SECONDS));
        assertEquals(2, resolver.creations);
        assertTrue(statuses.awaitReason("ready", 3, TimeUnit.SECONDS));
    }

    @Test
    void declaredConflictReplacementWaitsForCleanupRetryWithoutStoppingUnrelatedAgent()
            throws Exception {
        TransitionResolver resolver = new TransitionResolver("keyboard-ru");
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(resolver, statuses);
        controller.reconcile(valid(1, "first", "keyboard-ru"));
        TransitionAgent unrelated = resolver.latest("first");
        resolver.events.clear();

        controller.reconcile(valid(2, "first", "keyboard-en"));

        assertTrue(statuses.sawReason("agent-cleanup-pending"));
        assertNull(resolver.latest("keyboard-en"));
        assertEquals(0, unrelated.stops);
        assertEquals(1, unrelated.configChanges);
        resolver.controlled.allowCleanup = true;
        assertTrue(resolver.replacementStarted.await(3, TimeUnit.SECONDS));

        int cleanup = resolver.events.lastIndexOf("stop:keyboard-ru");
        int replacement = resolver.events.indexOf("start:keyboard-en");
        assertTrue(cleanup >= 0);
        assertTrue(replacement > cleanup);
        assertFalse(resolver.overlapDetected);
        assertEquals(0, unrelated.stops);
    }

    @Test
    void invalidDocumentCannotHideAnExhaustedCleanupFailure() throws Exception {
        ControlledCleanupAgent agent = new ControlledCleanupAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));
        controller.reconcile(valid(2));
        assertTrue(statuses.awaitReason("agent-cleanup-failed", 3, TimeUnit.SECONDS));

        controller.reconcile(AgentPlanUpdate.invalid("candidate", "invalid-desired-document"));

        assertEquals("agent-cleanup-failed", statuses.last().agents().get(0).reason());
    }

    @Test
    void laterSameGenerationRequestAcknowledgesDelayedCleanupSuccess() throws Exception {
        ControlledCleanupAgent agent = new ControlledCleanupAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(new FixedResolver(agent), statuses);
        controller.reconcile(valid(1, "first"));
        AgentPlanUpdate.ValidDesiredAgents disabled = valid(2);
        controller.reconcile(disabled);
        assertTrue(statuses.awaitReason("agent-cleanup-failed", 3, TimeUnit.SECONDS));
        agent.allowCleanup = true;

        assertTrue(controller.reconcile(disabled));

        assertEquals(5, agent.stops, "terminal probe confirms the delayed main-thread cleanup");
        assertTrue(statuses.awaitEmpty(3, TimeUnit.SECONDS));
    }

    @Test
    void fatalStartAndConfigErrorsEscapeContainmentWithoutRestart() {
        final FatalLifecycleAgent startFatal = new FatalLifecycleAgent(FatalPoint.START);
        final AgentRuntimeController startController =
                controller(new FixedResolver(startFatal), new CapturingPublisher());
        assertThrows(
                ThreadDeath.class,
                new Executable() {
                    @Override
                    public void execute() {
                        startController.reconcile(valid(1, "first"));
                    }
                });
        assertEquals(0, startFatal.stops);

        final FatalLifecycleAgent configFatal = new FatalLifecycleAgent(FatalPoint.CONFIG);
        final AgentRuntimeController configController =
                controller(new FixedResolver(configFatal), new CapturingPublisher());
        assertTrue(configController.reconcile(valid(1, "first")));
        assertThrows(
                FatalVmError.class,
                new Executable() {
                    @Override
                    public void execute() {
                        configController.reconcile(valid(2, "first"));
                    }
                });
        assertEquals(0, configFatal.stops);
    }

    @Test
    void fatalCancelAndStopErrorsEscapeWithoutCleanupRetry() {
        final FatalAsyncAgent cancelFatal = new FatalAsyncAgent();
        final AgentRuntimeController cancelController =
                controller(new FixedResolver(cancelFatal), new CapturingPublisher());
        assertTrue(cancelController.reconcile(valid(1, "first")));
        assertThrows(
                ThreadDeath.class,
                new Executable() {
                    @Override
                    public void execute() {
                        cancelController.reconcile(valid(2));
                    }
                });
        assertEquals(0, cancelFatal.stops);

        final FatalLifecycleAgent stopFatal = new FatalLifecycleAgent(FatalPoint.STOP);
        final CapturingPublisher statuses = new CapturingPublisher();
        final AgentRuntimeController stopController =
                controller(new FixedResolver(stopFatal), statuses);
        assertTrue(stopController.reconcile(valid(1, "first")));
        assertThrows(
                FatalVmError.class,
                new Executable() {
                    @Override
                    public void execute() {
                        stopController.reconcile(valid(2));
                    }
                });
        assertFalse(statuses.sawReason("agent-cleanup-pending"));
    }

    @Test
    void fatalCleanupRetryDoesNotAdvanceReplacementOrPublishTerminalContainment() throws Exception {
        FatalRetryAgent agent = new FatalRetryAgent();
        CapturingPublisher statuses = new CapturingPublisher();
        CountingFixedResolver resolver = new CountingFixedResolver(agent);
        AgentRuntimeController controller = controller(resolver, statuses);
        assertTrue(controller.reconcile(valid(1, "first")));

        assertTrue(controller.reconcile(valid(2)));
        assertTrue(controller.reconcile(valid(3, "first")));

        assertTrue(agent.fatalAttempt.await(3, TimeUnit.SECONDS));
        assertEquals(1, resolver.creations);
        assertTrue(statuses.sawReason("agent-cleanup-pending"));
        assertFalse(statuses.sawReason("agent-cleanup-failed"));
    }

    private static AgentRuntimeController controller(
            AgentRuntimeController.AgentResolver resolver, CapturingPublisher publisher) {
        return new AgentRuntimeController("process", resolver, publisher, "generation", "catalog");
    }

    private static void assertDeclaredConflictTransition(String oldId, String replacementId) {
        TransitionResolver resolver = new TransitionResolver(null);
        CapturingPublisher statuses = new CapturingPublisher();
        AgentRuntimeController controller = controller(resolver, statuses);
        assertTrue(controller.reconcile(valid(1, "first", oldId)));
        TransitionAgent unrelated = resolver.latest("first");
        resolver.events.clear();

        assertTrue(controller.reconcile(valid(2, "first", replacementId)));

        assertEquals(
                Arrays.asList("stop:" + oldId, "config:first", "start:" + replacementId),
                resolver.events);
        assertFalse(resolver.overlapDetected);
        assertEquals(1, unrelated.starts);
        assertEquals(0, unrelated.stops);
        assertEquals(1, unrelated.configChanges);
        assertEquals("active", statuses.last().agents().get(0).state());
        assertEquals("active", statuses.last().agents().get(1).state());
    }

    private static AgentPlanUpdate.ValidDesiredAgents validUninstallCleanup(long generation) {
        String json =
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                        + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                        + generation
                        + ",\"runtimeFacts\":{"
                        + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                        + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                        + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":true,\"agents\":[]}";
        return (AgentPlanUpdate.ValidDesiredAgents)
                AgentPlan.parse(
                        json.getBytes(StandardCharsets.UTF_8), IDS, "generation", "catalog");
    }

    private static AgentPlanUpdate.ValidDesiredAgents valid(long generation, String... ids) {
        StringBuilder entries = new StringBuilder();
        for (String id : ids) {
            if (entries.length() > 0) entries.append(',');
            entries.append("{\"id\":\"").append(id).append("\",\"enabled\":true,\"config\":{}}");
        }
        String json =
                "{\"schemaVersion\":1,\"generationId\":\"generation\","
                        + "\"catalogSha256\":\"catalog\",\"documentGeneration\":"
                        + generation
                        + ",\"runtimeFacts\":{"
                        + "\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                        + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},"
                        + "\"market\":{\"value\":\"china\"}},\"uninstallCleanup\":false,\"agents\":["
                        + entries
                        + "]}";
        return (AgentPlanUpdate.ValidDesiredAgents)
                AgentPlan.parse(
                        json.getBytes(StandardCharsets.UTF_8), IDS, "generation", "catalog");
    }

    private static AgentPlanUpdate.ValidDesiredAgents validWithFacts(
            long generation, AgentRuntimeFacts facts, String... ids) {
        Map<String, AgentConfig> agents = new LinkedHashMap<>();
        for (String id : ids) agents.put(id, new AgentConfig(new JSONObject(), true));
        return new AgentPlanUpdate.ValidDesiredAgents(
                generation,
                "generation",
                "catalog",
                "hash-" + generation + "-" + facts.hashCode(),
                agents,
                facts);
    }

    private static AgentPlanUpdate.ValidDesiredAgents validWithProjection(
            long generation, AgentProfile projection, String... ids) {
        Map<String, AgentConfig> agents = new LinkedHashMap<>();
        for (String id : ids) agents.put(id, new AgentConfig(new JSONObject(), true));
        return new AgentPlanUpdate.ValidDesiredAgents(
                generation,
                "generation",
                "catalog",
                "hash-" + generation + "-" + java.util.Arrays.toString(ids),
                agents,
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                projection);
    }

    private static AgentProfile projection(String language) {
        return AgentProfile.create("interface", new LinkedHashMap<String, Boolean>());
    }

    private static String repeat(char value, int count) {
        StringBuilder repeated = new StringBuilder(count);
        for (int index = 0; index < count; index++) repeated.append(value);
        return repeated.toString();
    }

    private static final class CapturingPublisher
            implements AgentRuntimeController.StatusPublisher {
        final List<AgentStatusDocument> documents = new ArrayList<>();

        @Override
        public synchronized void publish(AgentStatusDocument document) {
            documents.add(document);
            notifyAll();
        }

        synchronized AgentStatusDocument last() {
            return documents.get(documents.size() - 1);
        }

        synchronized boolean sawReason(String reason) {
            for (AgentStatusDocument document : documents) {
                for (AgentStatusDocument.Entry entry : document.agents()) {
                    if (reason.equals(entry.reason())) return true;
                }
            }
            return false;
        }

        synchronized boolean awaitReason(String reason, long timeout, TimeUnit unit)
                throws InterruptedException {
            long deadline = System.nanoTime() + unit.toNanos(timeout);
            while (!sawReason(reason)) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return false;
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            }
            return true;
        }

        synchronized boolean awaitLatestReason(String reason, long timeout, TimeUnit unit)
                throws InterruptedException {
            long deadline = System.nanoTime() + unit.toNanos(timeout);
            while (documents.isEmpty()
                    || last().agents().isEmpty()
                    || !reason.equals(last().agents().get(0).reason())) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return false;
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            }
            return true;
        }

        synchronized boolean awaitEmpty(long timeout, TimeUnit unit) throws InterruptedException {
            long deadline = System.nanoTime() + unit.toNanos(timeout);
            while (documents.isEmpty() || !last().agents().isEmpty()) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return false;
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            }
            return true;
        }
    }

    private static final class CreatingResolver implements AgentRuntimeController.AgentResolver {
        private final List<FakeAgent> created;

        CreatingResolver(List<FakeAgent> created) {
            this.created = created;
        }

        @Override
        public Agent create(String id) {
            FakeAgent agent = new FakeAgent();
            created.add(agent);
            return agent;
        }
    }

    private static final class FixedResolver implements AgentRuntimeController.AgentResolver {
        private final Agent agent;

        FixedResolver(Agent agent) {
            this.agent = agent;
        }

        @Override
        public Agent create(String id) {
            return agent;
        }
    }

    private static final class CountingFixedResolver
            implements AgentRuntimeController.AgentResolver {
        private final Agent agent;
        int creations;

        CountingFixedResolver(Agent agent) {
            this.agent = agent;
        }

        @Override
        public Agent create(String id) {
            creations++;
            return agent;
        }
    }

    private static final class PairResolver implements AgentRuntimeController.AgentResolver {
        private final Agent first;
        private final Agent second;

        PairResolver(Agent first, Agent second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public Agent create(String id) {
            return "first".equals(id) ? first : second;
        }
    }

    private static final class RestartResolver implements AgentRuntimeController.AgentResolver {
        final ControlledCleanupAgent first;
        final CountDownLatch replacementCreated = new CountDownLatch(1);
        int creations;

        RestartResolver(ControlledCleanupAgent first) {
            this.first = first;
        }

        @Override
        public Agent create(String id) {
            creations++;
            if (creations == 1) return first;
            replacementCreated.countDown();
            return new FakeAgent();
        }
    }

    private static final class TransitionResolver implements AgentRuntimeController.AgentResolver {
        final List<String> events = Collections.synchronizedList(new ArrayList<String>());
        final Set<String> active = Collections.synchronizedSet(new HashSet<String>());
        final Map<String, TransitionAgent> latest =
                Collections.synchronizedMap(new LinkedHashMap<String, TransitionAgent>());
        final String controlledId;
        final CountDownLatch replacementStarted = new CountDownLatch(1);
        ControlledTransitionAgent controlled;
        volatile boolean overlapDetected;

        TransitionResolver(String controlledId) {
            this.controlledId = controlledId;
        }

        @Override
        public Agent create(String id) {
            TransitionAgent agent;
            if (id.equals(controlledId) && controlled == null) {
                controlled = new ControlledTransitionAgent(id, this);
                agent = controlled;
            } else {
                agent = new TransitionAgent(id, this);
            }
            latest.put(id, agent);
            return agent;
        }

        TransitionAgent latest(String id) {
            return latest.get(id);
        }

        synchronized void started(TransitionAgent agent) {
            for (String activeId : active) {
                if (AgentOwnershipPolicy.conflicts(activeId, agent.id)) {
                    overlapDetected = true;
                }
            }
            active.add(agent.id);
            events.add("start:" + agent.id);
            if (controlledId != null && !controlledId.equals(agent.id)) {
                if (AgentOwnershipPolicy.conflicts(controlledId, agent.id)) {
                    replacementStarted.countDown();
                }
            }
        }

        synchronized void stopped(TransitionAgent agent) {
            active.remove(agent.id);
            events.add("stop:" + agent.id);
        }
    }

    private static class TransitionAgent extends FakeAgent {
        final String id;
        final TransitionResolver resolver;

        TransitionAgent(String id, TransitionResolver resolver) {
            this.id = id;
            this.resolver = resolver;
        }

        @Override
        public void start(AgentContext context) {
            super.start(context);
            resolver.started(this);
        }

        @Override
        public void stop() {
            super.stop();
            resolver.stopped(this);
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            super.onConfigChanged(config);
            resolver.events.add("config:" + id);
        }
    }

    private static final class ControlledTransitionAgent extends TransitionAgent {
        volatile boolean allowCleanup;

        ControlledTransitionAgent(String id, TransitionResolver resolver) {
            super(id, resolver);
        }

        @Override
        public void stop() {
            stops++;
            resolver.events.add("stop-attempt:" + id);
            if (!allowCleanup) throw new IllegalStateException("cleanup-not-yet-allowed");
            resolver.stopped(this);
        }
    }

    private static class FakeAgent implements Agent {
        @Override
        public AgentStopMode stopMode() {
            return AgentStopMode.IN_PLACE;
        }

        int starts;
        int stops;
        int configChanges;
        AgentConfig startedConfig;

        @Override
        public void start(AgentContext context) {
            starts++;
            startedConfig = context.config();
        }

        @Override
        public void stop() {
            stops++;
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            configChanges++;
        }
    }

    private enum FatalPoint {
        START,
        CONFIG,
        STOP
    }

    private static final class FatalVmError extends VirtualMachineError {}

    private static final class FatalLifecycleAgent extends FakeAgent {
        private final FatalPoint point;

        FatalLifecycleAgent(FatalPoint point) {
            this.point = point;
        }

        @Override
        public void start(AgentContext context) {
            if (point == FatalPoint.START) throw new ThreadDeath();
            super.start(context);
        }

        @Override
        public void onConfigChanged(AgentConfig config) {
            if (point == FatalPoint.CONFIG) throw new FatalVmError();
            super.onConfigChanged(config);
        }

        @Override
        public void stop() {
            if (point == FatalPoint.STOP) throw new FatalVmError();
            super.stop();
        }
    }

    private static final class FatalAsyncAgent extends FakeAgent implements AgentAsync {
        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long lifecycleGeneration, AgentReadinessCallback callback) {
            return new AgentStartHandle() {
                @Override
                public void cancel() {
                    throw new ThreadDeath();
                }
            };
        }
    }

    private static final class FatalRetryAgent extends FakeAgent {
        final CountDownLatch fatalAttempt = new CountDownLatch(1);

        @Override
        public void stop() {
            stops++;
            if (stops == 1) throw new IllegalStateException("ordinary-first-stop-failure");
            fatalAttempt.countDown();
            throw new FatalVmError();
        }
    }

    private static final class ContextCapturingAgent extends FakeAgent {
        AgentContext context;

        @Override
        public void start(AgentContext context) {
            this.context = context;
            super.start(context);
        }
    }

    private static final class RetryingStopAgent extends FakeAgent {
        final int failures;
        final CountDownLatch cleaned = new CountDownLatch(1);

        RetryingStopAgent(int failures) {
            this.failures = failures;
        }

        @Override
        public void stop() {
            stops++;
            if (stops <= failures) throw new IllegalStateException("synthetic-cleanup-failure");
            cleaned.countDown();
        }
    }

    private static final class ControlledCleanupAgent extends FakeAgent {
        volatile boolean allowCleanup;

        @Override
        public void stop() {
            stops++;
            if (!allowCleanup) throw new IllegalStateException("cleanup-not-yet-allowed");
        }
    }

    private static final class ProjectionCapturingAgent extends FakeAgent {
        AgentProfile projectionAtStart;

        @Override
        public void start(AgentContext context) {
            projectionAtStart = AgentProfileState.latest();
            super.start(context);
        }
    }

    private static final class FakeAsyncAgent extends FakeAgent implements AgentAsync {
        AgentReadinessCallback callback;
        int cancellations;

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long lifecycleGeneration, AgentReadinessCallback callback) {
            this.callback = callback;
            return new AgentStartHandle() {
                @Override
                public void cancel() {
                    cancellations++;
                }
            };
        }
    }

    private static final class SynchronouslyFailingAsyncAgent extends FakeAgent
            implements AgentAsync {
        int cancellations;

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long lifecycleGeneration, AgentReadinessCallback callback) {
            callback.failed("initial-sync-failed", new JSONObject());
            return new AgentStartHandle() {
                @Override
                public void cancel() {
                    cancellations++;
                }
            };
        }
    }
}
