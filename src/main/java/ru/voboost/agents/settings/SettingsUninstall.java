package ru.voboost.agents.settings;

import ru.voboost.ui.Events;
import ru.voboost.ui.UninstallCopy;

/**
 * Customer-side state machine of the uninstall section. The panel button
 * reserves the one-shot {@link SettingsUninstallRequestGate} and hands the
 * confirmation to the executor-side OEM dialog flow over the process event
 * bus; terminal results update busy state or request a transient notification. Cancel and
 * delivery failure reopen the gate so the user may retry; an accepted (or
 * already busy) request latches the started status for the rest of the
 * panel lifetime — the daemon now owns the removal.
 */
final class SettingsUninstall {

    /** Event bus contract mirrored from the executor flow. */
    static final String REQUEST_OWNER = "ui-qinggan";

    static final String REQUEST_KEY = "uninstall-confirm";
    static final String RESULT_OWNER = "settings";
    static final String RESULT_KEY = "uninstall-result";

    private static final int STATE_IDLE = 0;
    private static final int STATE_AWAITING = 1;
    private static final int STATE_STARTED = 2;
    private static final int STATE_RETRYABLE = 3;
    private static final int STATE_SUBMITTING = 4;

    private final SettingsUninstallRequestGate gate = new SettingsUninstallRequestGate();
    private int state = STATE_IDLE;

    /** Button click: one request per panel lifetime unless a retry is due. */
    synchronized void onClick() {
        if (state == STATE_STARTED) return;
        if (!gate.reserve()) return;
        state = STATE_AWAITING;
        Events.get().emit(REQUEST_OWNER, REQUEST_KEY, "request");
    }

    /** Terminal result event from the executor flow. */
    synchronized void onResult(String value) {
        if (STATE_STARTED == state) return;
        if ("confirmed".equals(value)) {
            state = STATE_SUBMITTING;
            return;
        }
        if ("accepted".equals(value) || "busy".equals(value)) {
            state = STATE_STARTED;
            return;
        }
        if ("cancelled".equals(value)) {
            gate.deliveryFailed();
            state = STATE_IDLE;
            return;
        }
        // wrong-peer, unavailable and anything unrecognized: the request
        // never reached a durable owner, so the user may retry.
        gate.deliveryFailed();
        if (state != STATE_RETRYABLE)
            Events.get()
                    .emit(
                            "ui-qinggan",
                            "toast",
                            UninstallCopy.retryableError(ru.voboost.ui.SystemLanguage.current()));
        state = STATE_RETRYABLE;
    }

    /** Functional copy is stable throughout the operation. */
    synchronized String description(String language) {
        return UninstallCopy.description(language);
    }

    synchronized boolean busy() {
        return state == STATE_SUBMITTING || state == STATE_STARTED;
    }

    synchronized boolean started() {
        return state == STATE_STARTED;
    }
}
