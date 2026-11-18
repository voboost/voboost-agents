package ru.voboost.agents.settings.engineeringmenu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentReadinessCallback;

class SettingsEngineeringMenuLifecycleTest {
    @Test
    void stopAfterInstallSnapshotDoesNotDereferenceClearedProfileOrPublishReady() throws Exception {
        SettingsEngineeringMenuAgent agent = new SettingsEngineeringMenuAgent();
        CountingReadiness callback = new CountingReadiness();
        set(agent, "generation", 7L);
        set(
                agent,
                "profile",
                SettingsEngineeringMenuProfilePolicy.matchProcess("com.qinggan.app.setting"));
        set(agent, "readiness", callback);
        JSONObject details = agent.installationDetails(7L);
        assertNotNull(details);

        agent.stop();
        assertEquals("validation-view-capability", details.getString("profile"));
        Method ready =
                SettingsEngineeringMenuAgent.class.getDeclaredMethod("ready", JSONObject.class);
        ready.setAccessible(true);
        ready.invoke(agent, details);
        assertEquals(0, callback.readyCalls);
        assertEquals(0, callback.failedCalls);
        assertNull(agent.installationDetails(7L));
    }

    @Test
    void staleInstallGenerationCannotSnapshotCurrentProfile() throws Exception {
        SettingsEngineeringMenuAgent agent = new SettingsEngineeringMenuAgent();
        set(agent, "generation", 9L);
        set(
                agent,
                "profile",
                SettingsEngineeringMenuProfilePolicy.matchProcess("com.qinggan.app.setting"));
        assertNull(agent.installationDetails(8L));
        assertNotNull(agent.installationDetails(9L));
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = SettingsEngineeringMenuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static final class CountingReadiness implements AgentReadinessCallback {
        int readyCalls;
        int failedCalls;

        @Override
        public void ready(JSONObject details) {
            readyCalls++;
        }

        @Override
        public void failed(String reason, JSONObject details) {
            failedCalls++;
        }
    }
}
