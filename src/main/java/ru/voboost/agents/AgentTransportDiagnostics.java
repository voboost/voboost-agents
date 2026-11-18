package ru.voboost.agents;

import java.util.HashMap;
import java.util.Map;

/** Sanitized transport failures; repeated linkage failures form one outage episode. */
final class AgentTransportDiagnostics {
    interface FailureReporter {
        void report(String operation, String exceptionClass);
    }

    private final Map<String, String> linkageFailures = new HashMap<>();
    private final FailureReporter reporter;

    AgentTransportDiagnostics(final String source) {
        this(
                new FailureReporter() {
                    @Override
                    public void report(String operation, String exceptionClass) {
                        AgentDiagnostics.error(
                                source,
                                "transport.call",
                                "failed",
                                "operation",
                                operation,
                                "exception",
                                exceptionClass);
                    }
                });
    }

    AgentTransportDiagnostics(FailureReporter reporter) {
        this.reporter = reporter;
    }

    synchronized void failed(String operation, Throwable failure) {
        try {
            String reason = failure.getClass().getName();
            if (failure instanceof LinkageError) {
                if (reason.equals(linkageFailures.put(operation, reason))) return;
            } else {
                linkageFailures.remove(operation);
            }
            reporter.report(operation, reason);
        } catch (Throwable ignored) {
            // Diagnostics preserve the transport facade's never-throws contract.
        }
    }

    synchronized void succeeded(String operation) {
        linkageFailures.remove(operation);
    }
}
