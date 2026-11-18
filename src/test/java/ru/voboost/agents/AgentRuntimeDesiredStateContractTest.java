package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Field;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

final class AgentRuntimeDesiredStateContractTest {
    @AfterEach
    void resetEntryState() throws Exception {
        initialized().setBoolean(null, false);
        AgentEntry.stopRuntime();
        AgentProfileState.clear();
    }

    @Test
    void lateRegistrationUnavailableModuleAndStaleProjectionAllFailClosed() throws Exception {
        initialized().setBoolean(null, true);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentEntry.registerModule(
                                "late",
                                "example.Late",
                                new String[] {"com.qinggan.app.setting"},
                                AgentRuntimeDesiredStateContractTest.class.getClassLoader());
                    }
                });

        assertNull(AgentRegistry.create("unavailable", "com.qinggan.app.setting"));

        AgentRuntimeControllerTest controller = new AgentRuntimeControllerTest();
        controller.clearRegistry();
        controller.omittedProjectionCannotReactivateSettingsOrReuseGenerationN();
        controller.clearRegistry();
    }

    private static Field initialized() throws Exception {
        Field field = AgentEntry.class.getDeclaredField("initialized");
        field.setAccessible(true);
        return field;
    }
}
