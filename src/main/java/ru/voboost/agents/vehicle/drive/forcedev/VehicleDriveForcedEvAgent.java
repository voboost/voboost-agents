package ru.voboost.agents.vehicle.drive.forcedev;

import java.util.Collections;

import ru.voboost.agents.AgentCanCommandsSession;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentInputObserver;
import ru.voboost.agents.AgentRuntimeFacts;

/** Captures OEM Forced EV input; the native daemon owns persistence and CAN control. */
public final class VehicleDriveForcedEvAgent extends AgentInputObserver {
    private VehicleDriveForcedEvIntentSession session;

    public VehicleDriveForcedEvAgent() {
        super("vehicle-drive-forced-ev");
    }

    @Override
    protected boolean nativeControlAvailable(AgentContext context) {
        AgentRuntimeFacts facts = context.runtimeFacts();
        Object android = facts.fact(AgentRuntimeFacts.Axis.ANDROID).value();
        return "8155".equals(facts.fact(AgentRuntimeFacts.Axis.CHIP).value())
                && "free".equals(facts.fact(AgentRuntimeFacts.Axis.VEHICLE).value())
                && "hybrid".equals(facts.fact(AgentRuntimeFacts.Axis.POWERTRAIN).value())
                && (Integer.valueOf(9).equals(android) || Integer.valueOf(11).equals(android));
    }

    @Override
    protected AgentContractCatalog catalog() {
        return VehicleDriveForcedEvContracts.catalog();
    }

    @Override
    protected Input createInput(AgentContext context, AgentContractBinding binding) {
        if ("canbus-command-v1".equals(binding.id())) {
            session = null;
            return new AgentCanCommandsSession(
                    context,
                    binding,
                    Collections.singletonMap(
                            "IVI_SOC_MODESET",
                            new AgentCanCommandsSession.State("command-state", 2, 5)));
        }
        session = new VehicleDriveForcedEvIntentSession(context, binding);
        return session;
    }

    @Override
    protected void updateInput(AgentConfig config) {
        if (session != null) session.confirmed(config);
    }

    @Override
    protected String unavailableMessage(String language) {
        return ru.voboost.ui.Lang.of(
                        "en",
                        "Forced EV: the mode switch is unavailable. Reopen the vehicle settings.",
                        "ru",
                        "Forced EV: переключатель режима недоступен. Откройте настройки машины"
                                + " заново.",
                        "zh",
                        "强制纯电模式：模式开关不可用，请重新打开车辆设置。")
                .resolve(language);
    }
}
