package ru.voboost.agents;

import java.nio.charset.StandardCharsets;

import org.json.JSONObject;

/** Bounded machine-readable diagnostics transported through the existing agent log pipe. */
public final class AgentDiagnostics {
    static final String PREFIX = "VOBDBG1 ";
    static final int MAX_RECORD_BYTES = 3000;
    static final int MAX_SCALAR_CHARS = 256;
    static final int MAX_EXTRA_FIELDS = 12;

    private AgentDiagnostics() {}

    public static long bootTimeMs() {
        try {
            return android.os.SystemClock.elapsedRealtime();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return -1L;
        }
    }

    public static String formatVehicleRead(
            String agent,
            String read,
            String semantic,
            String status,
            String outcome,
            Object value,
            boolean baseline,
            long bootMs) {
        return format(
                agent,
                "vehicle.state",
                outcome,
                "read",
                read,
                "semantic",
                semantic,
                "readStatus",
                status,
                "stateMatched",
                "MATCH".equals(outcome),
                "baseline",
                baseline,
                "clockDomain",
                "android.elapsedRealtime",
                "observedAtBootMs",
                bootMs,
                "value",
                value);
    }

    public static void debug(String agent, String event, String outcome, Object... fields) {
        emit(AgentLog.DEBUG, agent, event, outcome, fields);
    }

    public static void info(String agent, String event, String outcome, Object... fields) {
        emit(AgentLog.INFO, agent, event, outcome, fields);
    }

    public static void error(String agent, String event, String outcome, Object... fields) {
        emit(AgentLog.ERROR, agent, event, outcome, fields);
    }

    public static void launcherPreparedDraw(Object... fields) {
        if (fields == null || fields.length != 26)
            throw new IllegalArgumentException("prepared-draw-fields");
        String[] keys = {
            "boot_id",
            "target_pid",
            "process_start_ticks",
            "code_generation",
            "package_name",
            "generation",
            "screen",
            "cache_key",
            "cache_source",
            "source_identity",
            "style_identity",
            "prepared_at_boot_ms",
            "draw_started_at_boot_ms"
        };
        for (int i = 0; i < keys.length; i++)
            if (!keys[i].equals(fields[i * 2]))
                throw new IllegalArgumentException("prepared-draw-key");
        AgentLog.debug(
                "launcher-apps",
                formatBounded(13, "launcher-apps", "icon.prepared-draw", "first-draw", fields));
    }

    static String format(String agent, String event, String outcome, Object... fields) {
        return formatBounded(MAX_EXTRA_FIELDS, agent, event, outcome, fields);
    }

    private static String formatBounded(
            int maxFields, String agent, String event, String outcome, Object... fields) {
        String failedField = "envelope";
        try {
            JSONObject root = new JSONObject();
            root.put("agent", token(agent, "unknown"));
            root.put("event", token(event, "unknown"));
            root.put("outcome", token(outcome, "unknown"));

            JSONObject extra = new JSONObject();
            int pairs = fields == null ? 0 : Math.min(fields.length / 2, maxFields);
            boolean truncated = fields != null && fields.length / 2 > maxFields;
            for (int i = 0; i < pairs; i++) {
                String key = token(String.valueOf(fields[i * 2]), "field" + i);
                failedField = key;
                Object value = scalar(fields[i * 2 + 1]);
                extra.put(key, value);
                root.put("fields", extra);
                if (byteLength(PREFIX + root.toString()) > MAX_RECORD_BYTES) {
                    extra.remove(key);
                    truncated = true;
                    break;
                }
            }
            if (extra.length() == 0) root.remove("fields");
            if (truncated) root.put("truncated", true);

            String encoded = PREFIX + root.toString();
            if (byteLength(encoded) <= MAX_RECORD_BYTES) return encoded;
            return PREFIX
                    + new JSONObject()
                            .put("agent", token(agent, "unknown"))
                            .put("event", token(event, "unknown"))
                            .put("outcome", token(outcome, "unknown"))
                            .put("truncated", true)
                            .toString();
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            // Token-only values need no JSON escaping. Keep this path independent of
            // JSONObject and user scalar conversion, either of which may have failed.
            return PREFIX
                    + "{\"agent\":\""
                    + token(agent, "unknown")
                    + "\",\"event\":\"format-failed\",\"outcome\":\"error\",\"fields\":{"
                    + "\"failedEvent\":\""
                    + token(event, "unknown")
                    + "\",\"failedOutcome\":\""
                    + token(outcome, "unknown")
                    + "\",\"failedField\":\""
                    + failedField
                    + "\",\"failureClass\":\""
                    + failureClass(failure)
                    + "\"}}";
        }
    }

