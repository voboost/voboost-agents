package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class AgentCanBusTest {
    public interface Listener {
        void onConnectStatusChange(boolean connected);
    }

    public static final class Manager {
        static boolean connected = true;
        static int initializations;
        static Listener listener;

        public static Manager getInstance() {
            if (!connected) throw new IllegalStateException("not initialized or disconnected");
            return new Manager();
        }

        public static Manager getInstance(Object context, Listener callback) {
            initializations++;
            listener = callback;
            return new Manager();
        }
    }

    public static final class Unavailable {
        public static Unavailable getInstance() {
            throw new IllegalStateException("not initialized");
        }

        public static Unavailable getInstance(Object context, Listener callback) {
            throw new AssertionError("null context must not initialize OEM dependency");
        }
    }

    @Test
    void connectedSingletonIsUntouchedAndDisconnectedRetriesInitializeOnlyOnce() throws Throwable {
        java.lang.reflect.Method factory = Manager.class.getMethod("getInstance");
        java.lang.reflect.Method initialize =
                Manager.class.getMethod("getInstance", Object.class, Listener.class);
        AgentCanBus.prepare(null, factory, initialize);
        assertEquals(0, Manager.initializations);
        Manager.connected = false;
        Object application = new Object();
        pending(application, factory, initialize);
        assertEquals(1, Manager.initializations);
        Manager.listener.onConnectStatusChange(false);
        pending(application, factory, initialize);
        assertEquals(1, Manager.initializations);
        Manager.connected = true;
        Manager.listener.onConnectStatusChange(true);
        AgentCanBus.prepare(application, factory, initialize);
        assertEquals(1, Manager.initializations);
    }

    @Test
    void unavailableApplicationCannotInitializeCan() throws Exception {
        pending(
                null,
                Unavailable.class.getMethod("getInstance"),
                Unavailable.class.getMethod("getInstance", Object.class, Listener.class));
    }

    private static void pending(
            final Object context,
            final java.lang.reflect.Method factory,
            final java.lang.reflect.Method initialize) {
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        AgentCanBus.prepare(context, factory, initialize);
                    }
                });
    }
}
