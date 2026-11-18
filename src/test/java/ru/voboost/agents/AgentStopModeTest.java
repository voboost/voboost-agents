package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.font.cyrillic.FontCyrillicAgent;
import ru.voboost.agents.keyboard.en.KeyboardEnAgent;
import ru.voboost.agents.keyboard.ru.KeyboardRuAgent;
import ru.voboost.agents.launcher.apps.LauncherAppsAgent;
import ru.voboost.agents.settings.SettingsAgent;
import ru.voboost.agents.vehicle.drive.forcedev.VehicleDriveForcedEvAgent;
import ru.voboost.agents.vehicle.drive.pedestrianwarning.VehicleDrivePedestrianWarningAgent;

class AgentStopModeTest {
    @Test
    void unknownTeardownRequiresRestartWithoutCallingStop() {
        int[] stops = {0};
        Agent unknown =
                new Agent() {
                    @Override
                    public void start(AgentContext context) {}

                    @Override
                    public void stop() {
                        stops[0]++;
                    }
                };

        assertEquals(AgentStopMode.RESTART_PROCESS, unknown.stopMode());
        assertEquals(0, stops[0]);
    }

    @Test
    void nativeHookOwnersRequireRestart() {
        Agent[] agents = {
            new FontCyrillicAgent(),
            new KeyboardEnAgent(),
            new KeyboardRuAgent(),
            new LauncherAppsAgent(),
            new SettingsAgent()
        };
        for (Agent agent : agents) {
            assertEquals(
                    AgentStopMode.RESTART_PROCESS,
                    agent.stopMode(),
                    agent.getClass().getSimpleName());
        }
    }

    @Test
    void vehicleObserversUseTheirFencedInPlaceCleanup() {
        assertEquals(AgentStopMode.IN_PLACE, new VehicleDriveForcedEvAgent().stopMode());
        assertEquals(AgentStopMode.IN_PLACE, new VehicleDrivePedestrianWarningAgent().stopMode());
    }
}
