package ru.voboost.agents;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.json.JSONObject;

/**
 * Host-test capture of the lifecycle-fenced fault channel: binds a recording
 * {@link AgentContext.FaultReporter} to a fixture context (the production bind
 * is package-private and owned by the runtime controller) so JVM/Robolectric
 * suites can observe the exact terminal fault an agent publishes instead of
 * silently dropping it into the NONE reporter.
 */
public final class AgentFaultCapture {
    private final List<Record> terminals = new CopyOnWriteArrayList<Record>();
    private final List<Record> retryables = new CopyOnWriteArrayList<Record>();
    private final List<Long> clears = new CopyOnWriteArrayList<Long>();

    private AgentFaultCapture() {}

    public static AgentFaultCapture create() {
        return new AgentFaultCapture();
    }

    public int terminalReports() {
        return terminals.size();
    }

    public String lastTerminalKey() {
        return terminals.isEmpty() ? null : terminals.get(terminals.size() - 1).key;
    }

    public String lastTerminalReason() {
        return terminals.isEmpty() ? null : terminals.get(terminals.size() - 1).reason;
    }

    public int retryableReports() {
        return retryables.size();
    }

    public int clears() {
        return clears.size();
    }

    /** Bind this capture to a fixture context before the agent starts. */
    public void bindTo(AgentContext context) {
        context.bindFaultReporter(
                new AgentContext.FaultReporter() {
                    @Override
                    public void report(
                            long sequence,
                            String key,
                            String reason,
                            JSONObject details,
                            boolean terminal) {
                        (terminal ? terminals : retryables)
                                .add(new Record(sequence, key, reason, details));
                    }

                    @Override
                    public void clear(long sequence, String key) {
                        clears.add(sequence);
                    }
                });
    }

    private static final class Record {
        final long sequence;
        final String key;
        final String reason;
        final JSONObject details;

        Record(long sequence, String key, String reason, JSONObject details) {
            this.sequence = sequence;
            this.key = key;
            this.reason = reason;
            this.details = details;
        }
    }
}
