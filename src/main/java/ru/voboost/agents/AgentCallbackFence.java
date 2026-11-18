package ru.voboost.agents;

/** Fences callbacks from lifecycle stop or replacement without locking application code. */
public final class AgentCallbackFence {
    private static final String TAG = "AgentCallbackFence";
    private static final long STOP_WAIT_MILLIS = 5000L;

    private boolean accepting;
    private boolean rejectedReported;
    private int inFlight;
    private final ThreadLocal<Integer> localDepth = new ThreadLocal<>();

    public synchronized void open() {
        AgentLog.debug(TAG, "open: inFlight=" + inFlight);
        if (inFlight != 0) {
            AgentLog.debug(TAG, "open: busy, throwing");
            throw new IllegalStateException("agent-callback-fence-busy");
        }
        accepting = true;
        rejectedReported = false;
        AgentLog.debug(TAG, "open: fence opened");
    }

    public synchronized Ticket enter() {
        if (!accepting) {
            if (!rejectedReported) {
                rejectedReported = true;
                AgentDiagnostics.debug(TAG, "callback.fence", "not-accepting");
            }
            return null;
        }
        inFlight++;
        Integer depth = localDepth.get();
        localDepth.set(depth == null ? 1 : depth + 1);
        return new Ticket(this);
    }

    public void closeAndDrain() {
        AgentLog.debug(TAG, "closeAndDrain");
        close();
        drain();
    }

    public synchronized void close() {
        AgentLog.debug(TAG, "close: fence closing");
        accepting = false;
        rejectedReported = false;
        AgentLog.debug(TAG, "close: accepting=false");
    }

    public void drain() {
        AgentLog.debug(TAG, "drain: start");
        Integer depth = localDepth.get();
        if (depth != null && depth != 0) {
            AgentLog.debug(TAG, "drain: reentrant depth=" + depth + ", throwing");
            throw new IllegalStateException("agent-callback-drain-reentrant");
        }
        long deadline = System.currentTimeMillis() + STOP_WAIT_MILLIS;
        AgentLog.debug(TAG, "drain: deadline=" + deadline + " inFlight=" + inFlight);
        synchronized (this) {
            while (inFlight != 0) {
                long remaining = deadline - System.currentTimeMillis();
                AgentLog.debug(
                        TAG, "drain: waiting, remaining=" + remaining + " inFlight=" + inFlight);
                if (remaining <= 0) {
                    AgentLog.debug(TAG, "drain: timeout, throwing");
                    throw new IllegalStateException("agent-callback-drain-pending");
                }
                try {
                    wait(remaining);
                } catch (InterruptedException failure) {
                    AgentLog.debug(TAG, "drain: interrupted, throwing");
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("agent-callback-drain-interrupted", failure);
                }
            }
        }
        AgentLog.debug(TAG, "drain: done, inFlight=0");
    }

    private synchronized void leave() {
        Integer depth = localDepth.get();
        if (depth == null || depth <= 1) localDepth.remove();
        else localDepth.set(depth - 1);
        if (--inFlight == 0) {
            notifyAll();
        }
    }

    public static final class Ticket implements AutoCloseable {
        private AgentCallbackFence owner;

        private Ticket(AgentCallbackFence owner) {
            this.owner = owner;
        }

        @Override
        public void close() {
            AgentCallbackFence current = owner;
            if (current == null) {
                return;
            }
            owner = null;
            current.leave();
        }
    }
}
