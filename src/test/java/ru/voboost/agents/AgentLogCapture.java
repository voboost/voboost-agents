package ru.voboost.agents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Captures the actual logging facade while a host test owns its sink. */
public final class AgentLogCapture implements AutoCloseable {
    public final List<String> errors = Collections.synchronizedList(new ArrayList<String>());

    /** Every captured line as its level and message. */
    public final List<Object[]> entries = Collections.synchronizedList(new ArrayList<Object[]>());

    public AgentLogCapture() {
        AgentLog.setSinkForTest(
                new AgentLog.Sink() {
                    @Override
                    public void write(long timestamp, int level, String source, String message) {
                        if (level == AgentLog.ERROR) errors.add(message);
                        entries.add(new Object[] {level, message});
                    }
                });
    }

    @Override
    public void close() {
        AgentLog.setSinkForTest(null);
    }
}
