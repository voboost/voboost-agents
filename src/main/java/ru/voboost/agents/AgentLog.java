package ru.voboost.agents;

/**
 * Agent log facade. Forwards every line to the voboost-inject daemon, which
 * owns the log file, timestamp formatting, and rotation (the agent never
 * touches the file). Backed by a JNI native method registered by the implant
 * at injection (before {@code AgentEntry.init}). All methods are no-ops on
 * failure so logging never crashes an agent.
 *
 * <p>Levels are {@code NONE(0)}, {@code ERROR(1)}, {@code INFO(2)} and
 * {@code DEBUG(3)}; higher values include more verbose records.
 *
 * <p>The agent stamps each line with {@link System#currentTimeMillis()} at
 * call time. This producer observation time is preserved by the collector;
 * the daemon separately owns canonical record time and sequence.
 *
 * <p>The native bridge transports severity, source and message to the collector.
 * The daemon creates the canonical JSONL envelope; producer timestamps remain
 * context inside that record.
 */
public final class AgentLog {
    interface Sink {
        void write(long timestampMs, int level, String source, String message);
    }

    private static volatile Sink testSink;

    static void setSinkForTest(Sink replacement) {
        testSink = replacement;
    }

    private AgentLog() {}

    /** Logging disabled. */
    public static final int NONE = 0;

    /** Error level. */
    public static final int ERROR = 1;

    /** Info level — logged at info/debug. */
    public static final int INFO = 2;

    /** Debug level — logged at debug only. */
    public static final int DEBUG = 3;

    /**
     * Write one line to the daemon log via the implant JNI bridge. The daemon
     * formats a canonical JSONL record preserving {@code timestampMs} as producer context and writes it
     * to its root-owned severity streams with the configured rotation.
     * Agent records use source {@code agent:<source>} and event
     * {@code log.agent}. If the log-pipe is unavailable (fd {@code < 0}) this
     * is a silent no-op.
     *
     * @param timestampMs event time in Unix milliseconds (agent stamps it)
     * @param level       one of {@link #ERROR}, {@link #INFO}, {@link #DEBUG}
     * @param source      module/agent name (e.g. "settings")
     * @param message     log text
     */
    private static native void log(long timestampMs, int level, String source, String message);

    /**
     * AgentLog an error message.
     *
     * @param source  module/agent name
     * @param message log text
     */
    public static void error(String source, String message) {
        try {
            write(ERROR, source, message);
        } catch (Throwable ignored) {
        }
    }

    /**
     * AgentLog an info message.
     *
     * @param source  module/agent name
     * @param message log text
     */
    public static void info(String source, String message) {
        try {
            write(INFO, source, message);
        } catch (Throwable ignored) {
        }
    }

    /**
     * AgentLog a debug message.
     *
     * @param source  module/agent name
     * @param message log text
     */
    public static void debug(String source, String message) {
        try {
            write(DEBUG, source, message);
        } catch (Throwable ignored) {
        }
    }

    private static void write(int level, String source, String message) {
        Sink sink = testSink;
        long timestamp = System.currentTimeMillis();
        if (sink == null) log(timestamp, level, source, message);
        else sink.write(timestamp, level, source, message);
    }
}
