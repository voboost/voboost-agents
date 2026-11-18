package ru.voboost.agents.steering.mediasession;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.telecom.TelecomManager;
import android.view.KeyEvent;

import ru.voboost.agents.*;
import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.steering.*;

/** Dispatches steering next/previous/play-pause to the current Android media session. */
public final class SteeringMediaSessionAgent implements Agent {
    public static final String AGENT_ID = "steering-media-session";

    private final AtomicBoolean running = new AtomicBoolean(false);
    private AgentContext agentContext;
    private Context context;
    private SteeringTranslatorSinkHookCoordinator.Registration registration;
    private AgentContractBinding contract;
    private final SteeringMediaSessionTranslatorAdapter translatorAdapter =
            new SteeringMediaSessionTranslatorAdapter();
    private final SteeringMediaSessionPolicy policy = new SteeringMediaSessionPolicy();
    private final SteeringMediaSessionPress press = new SteeringMediaSessionPress();

    @Override
    public void start(AgentContext agentContext) throws Throwable {
        this.agentContext = agentContext;
        AgentDiagnostics.info(AGENT_ID, "agent.start", "requested");
        SteeringKeyManagerProfile profile = SteeringKeyManagerProfile.require(agentContext);
        contract = new SteeringMediaSessionContractSelector().select(agentContext);
        AgentDiagnostics.info(
                AGENT_ID,
                "capability.detect",
                "matched",
                "profile",
                profile.name,
                "contract",
                contract.id());
        context = agentContext.androidContext();
        running.set(true);
        try {
            registration =
                    SteeringTranslatorSinkHookCoordinator.register(
                            agentContext,
                            SteeringTranslatorSinkHookCoordinator.Slot.MEDIA_SESSION,
                            AGENT_ID,
                            new SteeringTranslatorSinkHookCoordinator.SequenceClient() {
                                @Override
                                public boolean onTranslated(KeyEvent raw, List<?> translated) {
                                    return false;
                                }

                                @Override
                                public List<?> onSequence(KeyEvent raw, List<?> translated) {
                                    return handleTranslated(raw, translated);
                                }
                            });
        } catch (Throwable failure) {
            running.set(false);
            closeContract();
            diagnoseFailure("agent.start", "failed", failure);
            throw failure;
        }
        AgentDiagnostics.info(AGENT_ID, "agent.start", "ready", "profile", profile.name);
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        AgentDiagnostics.debug(AGENT_ID, "config.change", "lifecycle_managed");
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false) && registration == null) {
            AgentDiagnostics.debug(AGENT_ID, "agent.stop", "already_stopped");
            return;
        }
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "requested");
        SteeringTranslatorSinkHookCoordinator.Registration current = registration;
        if (current != null) {
            current.close();
            if (registration == current) registration = null;
        }
        closeContract();
        press.clear();
        context = null;
        agentContext = null;
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "complete");
    }

    private List<?> handleTranslated(KeyEvent raw, List<?> translated) {
        if (!running.get() || raw == null) return translated;
        SteeringMediaSessionTranslatorAdapter.Event event =
                translatorAdapter.adapt(raw, translated);
        boolean exact = event != null;
        if (exact && event.phase == SteeringMediaSessionTranslatorAdapter.PHASE_DOWN) {
            Boolean call = inCall();
            exact = Boolean.FALSE.equals(call);
        }
        return press.handle(
                raw.getKeyCode(),
                raw.getAction(),
                translated,
                exact,
                new SteeringMediaSessionPress.Dispatch() {
                    @Override
                    public boolean run(int code) {
                        return dispatchShort(code);
                    }
                });
    }

    private boolean dispatchShort(int rawCode) {
        Boolean inCall = inCall();
        if (inCall == null || inCall.booleanValue()) {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "steering.key",
                    inCall == null ? "pass_through_call_state_unknown" : "pass_through_in_call",
                    "raw_code",
                    rawCode);
            return false;
        }
        try {
            MediaSessionManager manager =
                    (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (manager == null) {
                AgentDiagnostics.debug(AGENT_ID, "media_session.select", "manager_unavailable");
                return false;
            }
            List<MediaController> controllers = manager.getActiveSessions(null);
            Dispatch dispatch = selectDispatch(rawCode, controllers);
            if (dispatch == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "media_session.select",
                        "no_supported_session",
                        "raw_code",
                        rawCode,
                        "session_count",
                        controllers == null ? -1 : controllers.size());
                return false;
            }
            // Synchronous by contract: preserve OEM translation on any exception.
            dispatch.run();
            AgentDiagnostics.info(
                    AGENT_ID,
                    "media_session.dispatch",
                    "complete",
                    "raw_code",
                    rawCode,
                    "command",
                    dispatch.command.name());
            return true;
        } catch (Throwable failure) {
            diagnoseFailure("media_session.dispatch", "failed_open", failure, "raw_code", rawCode);
            return false;
        }
    }

    private Dispatch selectDispatch(int rawCode, List<MediaController> controllers) {
        if (controllers == null) return null;
        List<SteeringMediaSessionPolicy.Session> sessions =
                new ArrayList<SteeringMediaSessionPolicy.Session>();
        for (int index = 0; index < controllers.size(); index++) {
            MediaController controller = controllers.get(index);
            if (controller == null) continue;
            PlaybackState state = controller.getPlaybackState();
            if (state == null) continue;
            Integer usage = usage(controller);
            if (usage == null) continue;
            sessions.add(
                    new SteeringMediaSessionPolicy.Session(
                            index, usage.intValue(), state.getState(), state.getActions()));
        }
        SteeringMediaSessionPolicy.Decision decision = policy.select(rawCode, sessions);
        return decision == null
                ? null
                : new Dispatch(
                        controllers.get(decision.sessionIndex).getTransportControls(),
                        decision.command);
    }

    private Integer usage(MediaController controller) {
        try {
            MediaController.PlaybackInfo playbackInfo = controller.getPlaybackInfo();
            return playbackInfo == null || playbackInfo.getAudioAttributes() == null
                    ? null
                    : Integer.valueOf(playbackInfo.getAudioAttributes().getUsage());
        } catch (Throwable failure) {
            return null;
        }
    }

    private Boolean inCall() {
        try {
            TelecomManager manager =
                    (TelecomManager) context.getSystemService(Context.TELECOM_SERVICE);
            return manager == null ? null : Boolean.valueOf(manager.isInCall());
        } catch (Throwable failure) {
            diagnoseFailure("call_state.read", "failed_open", failure);
            return null;
        }
    }

    private static void diagnoseFailure(
            String event, String outcome, Throwable failure, Object... fields) {
        Object[] details = new Object[fields.length + 6];
        System.arraycopy(fields, 0, details, 0, fields.length);
        details[fields.length] = "exception";
        details[fields.length + 1] = AgentDiagnostics.failureClass(failure);
        details[fields.length + 2] = "message";
        details[fields.length + 3] = AgentDiagnostics.failureMessage(failure);
        details[fields.length + 4] = "stack";
        details[fields.length + 5] = AgentDiagnostics.failureStack(failure);
        AgentDiagnostics.error(AGENT_ID, event, outcome, details);
    }

    private static int singleTranslatedCode(List<?> translated) {
        if (translated == null || translated.size() != 1) return Integer.MIN_VALUE;
        Object value = translated.get(0);
        return value instanceof KeyEvent ? ((KeyEvent) value).getKeyCode() : Integer.MIN_VALUE;
    }

    private static final class Dispatch {
        private final MediaController.TransportControls controls;
        private final SteeringMediaSessionPolicy.Command command;

        Dispatch(
                MediaController.TransportControls controls,
                SteeringMediaSessionPolicy.Command command) {
            this.controls = controls;
            this.command = command;
        }

        void run() {
            if (command == SteeringMediaSessionPolicy.Command.NEXT) controls.skipToNext();
            else if (command == SteeringMediaSessionPolicy.Command.PREVIOUS)
                controls.skipToPrevious();
            else if (command == SteeringMediaSessionPolicy.Command.PLAY) controls.play();
            else if (command == SteeringMediaSessionPolicy.Command.PAUSE) controls.pause();
        }
    }

    private void closeContract() {
        AgentContractBinding current = contract;
        contract = null;
        if (current != null) current.close();
    }
}
