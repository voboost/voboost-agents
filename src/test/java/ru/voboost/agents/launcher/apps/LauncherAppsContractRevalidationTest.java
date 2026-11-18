package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentContractDefinition;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;

class LauncherAppsContractRevalidationTest {
    @Test
    void delayedMainThreadHookTransactionIsFencedByExactContractRevalidation() throws Exception {
        String runtime = source("LauncherAppsRuntime.java");
        int revalidate = runtime.indexOf("capabilities.requireCurrentContract();");
        int install = runtime.indexOf("installHooks();", revalidate);
        assertTrue(revalidate >= 0, "missing delayed contract revalidation");
        assertTrue(install > revalidate, "hook transaction must follow revalidation");
    }

    @Test
    void partialHookInstallPublishesItsRetryTransactionToRuntimeStop() throws Exception {
        String runtime = source("LauncherAppsRuntime.java");
        int install = runtime.indexOf("LauncherAppsHookTransaction.install(");
        int catchPending =
                runtime.indexOf(
                        "catch (LauncherAppsHookTransaction.InstallCleanupPending failure)",
                        install);
        int retain = runtime.indexOf("hooks = failure.transaction();", catchPending);
        int rethrow = runtime.indexOf("throw failure;", retain);
        assertTrue(install >= 0);
        assertTrue(catchPending > install && retain > catchPending && rethrow > retain);
    }

    @Test
    void stopRetainsFirstFailureAndKeepsBindingForCleanupRetry() throws Exception {
        RuntimeException rollback = new IllegalStateException("rollback");
        RuntimeException hooks = new IllegalArgumentException("hooks");
        RuntimeException accumulated = LauncherAppsRuntime.appendCleanupFailure(null, rollback);
        accumulated = LauncherAppsRuntime.appendCleanupFailure(accumulated, hooks);
        assertSame(rollback, accumulated);
        assertSame(hooks, accumulated.getSuppressed()[0]);

        String runtime = source("LauncherAppsRuntime.java");
        int hookCleanup = runtime.indexOf("hooks.close();", runtime.indexOf("void stop()"));
        int callbackDrain = runtime.indexOf("callbackDrainer.drain();", hookCleanup);
        int rollbackCleanup = runtime.indexOf("rollbackCurrentAccount();", callbackDrain);
        int failureGuard = runtime.indexOf("if (cleanupFailure == null)", rollbackCleanup);
        int bindingCleanup = runtime.indexOf("capabilities.close();", failureGuard);
        int rethrow = runtime.indexOf("throw cleanupFailure;", bindingCleanup);
        assertTrue(hookCleanup >= 0);
        assertTrue(callbackDrain > hookCleanup && rollbackCleanup > callbackDrain);
        assertTrue(failureGuard > rollbackCleanup);
        assertTrue(bindingCleanup > failureGuard);
        assertTrue(
                rethrow > bindingCleanup,
                "cleanup failure must preserve the binding and remain retryable");
    }

    @Test
    void successfulAgentStopDropsAllLifecycleReferences() throws Exception {
        String agent = source("LauncherAppsAgent.java");
        int cleanup = agent.indexOf("private void clearRetainedReferencesLocked()");
        assertTrue(cleanup >= 0);
        for (String field :
                new String[] {
                    "agentContext",
                    "androidContext",
                    "mainHandler",
                    "config",
                    "capabilities",
                    "contractId",
                    "readiness"
                }) {
            assertTrue(
                    agent.indexOf(field + " = null;", cleanup) > cleanup,
                    "stop must release " + field);
        }
    }

    @Test
    void failedRuntimeCleanupRetainsOnlyRetryAuthorityAndFencesCallbacks() throws Exception {
        String runtime = source("LauncherAppsRuntime.java");
        int stop = runtime.indexOf("synchronized void stop()");
        int drain = runtime.indexOf("callbackDrainer.drain();", stop);
        int drainCatch = runtime.indexOf("catch (RuntimeException failure)", drain);
        int drainRethrow = runtime.indexOf("throw cleanupFailure;", drainCatch);
        int rollback = runtime.indexOf("rollbackCurrentAccount();", drainRethrow);
        assertTrue(stop >= 0);
        assertTrue(drain > stop && drainCatch > drain);
        assertTrue(
                drainRethrow > drainCatch && rollback > drainRethrow,
                "failed drain must retain all state for cleanup retry");
        int rethrow = runtime.indexOf("if (cleanupFailure != null) {", rollback);
        assertTrue(rethrow > rollback);
        for (String field : new String[] {"agentContext", "reconcileRequester"}) {
            int cleared = runtime.indexOf(field + " = null;", stop);
            assertTrue(cleared > stop && cleared < rethrow, "failed stop must release " + field);
        }
        int releasedHookCallbacks = runtime.indexOf("if (hooks == null)", stop);
        assertTrue(releasedHookCallbacks > stop && releasedHookCallbacks < rethrow);
        for (String field : new String[] {"factoryProjection", "itemBinder", "clickHandler"}) {
            int cleared = runtime.indexOf(field + " = null;", releasedHookCallbacks);
            assertTrue(
                    cleared > releasedHookCallbacks && cleared < rethrow,
                    "closed hooks must release " + field);
        }
        assertTrue(
                runtime.indexOf("private volatile boolean stopped;") >= 0,
                "hook callbacks must observe the stop fence across threads");
        assertTrue(
                count(runtime, "if (inactive()) return;") >= 7,
                "retained hook and receiver callbacks must be inert while cleanup is pending");
    }