    public static String failureClass(Throwable failure) {
        return failure == null ? "unknown" : token(failure.getClass().getName(), "unknown");
    }

    /** Compact failure message for diagnostics fields ("no-message" when absent). */
    public static String failureMessage(Throwable failure) {
        if (failure == null) return "unknown";
        String message = failure.getMessage();
        return message == null || message.trim().isEmpty() ? "no-message" : text(message);
    }

    /** Top stack frames plus the cause chain, pipe-joined and record-safe. */
    public static String failureStack(Throwable failure) {
        if (failure == null) return "unknown";
        StringBuilder out = new StringBuilder();
        StackTraceElement[] frames = failure.getStackTrace();
        int limit = frames == null ? 0 : Math.min(frames.length, 8);
        for (int i = 0; i < limit; i++) {
            if (out.length() > 0) out.append('|');
            out.append(frame(frames[i]));
        }
        Throwable cause = failure.getCause();
        int depth = 0;
        while (cause != null && depth < 3) {
            out.append("||cause:")
                    .append(failureClass(cause))
                    .append(':')
                    .append(failureMessage(cause));
            cause = cause.getCause();
            depth++;
        }
        return out.length() == 0 ? "no-frames" : out.toString();
    }

    private static String frame(StackTraceElement frame) {
        String source = frame == null ? "" : frame.toString();
        return token(source.replace('(', ':').replace(')', ':'), "frame");
    }

    private static void emit(
            int level, String agent, String event, String outcome, Object... fields) {
        String source = token(agent, "unknown");
        String message = format(source, event, outcome, fields);
        if (level == AgentLog.ERROR) {
            AgentLog.error(source, message);
        } else if (level == AgentLog.INFO) {
            AgentLog.info(source, message);
        } else {
            AgentLog.debug(source, message);
        }
    }

    private static Object scalar(Object value) {
        if (value == null) return "null";
        if (value instanceof Boolean || value instanceof Number) return value;
        if (value instanceof Throwable) return failureClass((Throwable) value);
        return text(String.valueOf(value));
    }

    private static String token(String value, String fallback) {
        String source = value == null ? "" : value.trim();
        if (source.isEmpty()) return fallback;
        StringBuilder safe = new StringBuilder(Math.min(source.length(), MAX_SCALAR_CHARS));
        for (int i = 0; i < source.length() && safe.length() < MAX_SCALAR_CHARS; i++) {
            char ch = source.charAt(i);
            boolean accepted =
                    (ch >= 'a' && ch <= 'z')
                            || (ch >= 'A' && ch <= 'Z')
                            || (ch >= '0' && ch <= '9')
                            || ch == '-'
                            || ch == '_'
                            || ch == '.'
                            || ch == ':';
            safe.append(accepted ? ch : '_');
        }
        return safe.length() == 0 ? fallback : safe.toString();
    }

    private static String text(String value) {
        if (value == null) return "unknown";
        StringBuilder safe = new StringBuilder(Math.min(value.length(), MAX_SCALAR_CHARS));
        for (int i = 0; i < value.length() && safe.length() < MAX_SCALAR_CHARS; i++) {
            char ch = value.charAt(i);
            safe.append(Character.isISOControl(ch) ? ' ' : ch);
        }
        return safe.toString().trim();
    }

    private static int byteLength(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }
}
