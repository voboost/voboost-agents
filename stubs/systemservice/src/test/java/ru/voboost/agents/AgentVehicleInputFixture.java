package ru.voboost.agents;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import android.content.Context;
import android.content.ContextWrapper;

import com.qinggan.canbus.CanBusManager;

import org.json.JSONObject;
import org.robolectric.RuntimeEnvironment;

/** Real Android context and HookCallback execution; only JNI transports are replaced. */
public final class AgentVehicleInputFixture implements AutoCloseable {
    public final AgentA09TestKit.DeterministicScheduler scheduler =
            new AgentA09TestKit.DeterministicScheduler("vehicle-input-fixture");
    public final Map<Method, HookCallback> hooks = new LinkedHashMap<>();
    public final List<String> captured = new ArrayList<>();
    public final List<String> notices = new ArrayList<>();
    public final java.util.Set<Method> failUnhookOnce = new java.util.HashSet<>();
    public final java.util.Set<Method> failHookOnce = new java.util.HashSet<>();
    public final java.util.Set<Method> fatalUnhookOnce = new java.util.HashSet<>();
    public AgentRuntimeFacts facts;
    public int ready;
    public int failed;
    public int applications;
    public int ackPolls;
    public boolean accepting = true;
    public JSONObject details;
    private final ru.voboost.ui.Registration notification;

    public AgentVehicleInputFixture() {
        CanBusManager.resetForTest();
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        throw new AssertionError("vehicle input must use the owned lane");
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        ackPolls++;
                        return null;
                    }

                    @Override
                    public boolean submitOwnedIntent(
                            long request, String source, String type, String payload) {
                        if (accepting) captured.add(source + "|" + type + "|" + payload);
                        return accepting;
                    }
                });
        notification = ru.voboost.ui.Events.get().on("ui-qinggan", "toast", notices::add);
    }

    public AgentContext context(String source, String host, int android) {
        Context application =
                new ContextWrapper(RuntimeEnvironment.getApplication()) {
                    @Override
                    public String getPackageName() {
                        return host;
                    }
                };
        AgentFixtureContexts.Hooks recorder =
                new AgentFixtureContexts.Hooks() {
                    @Override
                    public Method hook(Member target, Object callback, Method callbackMethod) {
                        if (failHookOnce.remove(target))
                            throw new IllegalStateException("fixture-hook");
                        hooks.put((Method) target, (HookCallback) callback);
                        return (Method) target;
                    }

                    @Override
                    public boolean unhook(Member target) {
                        if (fatalUnhookOnce.remove(target)) throw new ThreadDeath();
                        if (failUnhookOnce.remove(target))
                            throw new IllegalStateException("fixture-unhook");
                        hooks.remove(target);
                        return true;
                    }
                };
        return AgentFixtureContexts.createWithHookEngine(
                source,
                new JSONObject(),
                facts == null
                        ? AgentRuntimeFacts.known("8155", "free", android, "hybrid", "china")
                        : facts,
                application,
                getClass().getClassLoader(),
                host,
                AgentHookEngineFixture.hookEngine(recorder),
                scheduler);
    }

    public AgentStartHandle start(AgentAsync observer, String source, String host, int android)
            throws Throwable {
        AgentStartHandle handle =
                observer.startAsync(
                        context(source, host, android),
                        1,
                        new AgentReadinessCallback() {
                            @Override
                            public void ready(JSONObject value) {
                                ready++;
                                details = value;
                            }

                            @Override
                            public void failed(String reason, JSONObject value) {
                                failed++;
                                details = value;
                            }

                            @Override
                            public void application(AgentStartupApplication value) {
                                applications++;
                            }
                        });
        scheduler.ticksAll(40);
        return handle;
    }

    public Object invoke(Method method, Object... arguments) throws Throwable {
        HookCallback callback = hooks.get(method);
        if (callback == null) throw new AssertionError("missing hook " + method);
        return callback.invoke(arguments);
    }

    @Override
    public void close() {
        notification.close();
        AgentEvents.installNativeBridge(null);
        CanBusManager.resetForTest();
    }
}
