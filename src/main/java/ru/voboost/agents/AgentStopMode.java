package ru.voboost.agents;

/** Whether removing an agent can safely restore the current process. */
public enum AgentStopMode {
    IN_PLACE,
    RESTART_PROCESS
}
