package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.vehicle.drive.pedestrianwarning.VehicleDrivePedestrianWarningAgent;
import ru.voboost.reflect.Reflect;

class VehicleDriveForcedEvRoleSupportTestUnit {
    @Test
    void bothAndroidRolesRejectUnimplementedFamiliesWithoutChangingTheSavedChoice()
            throws Exception {
        for (int android : new int[] {9, 11}) {
            for (String chip : new String[] {"8155", "nxp"}) {
                for (String vehicle : new String[] {"free", "dreamer"}) {
                    for (String powertrain : new String[] {"ev", "hybrid"}) {
                        AgentContext context =
                                context(
                                        AgentRuntimeFacts.known(
                                                chip, vehicle, android, powertrain, "china"));
                        boolean backend = "8155".equals(chip) && "free".equals(vehicle);
                        assertEquals(
                                backend && "hybrid".equals(powertrain),
                                new VehicleDriveForcedEvAgent().nativeControlAvailable(context));
                        assertEquals(backend, pedestrianAvailable(context));
                        assertEquals("off", context.config().get("intent", String.class));
                    }
                }
            }
        }
    }

    @Test
    void unknownRolesNeverInstallBeforeCapabilitySelection() throws Exception {
        AgentContext context =
                context(
                        AgentRuntimeFacts.allUnknown(
                                AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE));
        assertFalse(new VehicleDriveForcedEvAgent().nativeControlAvailable(context));
        assertFalse(pedestrianAvailable(context));
        assertEquals("off", context.config().get("intent", String.class));
    }

    private static boolean pedestrianAvailable(AgentContext context) throws Exception {
        Method available =
                VehicleDrivePedestrianWarningAgent.class.getDeclaredMethod(
                        "nativeControlAvailable", AgentContext.class);
        available.setAccessible(true);
        return (Boolean) available.invoke(new VehicleDrivePedestrianWarningAgent(), context);
    }

    private static AgentContext context(AgentRuntimeFacts facts) throws Exception {
        Constructor<AgentContext> constructor =
                AgentContext.class.getDeclaredConstructor(
                        String.class,
                        AgentConfig.class,
                        AgentRuntimeFacts.class,
                        HookEngine.class,
                        AgentScheduler.class,
                        Reflect.class,
                        android.content.Context.class,
                        ClassLoader.class,
                        String.class);
        constructor.setAccessible(true);
        JSONObject saved = new JSONObject().put("intent", "off");
        return constructor.newInstance(
                "vehicle-drive-forced-ev",
                new AgentConfig(saved, true),
                facts,
                new HookEngine("vehicle-drive-forced-ev"),
                new AgentScheduler("vehicle-drive-forced-ev"),
                new Reflect(),
                null,
                null,
                null);
    }
}
