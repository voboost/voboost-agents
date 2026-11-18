package ru.voboost.agents;

/** Sticky process-local admission fence for the launcher's generated icon file cache. */
public final class AgentCacheFence {
    private static final Object LOCK = new Object();
    private static boolean closed;
    private static int admitted;

    private AgentCacheFence() {}

    public static boolean launcherIconsClosed() {
        synchronized (LOCK) {
            return closed;
        }
    }

    /** Covers the constructor as well as all reads, writes, recovery and eviction. */
    public static Lease acquireLauncherIcons() {
        synchronized (LOCK) {
            if (closed) return null;
            admitted++;
            return new Lease();
        }
    }

    static boolean closeAndDrainLauncherIcons() {
        synchronized (LOCK) {
            closed = true;
            while (admitted != 0) {
                try {
                    LOCK.wait();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return true;
        }
    }

    public static final class Lease implements AutoCloseable {
        private boolean released;

        private Lease() {}

        @Override
        public void close() {
            synchronized (LOCK) {
                if (released) return;
                released = true;
                admitted--;
                LOCK.notifyAll();
            }
        }
    }
}
