package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Actual getter/listener session tests; the bridge delivers the real hook callback. */
final class AgentCanBusAccTest {
    public static final class Listener {
        public Listener() {}

        public void onAccStateChanged(int value) {}
    }

    public static final class Manager {
        static Manager instance;
        int value = 2;
        Runnable duringRead;
        final java.util.List<Listener> listeners = new ArrayList<>();

        public static Manager getInstance() {
            return instance;
        }

        public void registerCanBusListener(Listener listener) {
            listeners.add(listener);
        }

        public void unregisterCanBusListener(Listener listener) {
            listeners.remove(listener);
        }

        public int getAccStatus() {
            int sampled = value;
            Runnable callback = duringRead;
            duringRead = null;
            if (callback != null) callback.run();
            return sampled;
        }
    }

    static final class Bridge implements HookEngine.NativeBridge {
        HookCallback callback;
        int hooks, unhooks;

        @Override
        public Method hook(Member target, Object callback, Method method) {
            hooks++;
            this.callback = (HookCallback) callback;
            return (Method) target;
        }

        @Override
        public boolean unhook(Member target) {
            unhooks++;
            return true;
        }

        void deliver(Listener listener, int value) {
            try {
                callback.invoke(new Object[] {listener, value});
            } catch (Throwable failure) {
                throw new AssertionError(failure);
            }
        }
    }

    static AgentContractBinding binding() throws Exception {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("manager-factory", Manager.class.getMethod("getInstance"));
        handles.put("listener-constructor", Listener.class.getConstructor());
        handles.put(
                "listener-register",
                Manager.class.getMethod("registerCanBusListener", Listener.class));
        handles.put(
                "listener-unregister",
                Manager.class.getMethod("unregisterCanBusListener", Listener.class));
        handles.put("acc-get", Manager.class.getMethod("getAccStatus"));
        handles.put("acc-callback", Listener.class.getMethod("onAccStateChanged", int.class));
        return AgentContractBindingFixtures.binding(handles);
    }

    @Test
    void offOnBetweenPollsRetainsBoundaryAndDuplicateOnDoesNotCreateOne() throws Throwable {
        Manager.instance = new Manager();
        Bridge bridge = new Bridge();
        AgentContext context = AgentAccFixtures.context(new HookEngine("acc", bridge));
        try (AgentCanBusAcc first = AgentCanBusAcc.open(context, binding());
                AgentCanBusAcc second = AgentCanBusAcc.open(context, binding())) {
            assertEquals(1, bridge.hooks);
            assertEquals(0L, first.sample().offGeneration);
            for (Listener listener : new ArrayList<>(Manager.instance.listeners)) {
                bridge.deliver(listener, 0);
                bridge.deliver(listener, 2);
                bridge.deliver(listener, 2);
            }
            assertEquals(2, first.sample().value);
            assertEquals(1L, first.sample().offGeneration);
            assertEquals(1L, second.sample().offGeneration);
            first.close();
            assertEquals(0, bridge.unhooks);
            assertEquals(1, Manager.instance.listeners.size());
        }
        assertEquals(1, bridge.unhooks);
        assertTrue(Manager.instance.listeners.isEmpty());
    }

    @Test
    void callbackDuringReadWinsAndClosedSessionIgnoresLateEvents() throws Throwable {
        Manager.instance = new Manager();
        Bridge bridge = new Bridge();
        AgentContext context = AgentAccFixtures.context(new HookEngine("acc", bridge));
        AgentCanBusAcc session = AgentCanBusAcc.open(context, binding());
        Listener listener = Manager.instance.listeners.get(0);
        Manager.instance.duringRead =
                new Runnable() {
                    @Override
                    public void run() {
                        Manager.instance.value = 0;
                        bridge.deliver(listener, 0);
                    }
                };
        assertEquals(0, session.sample().value);
        assertEquals(1L, session.sample().offGeneration);
        Manager.instance.value = 1;
        assertEquals(-1, session.sample().value); // MCU ACC_ON=1 is not OEM ON=2.
        session.close();
        bridge.deliver(listener, 0);
        assertEquals(-1, session.sample().value);
        assertEquals(1L, session.sample().offGeneration);
    }
}
