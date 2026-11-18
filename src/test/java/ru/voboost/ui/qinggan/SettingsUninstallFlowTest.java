package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDaemonClient;
import ru.voboost.ui.Events;
import ru.voboost.ui.Registration;
import ru.voboost.ui.UninstallCopy;

/**
 * JVM tests of the executor-side uninstall flow: the bus request opens the
 * OEM dialog seam with the shared bilingual copy, confirm delivers the
 * daemon RPC and publishes the exact outcome event, cancel publishes
 * cancelled, and a missing host context or undeliverable RPC publishes the
 * failure the panel turns into its retryable status.
 */
class SettingsUninstallFlowTest {

    private static class CapturingDialog implements SettingsUninstallFlow.DialogHost {
        Dialog.Listener listener;
        String message;
        String ok;
        String cancel;
        boolean shown = true;

        @Override
        public boolean show(
                AgentContext context,
                String message,
                String okLabel,
                String cancelLabel,
                Dialog.Listener listener) {
            if (!shown) {
                return false;
            }
            this.message = message;
            this.ok = okLabel;
            this.cancel = cancelLabel;
            this.listener = listener;
            return true;
        }
    }

    private static final class ScriptedDaemon implements AgentDaemonClient.Channel {
        /** Outcome template: null response means the echo of accepted true. */
        String reason;

        boolean fail;

        @Override
        public String call(String requestJson) {
            if (fail) {
                throw new IllegalStateException("socket absent");
            }
            String requestId;
            try {
                JSONObject request = new JSONObject(requestJson);
                assertTrue(request.getString("operation").equals("uninstall-request"));
                requestId = request.getString("requestId");
                assertTrue(AgentDaemonClient.isCanonicalRequestId(requestId));
            } catch (org.json.JSONException failure) {
                throw new IllegalStateException("malformed request envelope", failure);
            }
            if (reason == null) {
                return "{\"requestId\":\"" + requestId + "\",\"accepted\":true}";
            }
            return "{\"requestId\":\""
                    + requestId
                    + "\",\"accepted\":false,\"reason\":\""
                    + reason
                    + "\"}";
        }
    }

    private final List<String> results = new ArrayList<>();
    private Registration resultTap;