    @Test
    void rollbackCannotTreatAccountResolutionFailureAsComplete() throws Exception {
        String runtime = source("LauncherAppsRuntime.java");
        int failure = runtime.indexOf("launcher-rollback-account-unavailable");
        int rollback = runtime.indexOf("private void rollbackCurrentAccount()");
        assertTrue(failure > rollback);
        assertTrue(runtime.indexOf("throw runtimeFailure", rollback) < failure);
        int stop = runtime.indexOf("synchronized void stop()");
        int pending = runtime.indexOf("cleanupPending = true;", stop);
        int rethrow = runtime.indexOf("throw cleanupFailure;", pending);
        assertTrue(pending > stop && rethrow > pending, "account failure must remain retryable");
        assertTrue(
                runtime.indexOf("if (stopped && !cleanupPending)", stop) > stop,
                "a cleanup-pending runtime must not report an already-complete stop");
    }

    @Test
    void postReadyFailureFencesCallbacksBeforeQueuedFaultPublication() throws Exception {
        String agent = source("LauncherAppsAgent.java");
        int postFailure = agent.indexOf("private void postFailure");
        int claim = agent.indexOf("failureReported = true;", postFailure);
        int fence = agent.indexOf("activeRuntime.fenceMutations(reason);", claim);
        int dispatch = agent.indexOf("handler.post(", fence);
        assertTrue(claim > postFailure);
        assertTrue(fence > claim && fence < dispatch);

        String runtime = source("LauncherAppsRuntime.java");
        assertTrue(runtime.indexOf("private volatile boolean mutationFenced;") >= 0);
        assertTrue(runtime.indexOf("return stopped || mutationFenced;") >= 0);
        assertTrue(
                count(runtime, "if (inactive()) return;") >= 7,
                "every retained OEM callback must observe the terminal fence");
    }

    @Test
    void hostileHookFailuresAreContainedAndClaimOneTerminalFault() throws Exception {
        String runtime = source("LauncherAppsRuntime.java");
        int wrapper = runtime.indexOf("HookMethod fencedCallback");
        int dispatch = runtime.indexOf("private void dispatchCallback", wrapper);
        int catchFailure = runtime.indexOf("catch (Throwable caught)", dispatch);
        int closeTicket = runtime.indexOf("ticket.close();", catchFailure);
        int claim = runtime.indexOf("claimCallbackFailure(failure);", closeTicket);
        int guard = runtime.indexOf("callbackFailureClaimed || stopped || mutationFenced", claim);
        int fence = runtime.indexOf("callbackFence.close();", guard);
        int publish = runtime.indexOf("requester.fail(\"launcher-hook-callback-failed\")", fence);
        assertTrue(wrapper >= 0 && dispatch > wrapper && catchFailure > dispatch);
        assertTrue(closeTicket > catchFailure && claim > closeTicket);
        assertTrue(guard > claim && fence > guard && publish > fence);
        int selection = runtime.indexOf("HookMethod selected = installationCallback(callback);");
        int installation = runtime.indexOf("hooker.hook(member, selected)", selection);
        assertTrue(selection >= 0 && installation > selection);
        int routing = runtime.indexOf("HookMethod installationCallback(HookMethod callback)");
        int identityShield =
                runtime.indexOf(
                        "if (callback instanceof OwnedBinderHook) return callback;", routing);
        int traceOrFence =
                runtime.indexOf(
                        "LauncherAppsBindTrace.installationCallback(callback,"
                                + " fencedCallback(callback))",
                        identityShield);
        assertTrue(
                routing >= 0 && identityShield > routing && traceOrFence > identityShield,
                "installation must preserve the owned identity shield and route other callbacks"
                        + " through prepared trace or terminal fence");
        int owned = runtime.indexOf("OwnedBinderHook(HookMethod delegate");
        int ownedFence = runtime.indexOf("this.fenced = fencedCallback(delegate);", owned);
        assertTrue(
                owned >= 0 && ownedFence > owned,
                "the owned identity shield must still wrap its delegate in the terminal fence");
    }

