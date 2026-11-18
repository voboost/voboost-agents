package ru.voboost.ui.qinggan;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDaemonClient;
import ru.voboost.agents.AgentLog;
import ru.voboost.ui.AgentUi;
import ru.voboost.ui.Events;
import ru.voboost.ui.Registration;
import ru.voboost.ui.UninstallCopy;

/**
 * Executor side of the settings-host uninstall flow. The settings panel
 * module cannot reach this package (module DEX isolation), so the panel
 * button publishes its request on the process event bus and this flow —
 * resident in the Setting process through {@link QingganExecutor} — owns the
 * two things that live here: the OEM confirm dialog ({@link Dialog}, the
 * same widget the stock factory-reset confirmation uses) and the daemon
 * socket RPC. Every terminal outcome is published back on the bus so the
 * panel can update busy state and reopen its one-shot gate on cancel.
 */
public final class SettingsUninstallFlow {

    /** Event bus contract: request key under this executor's own owner. */
    public static final String REQUEST_KEY = "uninstall-confirm";

    /** Event bus contract: result key under the settings agent's owner. */
    public static final String RESULT_KEY = "uninstall-result";

    /** The settings agent's event owner (result publisher's namespace). */
    static final String SETTINGS_OWNER = "settings";

    /** Dialog seam: production shows the OEM dialog, tests capture it. */
    public interface DialogHost {
        /**
         * Shows the confirm dialog. False when the host activity context is
         * unavailable and nothing was shown.
         */
        boolean show(
                AgentContext context,
                String message,
                String okLabel,
                String cancelLabel,
                Dialog.Listener listener);
    }

    private final AgentContext context;
    private final DialogHost dialogHost;
    private final AgentDaemonClient daemon;
    private final Executor worker;

    public SettingsUninstallFlow(
            AgentContext context, DialogHost dialogHost, AgentDaemonClient daemon) {
        this(
                context,
                dialogHost,
                daemon,
                new Executor() {
                    @Override
                    public void execute(Runnable command) {
                        context.scheduler().submit(command);
                    }
                });
    }

    SettingsUninstallFlow(
            AgentContext context,
            DialogHost dialogHost,
            AgentDaemonClient daemon,
            Executor worker) {
        if (context == null) throw new IllegalArgumentException("uninstall-flow-context-required");
        if (dialogHost == null)
            throw new IllegalArgumentException("uninstall-flow-dialog-required");
        if (daemon == null) throw new IllegalArgumentException("uninstall-flow-daemon-required");
        this.context = context;
        this.dialogHost = dialogHost;
        this.daemon = daemon;
        if (worker == null) throw new IllegalArgumentException("uninstall-flow-worker-required");
        this.worker = worker;
    }

    /** Production flow over the OEM dialog and the daemon socket. */
    public static SettingsUninstallFlow production(AgentContext context) {
        return new SettingsUninstallFlow(
                context, PRODUCTION_DIALOG, AgentDaemonClient.overLocalSocket());
    }

    private static final DialogHost PRODUCTION_DIALOG =
            new DialogHost() {
                @Override
                public boolean show(
                        AgentContext hostContext,
                        String message,
                        String okLabel,
                        String cancelLabel,
                        Dialog.Listener listener) {
                    // Remediation 2026-10-04 (R2): the dialog window must own
                    // a live Activity token — the application context alone is
                    // rejected with a bad-window exception. No resolvable
                    // Activity means nothing was shown and the caller
                    // publishes its retryable outcome.
                    android.app.Activity activity = CurrentActivity.resolve();
                    if (activity == null) {
                        return false;
                    }
                    Dialog.show(activity, message, okLabel, cancelLabel, listener);
                    return true;
                }
            };

    /** Subscribe the request event; the registration lifetime is the caller's. */
    public Registration subscribe() {
        return AgentUi.forOwner(QingganExecutor.AGENT_ID)
                .on(
                        QingganExecutor.AGENT_ID,
                        REQUEST_KEY,
                        new Consumer<String>() {
                            @Override
                            public void accept(String value) {
                                handleRequest();
                            }
                        });
    }

    void handleRequest() {
        final String language = QingganExecutor.effectiveLanguage();
        final AtomicBoolean confirmed = new AtomicBoolean();
        boolean shown;
        try {
            shown =
                    dialogHost.show(
                            context,
                            UninstallCopy.description(language),
                            UninstallCopy.confirmLabel(language),
                            UninstallCopy.cancelLabel(language),
                            new Dialog.Listener() {
                                @Override
                                public void onConfirmed() {
                                    if (!confirmed.compareAndSet(false, true)) return;
                                    // Let the panel paint progress before any socket wait.
                                    publishResult("confirmed");
                                    try {
                                        worker.execute(
                                                new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        publishResult(
                                                                outcomeName(
                                                                        daemon.requestUninstall(
                                                                                AgentDaemonClient
                                                                                        .newRequestId())));
                                                    }
                                                });
                                    } catch (RuntimeException unavailable) {
                                        AgentLog.error(
                                                QingganExecutor.AGENT_ID,
                                                "uninstall worker unavailable: " + unavailable);
                                        publishResult("unavailable");
                                    }
                                }

                                @Override
                                public void onCancelled() {
                                    publishResult("cancelled");
                                }
                            });
        } catch (Throwable showFailure) {
            // Remediation 2026-10-04 (R2): a refused dialog show (bad window,
            // attach timeout) is the retryable terminal outcome, never an
            // escaped exception that would leave the one-shot gate busy.
            AgentLog.error(
                    QingganExecutor.AGENT_ID, "uninstall flow dialog show failed: " + showFailure);
            publishResult("unavailable");
            return;
        }
        if (!shown) {
            // No host activity context: the confirm cannot be shown.
            publishResult("unavailable");
        }
    }

    static String outcomeName(AgentDaemonClient.UninstallOutcome outcome) {
        switch (outcome) {
            case ACCEPTED:
                return "accepted";
            case BUSY:
                return "busy";
            case WRONG_PEER:
                return "wrong-peer";
            default:
                return "unavailable";
        }
    }

    private void publishResult(String value) {
        AgentLog.info("ui-qinggan", "uninstall flow result: " + value);
        Events.get().emit(SETTINGS_OWNER, RESULT_KEY, value);
    }
}
