package ru.voboost.agents;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

/**
 * Typed event facade over the injection host's multiplexed pipe. The runtime owner persists
 * settings and confirms them through correlated mutation acknowledgements. Vehicle command
 * publications use a separate local cache; they never confirm a settings mutation or vehicle-side
 * application.
 */
public final class AgentEvents {
    private static final RequestIds REQUEST_IDS = RequestIds.secure();

    private AgentEvents() {}

    // Package-private recorder replacement for scoped host tests; native transport stays unchanged.
    static volatile AgentTransportDiagnostics transportDiagnostics =
            new AgentTransportDiagnostics("events");

    /**
     * Scoped test replacement for the JNI boundary. Production uses the native pipe and caches;
     * request-id allocation is never replaced.
     */
    public interface NativeBridge {
        void emit(long requestId, String source, String type, String payload);

        String takeMutationAck(long requestId);

        default String takeSaved(long requestId) {
            return null;
        }

        default String takeVehicleCommand(String source) {
            return null;
        }

        default String peekVehicleCommand(String source) {
            return null;
        }

        default long vehicleCommandTransportEpoch() {
            return 0L;
        }

        default boolean submitOwnedIntent(
                long requestId, String source, String type, String payload) {
            return false;
        }
    }

    private static volatile NativeBridge nativeBridge = null;

    /** Installs the test-only bridge; null restores the native default. */
    public static void installNativeBridge(NativeBridge bridge) {
        nativeBridge = bridge;
    }

    /**
     * Emit one event record to the daemon via the multiplexed pipe. The daemon parses the payload
     * as <configKey>:<value> and commits an atomic agents.json mutation. If the pipe is unavailable
     * this is a silent no-op.
     *
     * @param requestId non-negative epoch-scoped monotonic request id
     * @param source agent module name (e.g. "settings")
     * @param type event type (e.g. "checkbox", "radio") — for diagnostics
     * @param payload event payload as <configKey>:<value> (e.g. "agentForcedEv:true")
     */
    private static native void emit(long requestId, String source, String type, String payload);

    /**
     * Read the replayable desired/settings snapshot from the daemon's monotonic {@code A}
     * acknowledgement ({@code null} until that request is acknowledged).
     */
    private static native String takeMutationAck(long requestId);

    private static native String takeSavedNative(long requestId);

    /** Read a durable owner receipt independently of runtime application. */
    public static String takeSaved(long requestId) {
        if (requestId <= 0L) return null;
        try {
            NativeBridge bridge = nativeBridge;
            return bridge != null ? bridge.takeSaved(requestId) : takeSavedNative(requestId);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            transportDiagnostics.failed("saved-read", failure);
            return null;
        }
    }

    /** Ask the owner for its durable field value using the existing authenticated event lane. */
    public static long requestDesired(String fieldJson) {
        return emit("settings", "desired-read", "field:" + fieldJson);
    }

    /** Submit one Electric gesture; a receipt is not vehicle feedback. */
    public static long requestElectricClick() {
        long requestId = REQUEST_IDS.next();
        // Even an exception can follow delivery. Keep the identity for lookup/cancel.
        sendElectricClick(requestId, "click");
        return requestId;
    }

    /** Retry the same identity as a lookup; never allocate a new gesture. */
    public static boolean pollElectricClick(long requestId) {
        return sendElectricClick(requestId, "click");
    }

    /** Cancel only this gesture; a possible committed write still requires terminal observation. */
    public static boolean cancelElectricClick(long requestId) {
        return sendElectricClick(requestId, "cancel");
    }

    private static boolean sendElectricClick(long requestId, String action) {
        if (requestId <= 0L) return false;
        try {
            NativeBridge bridge = nativeBridge;
            if (bridge != null)
                bridge.emit(requestId, "vehicle-drive-forced-ev", "electric-click", action);
            else emit(requestId, "vehicle-drive-forced-ev", "electric-click", action);
            transportDiagnostics.succeeded("electric-click-poll");
            return true;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            transportDiagnostics.failed("electric-click-poll", failure);
            return false;
        }
    }

    private static native String takeVehicleCommandNative(String source);

    private static native String peekVehicleCommandNative(String source);

    private static native long vehicleCommandTransportEpochNative();

    /** Send one transport event; its id confirms neither owner admission nor OEM execution. */
    public static long emitVehicleCommand(String source, String json) {
        if (!vehicleSource(source)
                || json == null
                || json.isEmpty()
                || json.getBytes(StandardCharsets.UTF_8).length > 3072) return -1L;
        try {
            long requestId = REQUEST_IDS.next();
            NativeBridge bridge = nativeBridge;
            if (bridge != null)
                bridge.emit(requestId, source, "vehicle-command", "command:" + json);
            else emit(requestId, source, "vehicle-command", "command:" + json);
            transportDiagnostics.succeeded("vehicle-command-emit");
            return requestId;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            transportDiagnostics.failed("vehicle-command-emit", failure);
            return -1L;
        }
    }

    /** Consume the latest publication once; repeated wire delivery remains observable. */
    public static String takeVehicleCommand(String source) {
        return vehicleCommand(source, true);
    }

    /** Read only the current command grant, independently of registration/result publications. */
    public static String peekVehicleCommand(String source) {
        return vehicleCommand(source, false);
    }