    @BeforeEach
    void tapResultBus() {
        results.clear();
        resultTap =
                Events.get()
                        .on(
                                SettingsUninstallFlow.SETTINGS_OWNER,
                                SettingsUninstallFlow.RESULT_KEY,
                                new java.util.function.Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        results.add(value);
                                    }
                                });
    }

    @AfterEach
    void untap() {
        resultTap.close();
    }

    private SettingsUninstallFlow flow(CapturingDialog dialog, ScriptedDaemon daemon) {
        return new SettingsUninstallFlow(
                context(),
                dialog,
                new AgentDaemonClient(daemon),
                new java.util.concurrent.Executor() {
                    @Override
                    public void execute(Runnable task) {
                        task.run();
                    }
                });
    }

    private static AgentContext context() {
        return AgentContext.create("ui-qinggan", new JSONObject());
    }

    @Test
    void requestOpensTheDialogWithTheSharedCopyAndConfirmDeliversTheRpc() {
        CapturingDialog dialog = new CapturingDialog();
        ScriptedDaemon daemon = new ScriptedDaemon();
        SettingsUninstallFlow flow = flow(dialog, daemon);

        flow.handleRequest();
        assertEquals(0, results.size());
        String language = QingganExecutor.effectiveLanguage();
        assertEquals(UninstallCopy.description(language), dialog.message);
        assertEquals(UninstallCopy.confirmLabel(language), ruLabel(dialog));
        assertEquals(UninstallCopy.cancelLabel(language), cancelLabel(dialog));

        dialog.listener.onConfirmed();
        assertEquals(java.util.Arrays.asList("confirmed", "accepted"), results);
    }

    @Test
    void cancelPublishesCancelledWithoutTouchingTheDaemon() {
        CapturingDialog dialog = new CapturingDialog();
        ScriptedDaemon daemon = new ScriptedDaemon();
        daemon.fail = true;
        SettingsUninstallFlow flow = flow(dialog, daemon);

        flow.handleRequest();
        dialog.listener.onCancelled();
        assertEquals(1, results.size());
        assertEquals("cancelled", results.get(0));
    }

    @Test
    void daemonRefusalsMapOntoTheirExactResultEvents() {
        assertEquals("busy", confirmWith("busy"));
        assertEquals("wrong-peer", confirmWith("wrong-peer"));
        assertEquals("unavailable", confirmWith(""));
    }

    @Test
    void undeliverableRpcPublishesUnavailable() {
        CapturingDialog dialog = new CapturingDialog();
        ScriptedDaemon daemon = new ScriptedDaemon();
        daemon.fail = true;
        SettingsUninstallFlow flow = flow(dialog, daemon);

        flow.handleRequest();
        dialog.listener.onConfirmed();
        assertEquals(java.util.Arrays.asList("confirmed", "unavailable"), results);
    }

    @Test
    void missingHostContextPublishesUnavailableWithoutADialog() {
        CapturingDialog dialog = new CapturingDialog();
        dialog.shown = false;
        SettingsUninstallFlow flow = flow(dialog, new ScriptedDaemon());

        flow.handleRequest();
        assertEquals(1, results.size());
        assertEquals("unavailable", results.get(0));
        assertNull(dialog.listener);
    }

    @Test
    void refusedDialogShowPublishesRetryableOutcomeWithoutEscaping() {
        // Remediation 2026-10-04 (R2): a dialog show refusal (bad window on
        // the OEM surface) is the retryable terminal outcome, never an
        // escaped exception that would leave the one-shot gate busy.
        CapturingDialog dialog =
                new CapturingDialog() {
                    @Override
                    public boolean show(
                            AgentContext context,
                            String message,
                            String okLabel,
                            String cancelLabel,
                            Dialog.Listener listener) {
                        this.listener = listener;
                        throw new IllegalStateException("oem-dialog-bad-token");
                    }
                };
        SettingsUninstallFlow flow = flow(dialog, new ScriptedDaemon());

        flow.handleRequest();

        assertEquals(1, results.size());
        assertEquals("unavailable", results.get(0));
    }

    @Test
    void subscribeWiresTheRequestBusToTheFlow() {
        CapturingDialog dialog = new CapturingDialog();
        ScriptedDaemon daemon = new ScriptedDaemon();
        SettingsUninstallFlow flow = flow(dialog, daemon);

        Registration registration = flow.subscribe();
        Events.get().emit(QingganExecutor.AGENT_ID, SettingsUninstallFlow.REQUEST_KEY, "request");
        assertEquals(0, results.size());
        dialog.listener.onConfirmed();
        assertEquals(java.util.Arrays.asList("confirmed", "accepted"), results);
        // After close the same bus event reaches nobody: no fresh dialog.
        dialog.listener = null;
        registration.close();
        Events.get().emit(QingganExecutor.AGENT_ID, SettingsUninstallFlow.REQUEST_KEY, "request");
        assertNull(dialog.listener);
        assertEquals(2, results.size());
    }

    @Test
    void confirmationPublishesProgressBeforeQueuedSocketWorkAndCannotQueueTwice() {
        CapturingDialog dialog = new CapturingDialog();
        ScriptedDaemon daemon = new ScriptedDaemon();
        List<Runnable> tasks = new ArrayList<>();
        SettingsUninstallFlow flow =
                new SettingsUninstallFlow(
                        context(),
                        dialog,
                        new AgentDaemonClient(daemon),
                        new java.util.concurrent.Executor() {
                            @Override
                            public void execute(Runnable task) {
                                tasks.add(task);
                            }
                        });
        flow.handleRequest();
        dialog.listener.onConfirmed();
        assertEquals(java.util.Arrays.asList("confirmed"), results);
        assertEquals(1, tasks.size());
        dialog.listener.onConfirmed();
        assertEquals(1, tasks.size());
        tasks.get(0).run();
        assertEquals(java.util.Arrays.asList("confirmed", "accepted"), results);
    }

    @Test
    void workerRejectionRestoresRetryableOutcomeAfterImmediateProgress() {
        CapturingDialog dialog = new CapturingDialog();
        SettingsUninstallFlow flow =
                new SettingsUninstallFlow(
                        context(),
                        dialog,
                        new AgentDaemonClient(new ScriptedDaemon()),
                        new java.util.concurrent.Executor() {
                            @Override
                            public void execute(Runnable task) {
                                throw new java.util.concurrent.RejectedExecutionException();
                            }
                        });
        flow.handleRequest();
        dialog.listener.onConfirmed();
        assertEquals(java.util.Arrays.asList("confirmed", "unavailable"), results);
    }

    private String confirmWith(String reason) {
        CapturingDialog dialog = new CapturingDialog();
        ScriptedDaemon daemon = new ScriptedDaemon();
        daemon.reason = reason;
        SettingsUninstallFlow flow = flow(dialog, daemon);
        flow.handleRequest();
        dialog.listener.onConfirmed();
        return results.get(results.size() - 1);
    }

    private static String ruLabel(CapturingDialog dialog) {
        return dialog.ok;
    }

    private static String cancelLabel(CapturingDialog dialog) {
        return dialog.cancel;
    }
}
