package ru.voboost.agents.settings.engineeringmenu;

import org.json.JSONObject;

/** Android-free config and callback truth table for the OEM validation seam. */
public final class SettingsEngineeringMenuPolicy {
    public interface Destination {
        int validationType() throws Exception;

        boolean activityAvailable() throws Exception;

        void openHardware() throws Exception;

        void openClient() throws Exception;
    }

    public static final class Result {
        public final boolean suppressOriginal;
        public final String outcome;
        public final String terminalReason;

        private Result(boolean suppressOriginal, String outcome, String terminalReason) {
            this.suppressOriginal = suppressOriginal;
            this.outcome = outcome;
            this.terminalReason = terminalReason;
        }
    }

    public static boolean acceptsConfig(boolean enabled, String rawConfig) {
        if (!enabled || rawConfig == null) return false;
        try {
            return new JSONObject(rawConfig).length() == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public Result apply(boolean running, boolean mainThread, Destination destination) {
        if (!running) return pass("original-fallback", null);
        if (!mainThread) return pass("original-fallback", "unexpected-thread");
        if (destination == null) return pass("destination-unavailable", null);
        try {
            int type = destination.validationType();
            if (type != 1 && type != 2) return pass("type-pass-through", null);
            if (!destination.activityAvailable()) {
                return pass("destination-unavailable", null);
            }
            if (type == 1) {
                destination.openHardware();
                return suppress("type-1-opened");
            }
            destination.openClient();
            return suppress("type-2-opened");
        } catch (Throwable ignored) {
            return pass("original-fallback", "destination-invoke-failed");
        }
    }

    private static Result pass(String outcome, String terminalReason) {
        return new Result(false, outcome, terminalReason);
    }

    private static Result suppress(String outcome) {
        return new Result(true, outcome, null);
    }
}
