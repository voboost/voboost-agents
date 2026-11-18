package ru.voboost.agents;

/**
 * Agent state facade. Forwards key-value state updates and owned reads to the
 * voboost-inject daemon via bounded request/reply pipes. The daemon atomic-writes each value to
 * /data/voboost/state/<source>_<key>.json (root-owned and daemon-written over
 * the pipe). Backed by a JNI
 * native method registered by the implant at injection.
 *
 * <p>Mirrors {@link ru.voboost.agents.AgentLog} — same JNI pattern, same no-op-on-failure
 * contract, same System.currentTimeMillis() stamping.
 *
 * <p>Used by persistence agents to persist the last observed vehicle state so
 * it survives reboot.
 */
public final class AgentState {
    interface StateIo {
        void set(String source, String key, String value);

        String get(String source, String key);
    }

    private static final StateIo NATIVE_IO =
            new StateIo() {
                @Override
                public void set(String source, String key, String value) {
                    AgentState.set(source, key, value);
                }

                @Override
                public String get(String source, String key) {
                    return AgentState.getNative(source, key);
                }
            };

    static volatile AgentTransportDiagnostics transportDiagnostics =
            new AgentTransportDiagnostics("state");

    private AgentState() {}

    /**
     * Write one key-value pair to the daemon state store via the multiplexed pipe.
     * The daemon writes the root-owned state file atomically.
     * If the pipe is unavailable this is a silent no-op.
     *
     * @param timestampMs event time in Unix milliseconds
     * @param source      agent module name (e.g. "vehicle-drive-forced-ev")
     * @param key         state key (e.g. "ivi-soc-modeset") — becomes the filename
     * @param value       state value (written as a JSON scalar: number, bool, or string)
     */
    private static native void set(long timestampMs, String source, String key, String value);

    /**
     * Read one source-owned value through the daemon request/reply pipes.
     * Returns {@code null} when the key is absent, owned by another source, the
     * daemon is unavailable, or the bounded native timeout expires.
     */
    private static native String getNative(String source, String key);

    /**
     * Triadic tagged read over the SAME wire request as {@link #getNative}:
     * the daemon already answers {@code ok|<value>}, {@code missing|} or
     * {@code error|}; this native surface decodes that status instead of
     * collapsing it. Answers {@code "value|<value>"}, {@code "absent|"} or
     * {@code null} = unavailable (no pipe, unsafe tokens, error status,
     * bounded timeout). Registered alongside the legacy native since
     * review-069 R1.
     */
    private static native String getNativeDetailed(String source, String key);

    private static native boolean clearNativeIf(String source, String key, String expected);

    /** Clear a scalar only when the daemon owner still stores the expected value. */
    public static boolean clearIf(String source, String key, String expected) {
        if (source == null || key == null || expected == null || expected.isEmpty()) return false;
        try {
            return clearNativeIf(source, key, expected);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return false;
        }
    }

    /**
     * Set a state value, stamped with the current time.
     *
     * @param source agent module name
     * @param key    state key
     * @param value  state value (any value — toString is used for non-String types)
     */
    public static void set(String source, String key, Object value) {
        try {
            set(System.currentTimeMillis(), source, key, String.valueOf(value));
            transportDiagnostics.succeeded("set");
        } catch (Throwable failure) {
            transportDiagnostics.failed("set", failure);
        }
    }

    /**
     * Set a state value with an explicit string value.
     */
    public static void set(String source, String key, String value) {
        try {
            set(System.currentTimeMillis(), source, key, value);
            transportDiagnostics.succeeded("set");
        } catch (Throwable failure) {
            transportDiagnostics.failed("set", failure);
        }
    }

    /**
     * Read one bounded state value owned by {@code source}. All failures are
     * fail-closed and return {@code null}; callers retain their local fallback.
     */
    public static String get(String source, String key) {
        return get(source, key, NATIVE_IO);
    }

    static String get(String source, String key, StateIo io) {
        if (source == null || key == null) return null;
        try {
            return io.get(source, key);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return null;
        }
    }

    /** Write and confirm exact durable readback; false means local state must not advance. */
    public static boolean setConfirmed(String source, String key, String value, int attempts) {
        return setConfirmed(source, key, value, attempts, NATIVE_IO);
    }

    /**
     * Distinguish a durable VALUE from an ABSENT key and an UNAVAILABLE read.
     * The native protocol already answers three ways ({@code ok|value},
     * {@code missing|}, {@code error|} plus read timeout); the fail-closed
     * {@link #get} collapses them all to null, which forces callers to guess
     * between "never set" and "cannot read right now". Callers that must not
     * act on a guess (e.g. before overwriting durable user intent) use this
     * triadic form. All failures stay fail-closed: UNAVAILABLE, never an
     * invented value.
     */
    public enum Read {
        VALUE,
        ABSENT,
        UNAVAILABLE
    }

    public static final class Detailed {
        public final Read read;
        public final String value;

        Detailed(Read read, String value) {
            this.read = read;
            this.value = value;
        }

        public boolean hasValue() {
            return read == Read.VALUE;
        }

        /** value-as-boolean; only a durable literal {@code true} is true. */
        public boolean isTrue() {
            return read == Read.VALUE && "true".equals(value);
        }
    }

    public static Detailed getDetailed(String source, String key) {
        if (source == null || key == null) return new Detailed(Read.UNAVAILABLE, null);
        try {
            String tagged = AgentState.getNativeDetailed(source, key);
            return decodeDetailed(tagged);
        } catch (UnsatisfiedLinkError missing) {
            // The tagged native is registered by the implant at injection; a
            // unit-test host or a pre-R1 implant exposes only the legacy
            // bridge. Fall back to its honest answer: null never claims
            // absence, so the read stays UNAVAILABLE, never ABSENT.
            try {
                String value = AgentState.getNative(source, key);
                return value == null
                        ? new Detailed(Read.UNAVAILABLE, null)
                        : new Detailed(Read.VALUE, value);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                return new Detailed(Read.UNAVAILABLE, null);
            }
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return new Detailed(Read.UNAVAILABLE, null);
        }
    }

    /**
     * Decode the native tagged answer. Package-visible for the unified
     * protocol-vector test (review-069 R1): every vector here mirrors a real
     * wire status, so Java and native agree on one contract.
     */
    static Detailed decodeDetailed(String tagged) {
        if (tagged == null) return new Detailed(Read.UNAVAILABLE, null);
        if ("absent|".equals(tagged)) return new Detailed(Read.ABSENT, null);
        if (tagged.startsWith("value|"))
            return new Detailed(Read.VALUE, tagged.substring("value|".length()));
        // Unknown tag: fail closed as UNAVAILABLE, never guess.
        return new Detailed(Read.UNAVAILABLE, null);
    }

    static boolean setConfirmed(String source, String key, String value, int attempts, StateIo io) {
        if (source == null || key == null || value == null || attempts <= 0) return false;
        for (int i = 0; i < attempts; i++) {
            io.set(source, key, value);
            if (value.equals(io.get(source, key))) return true;
        }
        return false;
    }
}
