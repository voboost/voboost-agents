package ru.voboost.agents;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import android.content.Context;

import com.qinggan.canbus.CanBusManager;
import com.qinggan.canbus.VehicleStateStore;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

/** The production logger records whether the actual session saw a getter or an owned callback. */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = 28,
        shadows = AgentCanBusAccDiagnosticsTestUnit.LogPipe.class,
        instrumentedPackages = {"ru.voboost.agents.AgentLog"})
public class AgentCanBusAccDiagnosticsTestUnit {
    @Implements(value = AgentLog.class, isInAndroidSdk = false)
    public static class LogPipe {
        static final List<String> records = new ArrayList<>();

        @Implementation
        protected static void log(long timestamp, int level, String source, String message) {
            if (message.startsWith("VOBDBG1 ")) records.add(message.substring(8));
        }
    }

    private static AgentContractCatalog catalog() {
        String manager = "com.qinggan.canbus.CanBusManager";
        String listener = "com.qinggan.canbus.CanBusListener";
        AgentContractDefinition.BindingDefinition[] bindings = {
            new AgentContractDefinition.BindingDefinition(
                    "manager-factory",
                    AgentContractDefinition.BindingKind.STATIC_METHOD,
                    manager,
                    "getInstance",
                    "()Lcom/qinggan/canbus/CanBusManager;",
                    null),
            new AgentContractDefinition.BindingDefinition(
                    "acc-get",
                    AgentContractDefinition.BindingKind.METHOD,
                    manager,
                    "getAccStatus",
                    "()I",
                    null),
            new AgentContractDefinition.BindingDefinition(
                    "acc-callback",
                    AgentContractDefinition.BindingKind.METHOD,
                    listener,
                    "onAccStateChanged",
                    "(I)V",
                    null),
            new AgentContractDefinition.BindingDefinition(
                    "listener-register",
                    AgentContractDefinition.BindingKind.METHOD,
                    manager,
                    "registerCanBusListener",
                    "(Lcom/qinggan/canbus/CanBusListener;)V",
                    null),
            new AgentContractDefinition.BindingDefinition(
                    "listener-unregister",
                    AgentContractDefinition.BindingKind.METHOD,
                    manager,
                    "unregisterCanBusListener",
                    "(Lcom/qinggan/canbus/CanBusListener;)V",
                    null),
            new AgentContractDefinition.BindingDefinition(
                    "listener-constructor",
                    AgentContractDefinition.BindingKind.CONSTRUCTOR,
                    listener,
                    "<init>",
                    "()V",
                    null)
        };
        AgentContractDefinition contract =
                new AgentContractDefinition(
                        "acc-observation-fixture",
                        "acc-observation-fixture",
                        new AgentContractDefinition.MatchNode(
                                AgentContractDefinition.MatchKind.CLASS,
                                new AgentContractDefinition.MatchNode[0],
                                null,
                                manager,
                                null,
                                null,
                                null,
                                null,
                                null),
                        new AgentContractDefinition.SemanticDefinition[0],
                        new AgentContractDefinition.ReadDefinition[0],
                        new AgentContractDefinition.ActionDefinition[0],
                        new AgentContractDefinition.VerificationDefinition[0],
                        bindings);
        return new AgentContractCatalog(
                1,
                "acc-observation-fixture",
                "fixture",
                java.util.Collections.singletonList(contract));
    }

    @Test
    public void productionGetterAndCallbackOriginsAndOwnedRegistrationReachTheLogPipe()
            throws Throwable {
        LogPipe.records.clear();
        CanBusManager.resetForTest();
        CanBusManager.markConnected();
        CanBusManager.setVehicleStateStore(
                new VehicleStateStore() {
                    @Override
                    public int get(int state) {
                        return 2;
                    }

                    @Override
                    public void put(int state, int value) {}
                });
        final HookCallback[] callback = new HookCallback[1];
        Context application = RuntimeEnvironment.getApplication();
        AgentContext context =
                AgentFixtureContexts.createWithHooks(
                        "acc-observation-fixture",
                        new JSONObject(),
                        AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                        application,
                        CanBusManager.class.getClassLoader(),
                        "com.qinggan.systemservice",
                        new AgentFixtureContexts.Hooks() {
                            @Override
                            public Method hook(Member member, Object handler, Method invocation) {
                                callback[0] = (HookCallback) handler;
                                return (Method) member;
                            }

                            @Override
                            public boolean unhook(Member member) {
                                return true;
                            }
                        });
        AgentContractExecutor executor = AgentContractExecutor.create(context);
        AgentContractSelection selection =
                new AgentContractSelector().select("acc-observation-fixture", executor, catalog());
        assertTrue(selection.reason(), selection.isSelected());
        AgentContractBinding binding = selection.bind(executor);
        try (AgentCanBusAcc session = AgentCanBusAcc.open(context, binding)) {
            CanBusManager.getInstance().setAccStatusForTest(0);
            session.sample();
            Field listener = AgentCanBusAcc.class.getDeclaredField("listener");
            listener.setAccessible(true);
            callback[0].invoke(new Object[] {listener.get(session), 0});
        } finally {
            binding.close();
        }
        boolean getter = false, push = false, registered = false, unregistered = false;
        for (String encoded : LogPipe.records) {
            JSONObject record = new JSONObject(encoded);
            if ("acc.observe".equals(record.getString("event"))) {
                getter |= "getter".equals(record.getJSONObject("fields").getString("source"));
                push |= "callback".equals(record.getJSONObject("fields").getString("source"));
            }
            if ("acc.listener".equals(record.getString("event"))) {
                assertTrue(
                        record.getJSONObject("fields")
                                .getString("callback")
                                .endsWith("onAccStateChanged(I)V"));
                registered |= "registered".equals(record.getString("outcome"));
                unregistered |= "unregistered".equals(record.getString("outcome"));
            }
        }
        assertTrue("real getter record", getter);
        assertTrue("real owned callback record", push);
        assertTrue(registered);
        assertTrue(unregistered);
        CanBusManager.resetForTest();
    }
}
