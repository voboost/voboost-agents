package ru.voboost.agents.vehicle.drive.pedestrianwarning;

import java.util.Collections;

import ru.voboost.agents.AgentCanCommandsSession;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentInputObserver;
import ru.voboost.agents.AgentRuntimeFacts;

/** Captures OEM pedestrian-warning input; the native daemon owns persistence and CAN control. */
public final class VehicleDrivePedestrianWarningAgent extends AgentInputObserver {
    public VehicleDrivePedestrianWarningAgent() {
        super("vehicle-drive-pedestrian-warning");
    }

    @Override
    protected boolean nativeControlAvailable(AgentContext context) {
        AgentRuntimeFacts facts = context.runtimeFacts();
        Object android = facts.fact(AgentRuntimeFacts.Axis.ANDROID).value();
        return "8155".equals(facts.fact(AgentRuntimeFacts.Axis.CHIP).value())
                && "free".equals(facts.fact(AgentRuntimeFacts.Axis.VEHICLE).value())
                && (Integer.valueOf(9).equals(android) || Integer.valueOf(11).equals(android));
    }

    @Override
    protected AgentContractCatalog catalog() {
        return VehicleDrivePedestrianWarningContracts.catalog();
    }

    @Override
    protected Input createInput(AgentContext context, AgentContractBinding binding) {
        if ("canbus-command-v1".equals(binding.id())) {
            return new AgentCanCommandsSession(
                    context,
                    binding,
                    Collections.singletonMap(
                            "HUM_VSP_FUNCTION_SW",
                            new AgentCanCommandsSession.State("command-state", 1, 2)));
        }
        return new VehicleDrivePedestrianWarningIntentSession(context, binding);
    }

    @Override
    protected String unavailableMessage(String language) {
        return ru.voboost.ui.Lang.of(
                        "en",
                        "Pedestrian warning: the sound switch is unavailable. Reopen the vehicle"
                                + " settings.",
                        "ru",
                        "Звук предупреждения пешеходов: переключатель недоступен. Откройте"
                                + " настройки машины заново.",
                        "zh",
                        "行人提示音：声音开关不可用，请重新打开车辆设置。")
                .resolve(language);
    }
}
