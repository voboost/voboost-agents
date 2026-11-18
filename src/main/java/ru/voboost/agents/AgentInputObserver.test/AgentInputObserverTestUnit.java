package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Collections;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentInputObserverTestUnit {
    private static final String SOURCE = "observer-fixture";

    private static AgentContractCatalog catalog(boolean available) {
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        SOURCE,
                        "fixture",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                available ? "java.lang.String" : "missing.ObserverCapability",
                                null,
                                null,
                                null,
                                null,
                                null),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0],
                        new AgentContractDefinition.BindingDefinition[0]);
        return new AgentContractCatalog(
                1, SOURCE, "fixture", Collections.singletonList(definition));
    }

    private static final class Observer extends AgentInputObserver {
        int installed;
        int closed;
        boolean available = true;
        boolean failInstall;
        boolean failClose;

        Observer() {
            super(SOURCE);
        }

        @Override
        protected AgentContractCatalog catalog() {
            return AgentInputObserverTestUnit.catalog(available);
        }

        @Override
        protected Input createInput(AgentContext context, AgentContractBinding binding) {
            return new Input() {
                @Override
                public void install() {
                    installed++;
                    if (failInstall) throw new IllegalStateException("fixture-install");
                }

                @Override
                public void close() {
                    if (failClose) throw new IllegalStateException("fixture-close");
                    closed++;
                }
            };
        }
    }

    private static final class Readiness implements AgentReadinessCallback {
        int ready;
        int failed;
        int applied;
        JSONObject details;

        @Override
        public void ready(JSONObject value) {
            ready++;
            details = value;
        }

        @Override
        public void failed(String reason, JSONObject value) {
            failed++;
            details = value;
        }

        @Override
        public void application(AgentStartupApplication application) {
            applied++;
        }
    }

    private static final class AdmittedScheduler extends AgentScheduler {
        final java.util.List<RetryStep> steps = new java.util.ArrayList<>();
        final java.util.List<Task> handles = new java.util.ArrayList<>();
        final java.util.List<RetryCompletion> completions = new java.util.ArrayList<>();

        @Override
        public Task retry(
                RetryPolicy policy,
                RetryStep step,
                TaskRegistration registration,
                RetryCompletion completion) {
            Task handle =
                    new Task() {
                        @Override
                        public void cancel() {}
                    };
            steps.add(step);
            handles.add(handle);
            completions.add(completion);
            registration.registered(handle);
            return handle;
        }

        void runAlreadyAdmitted(int index) throws Throwable {
            assertEquals(Decision.STOP, steps.get(index).step());
            completions.get(index).completed(handles.get(index), CompletionReason.STOPPED);
        }
    }

    private AgentContext context(AgentScheduler scheduler) {
        return AgentFixtureContexts.createDeterministic(
                SOURCE,
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                AgentInputHookFixture.androidContext(),
                getClass().getClassLoader(),
                SOURCE,
                scheduler);
    }

    @Test
    void installsOnlyInputAndReportsNoVehicleApplication() {
        Observer observer = new Observer();
        Readiness readiness = new Readiness();
        AgentA09TestKit.DeterministicScheduler scheduler =
                new AgentA09TestKit.DeterministicScheduler(SOURCE);
        observer.startAsync(context(scheduler), 1, readiness);
        scheduler.ticksAll(30);
        assertEquals(1, observer.installed);
        assertEquals(1, readiness.ready);
        assertEquals(0, readiness.failed);
        assertEquals(0, readiness.applied);
        assertEquals("input-observer", readiness.details.optString("role"));
        observer.stop();
        observer.stop();
        assertEquals(1, observer.closed);
    }

    @Test
    void cancelledStartupCannotInstallIntoNextLifecycle() throws Throwable {
        Observer observer = new Observer();
        Readiness old = new Readiness();
        Readiness current = new Readiness();
        AdmittedScheduler scheduler = new AdmittedScheduler();
        observer.startAsync(context(scheduler), 1, old).cancel();
        observer.startAsync(context(scheduler), 2, current);
        scheduler.runAlreadyAdmitted(0);
        assertEquals(
                0,
                observer.installed,
                "a cancelled worker admitted before stop cannot use the next context");
        assertEquals(0, old.ready + old.failed + current.ready + current.failed);
        scheduler.runAlreadyAdmitted(1);
        assertEquals(1, current.ready);
        assertEquals(1, observer.installed);
        observer.stop();
    }

    @Test
    void missingCapabilityNeverInstallsOrClaimsApplication() {
        Observer observer = new Observer();
        observer.available = false;
        Readiness readiness = new Readiness();
        AgentA09TestKit.DeterministicScheduler scheduler =
                new AgentA09TestKit.DeterministicScheduler(SOURCE);
        observer.startAsync(context(scheduler), 1, readiness);
        scheduler.ticksAll(30);
        assertEquals(0, observer.installed);
        assertEquals(0, readiness.ready + readiness.applied);
        assertEquals(1, readiness.failed);
        observer.stop();
    }

    @Test
    void partialInstallCleanupDebtPreventsReplacementUntilStopSucceeds() {
        Observer observer = new Observer();
        observer.failInstall = true;
        observer.failClose = true;
        Readiness readiness = new Readiness();
        AgentA09TestKit.DeterministicScheduler scheduler =
                new AgentA09TestKit.DeterministicScheduler(SOURCE);
        observer.startAsync(context(scheduler), 1, readiness);
        scheduler.ticksAll(30);
        assertEquals(1, readiness.failed);
        assertThrows(IllegalStateException.class, observer::stop);
        assertThrows(
                IllegalStateException.class,
                () -> observer.startAsync(context(scheduler), 2, new Readiness()));
        observer.failClose = false;
        observer.stop();
        assertEquals(1, observer.closed);
        observer.failInstall = false;
        Readiness replacement = new Readiness();
        observer.startAsync(context(scheduler), 3, replacement);
        scheduler.ticksAll(30);
        assertEquals(1, replacement.ready);
        observer.stop();
    }

    @Test
    void staleCancellationCannotCloseReplacementHooks() {
        Observer observer = new Observer();
        AgentA09TestKit.DeterministicScheduler scheduler =
                new AgentA09TestKit.DeterministicScheduler(SOURCE);
        AgentStartHandle prior = observer.startAsync(context(scheduler), 1, new Readiness());
        scheduler.ticksAll(30);
        prior.cancel();
        Readiness replacement = new Readiness();
        observer.startAsync(context(scheduler), 2, replacement);
        scheduler.ticksAll(30);
        assertEquals(1, observer.closed);
        prior.cancel();
        assertEquals(
                1, observer.closed, "old generation cancellation cannot revoke the new observer");
        assertEquals(1, replacement.ready);
        observer.stop();
        assertEquals(2, observer.closed);
    }
}
