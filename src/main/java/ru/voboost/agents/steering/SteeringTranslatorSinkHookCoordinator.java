package ru.voboost.agents.steering;

import java.lang.reflect.Member;
import java.util.List;

import android.view.KeyEvent;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Owns the single process-wide TranslatorSink hook used by both steering IDs. */
public final class SteeringTranslatorSinkHookCoordinator {
    private static final String TRANSLATOR_SINK =
            "com.qinggan.keymanager.service.sinks.TranslatorSink";
    private static final Object LOCK = new Object();

    public enum Slot {
        MEDIA_APPS,
        MEDIA_SESSION
    }

    public interface Client {
        /** Returns true only after the synchronous action completed without throwing. */
        boolean onTranslated(KeyEvent raw, List<?> translated) throws Throwable;
    }

    public interface SequenceClient extends Client {
        List<?> onSequence(KeyEvent raw, List<?> translated) throws Throwable;
    }

    public interface Registration {
        void close();
    }

    private static Client mediaAppsClient;
    private static String mediaAppsAgentId;
    private static Client mediaSessionClient;
    private static String mediaSessionAgentId;
    private static HookHandle translatorHook;

    private SteeringTranslatorSinkHookCoordinator() {}

    public static Registration register(
            AgentContext context, Slot slot, String agentId, Client client) {
        if (context == null || client == null || agentId == null || agentId.trim().isEmpty()) {
            throw new IllegalArgumentException("context-agent-and-client-required");
        }
        synchronized (LOCK) {
            if (clientFor(slot) != null) {
                throw new IllegalStateException("steering slot already registered: " + slot);
            }
            setClient(slot, client);
            setAgentId(slot, agentId);
            if (translatorHook == null) {
                Member target =
                        context.hooker()
                                .method(TRANSLATOR_SINK, "translate", "android.view.KeyEvent");
                HookHandle installed =
                        context.hooker()
                                .hook(
                                        target,
                                        new HookMethod() {
                                            @Override
                                            protected void after(HookParam param) {
                                                dispatch(param);
                                            }
                                        });
                if (!installed.installed()) {
                    setClient(slot, null);
                    setAgentId(slot, null);
                    AgentDiagnostics.error(
                            agentId, "hook.install", "failed", "hook", "translator_sink");
                    throw new IllegalStateException("TranslatorSink hook not installed");
                }
                translatorHook = installed;
                AgentDiagnostics.info(
                        agentId, "hook.install", "complete", "hook", "translator_sink");
            }
            AgentDiagnostics.debug(agentId, "steering.register", "complete", "slot", slot.name());
            return new RegistrationImpl(slot, agentId, client);
        }
    }

    private static void dispatch(HookParam param) {
        if (param.throwable() != null) return;
        Object rawValue = param.arg(0);
        Object translatedValue = param.result();
        if (!(rawValue instanceof KeyEvent) || !(translatedValue instanceof List)) return;
        Client apps;
        String appsAgentId;
        Client session;
        String sessionAgentId;
        synchronized (LOCK) {
            apps = mediaAppsClient;
            appsAgentId = mediaAppsAgentId;
            session = mediaSessionClient;
            sessionAgentId = mediaSessionAgentId;
        }
        if (dispatchTo(appsAgentId, apps, (KeyEvent) rawValue, (List<?>) translatedValue)) {
            param.setResult(null);
            return;
        }
        if (session instanceof SequenceClient) {
            try {
                param.setResult(
                        ((SequenceClient) session)
                                .onSequence((KeyEvent) rawValue, (List<?>) translatedValue));
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        sessionAgentId,
                        "steering.dispatch",
                        "failed_open",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
            return;
        }
        if (dispatchTo(sessionAgentId, session, (KeyEvent) rawValue, (List<?>) translatedValue)) {
            param.setResult(null);
        }
    }

    private static boolean dispatchTo(
            String agentId, Client client, KeyEvent raw, List<?> translated) {
        if (client == null) return false;
        try {
            return client.onTranslated(raw, translated);
        } catch (Throwable failure) {
            // The stock translated list is left untouched on every failure.
            AgentDiagnostics.error(
                    agentId,
                    "steering.dispatch",
                    "failed_open",
                    "exception",
                    AgentDiagnostics.failureClass(failure),
                    "message",
                    AgentDiagnostics.failureMessage(failure),
                    "stack",
                    AgentDiagnostics.failureStack(failure));
            return false;
        }
    }

    private static Client clientFor(Slot slot) {
        return slot == Slot.MEDIA_APPS ? mediaAppsClient : mediaSessionClient;
    }

    private static void setClient(Slot slot, Client client) {
        if (slot == Slot.MEDIA_APPS) mediaAppsClient = client;
        else mediaSessionClient = client;
    }

    private static void setAgentId(Slot slot, String agentId) {
        if (slot == Slot.MEDIA_APPS) mediaAppsAgentId = agentId;
        else mediaSessionAgentId = agentId;
    }

    private static final class RegistrationImpl implements Registration {
        private final Slot slot;
        private final String agentId;
        private final Client client;
        private boolean closed;

        RegistrationImpl(Slot slot, String agentId, Client client) {
            this.slot = slot;
            this.agentId = agentId;
            this.client = client;
        }

        @Override
        public void close() {
            synchronized (LOCK) {
                if (closed) return;
                if (clientFor(slot) == client) {
                    setClient(slot, null);
                    setAgentId(slot, null);
                }
                if (mediaAppsClient == null
                        && mediaSessionClient == null
                        && translatorHook != null) {
                    AgentCleanup.unhook(translatorHook);
                    translatorHook = null;
                }
                closed = true;
                AgentDiagnostics.debug(
                        agentId, "steering.unregister", "complete", "slot", slot.name());
            }
        }
    }
}
