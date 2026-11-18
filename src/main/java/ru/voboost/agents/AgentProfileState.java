package ru.voboost.agents;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Core-ABI bus carrying the latest confirmed {@link AgentProfile} from
 * the desired document to the settings module's panel controller. The core
 * (`agent-common.dex`) cannot reference module classes, so the settings module
 * subscribes only while its lifecycle is active and the runtime controller publishes at the
 * validated desired-document commit before invoking lifecycle callbacks.
 */
public final class AgentProfileState {
    private static final String TAG = "AgentProfileState";

    /** Notified on the publisher's thread; implementations must hop threads. */
    public interface Listener {
        void onProjection(AgentProfile projection);
    }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile AgentProfile latest;

    private AgentProfileState() {}

    public static void subscribe(Listener listener) {
        if (listener != null) {
            LISTENERS.addIfAbsent(listener);
        }
    }

    public static void unsubscribe(Listener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static AgentProfile latest() {
        return latest;
    }

    /** Revoke the process-local projection when its owning desired state is gone. */
    public static void clear() {
        latest = null;
    }

    public static void publish(AgentProfile projection) {
        if (projection == null) {
            return;
        }
        latest = projection;
        for (Listener listener : LISTENERS) {
            try {
                listener.onProjection(projection);
            } catch (Throwable failure) {
                AgentLog.error(TAG, "projection listener failed: " + failure);
            }
        }
    }
}