    @Test
    void initialFailureQuiescesBeforeFailedReadinessAndRetainsCleanupRetryAuthority()
            throws Exception {
        String agent = source("LauncherAppsAgent.java");
        int reportFailure = agent.indexOf("private void reportFailure");
        int claim = agent.indexOf("failureReported = true;", reportFailure);
        int fence = agent.indexOf("activeRuntime.fenceMutations(reason);", claim);
        int transition = agent.indexOf("reportClaimedFailure(reason, failure);", fence);
        assertTrue(claim > reportFailure && fence > claim && transition > fence);

        int claimed = agent.indexOf("private void reportClaimedFailure");
        int quiesce = agent.indexOf("quiesceTerminalRuntime();", claimed);
        int failed = agent.indexOf("callback.failed(", quiesce);
        int retain = agent.indexOf("clearNonRetryReferences();", failed);
        assertTrue(quiesce > claimed && failed > quiesce);
        assertTrue(
                retain > failed,
                "cleanup failure must publish failed readiness only after fencing and retain retry"
                        + " authority");

        String runtime = source("LauncherAppsRuntime.java");
        assertTrue(runtime.indexOf("return stopped || mutationFenced;") >= 0);
        assertTrue(
                count(runtime, "if (inactive()) return;") >= 7,
                "stale hook and receiver callbacks must become pass-through before failed"
                        + " readiness");
    }

    @Test
    void preCommitProjectionChangesShareTheCompensationBoundary() throws Exception {
        String runtime = source("LauncherAppsRuntime.java");
        int base = runtime.indexOf("LauncherAppsReconcileResult reconcile(");
        int before = runtime.indexOf("final LauncherAppsSnapshot beforeCommit", base);
        int boundary = runtime.indexOf("try {", before);
        int passthrough = runtime.indexOf("snapshot.set(passthrough);", boundary);
        int baseline = runtime.indexOf("\"catalog.baseline\"", passthrough);
        int compensate = runtime.indexOf("compensateStagingFailure(beforeCommit, false", baseline);
        int commit = runtime.indexOf("LauncherAppsReconcileTransaction.execute(", compensate);
        assertTrue(before > base && boundary > before);
        assertTrue(passthrough > boundary && baseline > passthrough && commit > baseline);
        assertTrue(
                compensate > baseline && commit > compensate,
                "all base staging seams must restore before commit begins");

        int nxp = runtime.indexOf("reconcileNxp(");
        int nxpBefore = runtime.indexOf("final LauncherAppsSnapshot beforeCommit", nxp);
        int nxpStage = runtime.indexOf("for (int screenId : supportedScreens())", nxpBefore);
        int nxpCompensate =
                runtime.indexOf("compensateStagingFailure(beforeCommit, true", nxpStage);
        assertTrue(nxpBefore > nxp && nxpStage > nxpBefore && nxpCompensate > nxpStage);
        int nxpReload = runtime.indexOf("private void reloadNxpViews()");
        assertTrue(
                runtime.indexOf("if (current == null)", nxpReload) > nxpReload,
                "NXP compensation must reload the stock projection even before a snapshot exists");
    }

    @Test
    void contractDriftAbortsBeforeHandlesCanBeInstalled() {
        MutableExecutor executor = new MutableExecutor();
        AgentContractDefinition definition =
                new AgentContractDefinition(
                        "launcher-apps",
                        LauncherAppsContractSelector.MODERN,
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                "test.Launcher",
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
        AgentContractCatalog catalog =
                new AgentContractCatalog(
                        1, "launcher-apps", "test", Collections.singletonList(definition));
        AgentContractSelection selection =
                new AgentContractSelector().select("launcher-apps", executor, catalog);
        assertTrue(selection.isSelected());
        LauncherAppsCapabilities capabilities =
                new LauncherAppsCapabilities(selection.bind(executor));

        executor.present = false;
        boolean rejected = false;
        try {
            capabilities.requireCurrentContract();
        } catch (IllegalStateException expected) {
            rejected = true;
        } finally {
            capabilities.close();
        }
        assertTrue(rejected, "contract drift must abort the delayed hook transaction");
    }

    private static String source(String name) throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents/launcher/apps/" + name);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static int count(String source, String needle) {
        int result = 0;
        int offset = 0;
        while ((offset = source.indexOf(needle, offset)) >= 0) {
            result++;
            offset += needle.length();
        }
        return result;
    }

    private static final class MutableExecutor extends AgentContractExecutor {
        boolean present = true;

        @Override
        public String packageName() {
            return "com.qinggan.app.launcher";
        }

        @Override
        public String processName() {
            return "com.qinggan.app.launcher";
        }

        @Override
        public boolean hasClass(String name) {
            return present;
        }

        @Override
        public boolean hasMethod(String owner, String name, String descriptor, boolean isStatic) {
            return false;
        }

        @Override
        public boolean hasField(String owner, String name, String descriptor, boolean isStatic) {
            return false;
        }

        @Override
        public boolean hasService(String name) {
            return false;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            return null;
        }

        @Override
        public ObserverHandle observe(
                java.util.List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            return new ObserverHandle() {
                @Override
                public void close() {}
            };
        }

        @Override
        public void close() {}
    }
}
