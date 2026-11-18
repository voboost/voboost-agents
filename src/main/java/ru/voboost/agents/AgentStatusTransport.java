package ru.voboost.agents;

import java.nio.charset.StandardCharsets;

/** Publishes bounded status snapshots through the native agent-to-daemon pipe. */
final class AgentStatusTransport {
    interface Emitter {
        void emit(long timestampMs, String process, String document);
    }

    private AgentStatusTransport() {}

    private static native void emit(long timestampMs, String process, String document);

    private static final Emitter NATIVE_EMITTER =
            new Emitter() {
                @Override
                public void emit(long timestampMs, String process, String document) {
                    AgentStatusTransport.emit(timestampMs, process, document);
                }
            };
    private static Emitter emitter = NATIVE_EMITTER;

    static void publish(AgentStatusDocument document) {
        if (document == null) return;
        byte[] bytes = document.toBytes();
        if (bytes.length > AgentStatusDocument.MAX_DOCUMENT_BYTES) return;
        try {
            emitter.emit(
                    System.currentTimeMillis(),
                    document.process(),
                    new String(bytes, StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
            // IPC failure must never crash or block the OEM process.
        }
    }

    static void setEmitterForTest(Emitter replacement) {
        emitter = replacement == null ? NATIVE_EMITTER : replacement;
    }
}