    private static String vehicleCommand(String source, boolean take) {
        if (!vehicleSource(source)) return null;
        try {
            NativeBridge bridge = nativeBridge;
            String result =
                    bridge != null
                            ? (take
                                    ? bridge.takeVehicleCommand(source)
                                    : bridge.peekVehicleCommand(source))
                            : (take
                                    ? takeVehicleCommandNative(source)
                                    : peekVehicleCommandNative(source));
            transportDiagnostics.succeeded("vehicle-command-read");
            return result;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            transportDiagnostics.failed("vehicle-command-read", failure);
            return null;
        }
    }

    /** Local pipe epoch; zero means disconnected. This method does not wait for an IPC reply. */
    public static long vehicleCommandTransportEpoch() {
        try {
            NativeBridge bridge = nativeBridge;
            long epoch =
                    bridge != null
                            ? bridge.vehicleCommandTransportEpoch()
                            : vehicleCommandTransportEpochNative();
            transportDiagnostics.succeeded("vehicle-command-epoch");
            return Math.max(0L, epoch);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            transportDiagnostics.failed("vehicle-command-epoch", failure);
            return 0L;
        }
    }

    private static boolean vehicleSource(String source) {
        return "vehicle-drive-forced-ev".equals(source)
                || "vehicle-drive-pedestrian-warning".equals(source);
    }

    private static native boolean submitOwnedIntent(
            long requestId, String source, String type, String payload);

    /** Transfer an intent to the native process-owned lane; acceptance is pending, not durable. */
    public static long submitOwnedIntent(String source, String type, String payload) {
        try {
            long requestId = REQUEST_IDS.next();
            NativeBridge bridge = nativeBridge;
            boolean accepted =
                    bridge != null
                            ? bridge.submitOwnedIntent(requestId, source, type, payload)
                            : submitOwnedIntent(requestId, source, type, payload);
            transportDiagnostics.succeeded("owned-intent");
            return accepted ? requestId : -1L;
        } catch (Throwable failure) {
            transportDiagnostics.failed("owned-intent", failure);
            return -1L;
        }
    }

    /**
     * Emit an event with a fresh process/classloader-epoch request id.
     *
     * @param source agent module name
     * @param type event type for diagnostics
     * @param payload event payload as <configKey>:<value>
     */
    public static long emit(String source, String type, String payload) {
        long requestId;
        try {
            requestId = REQUEST_IDS.next();
            NativeBridge bridge = nativeBridge;
            if (bridge != null) {
                bridge.emit(requestId, source, type, payload);
            } else {
                emit(requestId, source, type, payload);
            }
            transportDiagnostics.succeeded("emit");
            return requestId;
        } catch (Throwable failure) {
            transportDiagnostics.failed("emit", failure);
            return -1L;
        }
    }

    /** Poll one correlated mutation acknowledgement; never throws. */
    public static String pollMutationAck(long requestId) {
        if (requestId < 0L) return null;
        try {
            NativeBridge bridge = nativeBridge;
            String acknowledgement =
                    bridge != null ? bridge.takeMutationAck(requestId) : takeMutationAck(requestId);
            transportDiagnostics.succeeded("poll-ack");
            return acknowledgement;
        } catch (Throwable failure) {
            transportDiagnostics.failed("poll-ack", failure);
            return null;
        }
    }

    /** Non-negative 63-bit ids: secure 31-bit epoch in the high word, sequence in the low word. */
    static final class RequestIds {
        interface EpochGenerator {
            long next(long previousEpoch);
        }

        private static final long MAX_EPOCH = 0x7fffffffL;
        private static final long MAX_SEQUENCE = 0xffffffffL;

        private final EpochGenerator epochGenerator;
        private final Set<Long> usedEpochs = new HashSet<>();
        private long epoch;
        private long sequence;

        RequestIds(long epoch, long sequence, EpochGenerator epochGenerator) {
            if (epoch <= 0 || epoch > MAX_EPOCH || sequence < 0 || sequence > MAX_SEQUENCE) {
                throw new IllegalArgumentException("invalid-agent-event-request-id-state");
            }
            if (epochGenerator == null) {
                throw new IllegalArgumentException("agent-event-epoch-generator-required");
            }
            this.epoch = epoch;
            this.sequence = sequence;
            this.epochGenerator = epochGenerator;
            usedEpochs.add(epoch);
        }

        static RequestIds secure() {
            final SecureRandom random = new SecureRandom();
            EpochGenerator generator =
                    new EpochGenerator() {
                        @Override
                        public long next(long previousEpoch) {
                            long candidate;
                            do {
                                candidate = ((long) random.nextInt()) & MAX_EPOCH;
                            } while (candidate == 0L || candidate == previousEpoch);
                            return candidate;
                        }
                    };
            return new RequestIds(generator.next(0L), 0L, generator);
        }

        synchronized long next() {
            if (sequence == MAX_SEQUENCE) {
                long replacement = epochGenerator.next(epoch);
                if (replacement <= 0 || replacement > MAX_EPOCH || !usedEpochs.add(replacement)) {
                    throw new IllegalStateException("agent-event-epoch-regeneration-failed");
                }
                epoch = replacement;
                sequence = 0L;
            }
            sequence++;
            return (epoch << 32) | sequence;
        }
    }
}
