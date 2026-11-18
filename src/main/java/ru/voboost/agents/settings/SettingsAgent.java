package ru.voboost.agents.settings;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.Panel;
import ru.voboost.ui.Registration;

/** Publishes the Voboost settings tab from confirmed configuration and pending user choices. */
public final class SettingsAgent implements Agent {
    static final String AGENT_ID = "settings";

    interface Publisher {
        Registration publish(AgentContext context, Panel panel);
    }

    private final Publisher publisher;
    private Registration uiRegistration;
    private AgentProfileState.Listener projectionListener;
    private Registration uninstallResultListener;
    private Registration languageListener;
    private final SettingsUninstall uninstall = new SettingsUninstall();
    private final SettingsMutations.Listener terminalListener =
            new SettingsMutations.Listener() {
                @Override
                public void onMutationTerminal() {
                    republish();
                }

                @Override
                public void onMutationPending() {
                    republish();
                }
            };
    private AgentContext contextRef;
    private boolean running;
    private long lastPublishedRevision = Long.MIN_VALUE;
    private long generation;
    private boolean publicationInFlight;
    private boolean publicationRequested;

    public SettingsAgent() {
        this(
                new Publisher() {
                    @Override
                    public Registration publish(AgentContext context, Panel panel) {
                        return context.ui()
                                .show("settings", "voboost")
                                .position(10)
                                .title(ru.voboost.ui.Lang.of("ru", "Voboost", "en", "Voboost"))
                                .panel(panel)
                                .publish();
                    }
                });
    }

    SettingsAgent(Publisher publisher) {
        if (publisher == null) throw new IllegalArgumentException("settings-publisher-required");
        this.publisher = publisher;
    }

    @Override
    public void start(AgentContext context) {
        synchronized (this) {
            if (context == null) throw new IllegalArgumentException("settings-context-required");
            if (running) throw new IllegalStateException("settings-cleanup-pending");
            contextRef = context;
            projectionListener =
                    new AgentProfileState.Listener() {
                        @Override
                        public void onProjection(AgentProfile projection) {
                            republish();
                        }
                    };
            AgentProfileState.subscribe(projectionListener);
            SettingsMutations.addTerminalListener(terminalListener);
            uninstallResultListener =
                    context.ui()
                            .on(
                                    SettingsUninstall.RESULT_OWNER,
                                    SettingsUninstall.RESULT_KEY,
                                    new java.util.function.Consumer<String>() {
                                        @Override
                                        public void accept(String value) {
                                            uninstall.onResult(value);
                                            republish();
                                        }
                                    });
            languageListener =
                    context.ui()
                            .on(
                                    "ui-qinggan",
                                    "locale-changed",
                                    new java.util.function.Consumer<String>() {
                                        @Override
                                        public void accept(String value) {
                                            republish();
                                        }
                                    });
            running = true;
            generation++;
        }
        publishUi(context);
        AgentDiagnostics.info(AGENT_ID, "agent.start", "complete");
    }

    @Override
    public synchronized void onConfigChanged(AgentConfig config) {
        // AgentProfileState supplies the confirmed configuration.
    }

    @Override
    public synchronized void stop() {
        running = false;
        generation++;
        publicationRequested = false;
        lastPublishedRevision = Long.MIN_VALUE;
        contextRef = null;
        if (projectionListener != null) {
            AgentProfileState.unsubscribe(projectionListener);
            projectionListener = null;
        }
        if (languageListener != null) {
            languageListener.close();
            languageListener = null;
        }
        SettingsMutations.removeTerminalListener(terminalListener);
        if (uninstallResultListener != null) {
            uninstallResultListener.close();
            uninstallResultListener = null;
        }
        closeRegistration();
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "complete");
    }

    private void republish() {
        publishUi(null);
    }

    /** A single publisher drains the latest request without holding the agent monitor in UI code. */
    private void publishUi(AgentContext ignored) {
        synchronized (this) {
            if (!running) return;
            publicationRequested = true;
            if (publicationInFlight) return;
            publicationInFlight = true;
        }
        boolean released = false;
        RuntimeException publicationFailure = null;
        try {
            for (; ; ) {
                final AgentContext context;
                final long currentGeneration;
                synchronized (this) {
                    if (!running || !publicationRequested) {
                        publicationInFlight = false;
                        released = true;
                        if (publicationFailure != null) throw publicationFailure;
                        return;
                    }
                    publicationRequested = false;
                    context = contextRef;
                    currentGeneration = generation;
                }
                try {
                    long pendingRevision = SettingsMutations.PENDING_ROW.revision();
                    SettingsPanelModel model = SettingsPanelModel.fromLatest();
                    Panel panel = SettingsPanelSpec.panelFor(model, uninstall);
                    synchronized (this) {
                        if (!running || generation != currentGeneration) continue;
                        if (pendingRevision != SettingsMutations.PENDING_ROW.revision()) {
                            publicationRequested = true;
                            continue;
                        }
                        if (panel == null || model.desiredRevision() < lastPublishedRevision)
                            continue;
                    }
                    Registration registration = publisher.publish(context, panel);
                    Registration previous = null;
                    synchronized (this) {
                        if (running && generation == currentGeneration) {
                            previous = uiRegistration;
                            uiRegistration = registration;
                            lastPublishedRevision = model.desiredRevision();
                            registration = null;
                        }
                    }
                    if (previous != null) previous.close();
                    if (registration != null) registration.close();
                } catch (RuntimeException failure) {
                    if (publicationFailure == null) publicationFailure = failure;
                    else if (publicationFailure != failure)
                        publicationFailure.addSuppressed(failure);
                }
            }
        } finally {
            if (!released) {
                synchronized (this) {
                    publicationInFlight = false;
                }
            }
        }
    }

    private void closeRegistration() {
        if (uiRegistration != null) {
            uiRegistration.close();
            uiRegistration = null;
        }
    }
}
