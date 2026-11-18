package ru.voboost.agents;

/** VM-fatal boundary shared by declarative contract probing and execution. */
public final class AgentContractFailures {
    private AgentContractFailures() {}

    public static void rethrowIfFatal(Throwable failure) {
        if (failure instanceof VirtualMachineError) {
            throw (VirtualMachineError) failure;
        }
        if (failure instanceof ThreadDeath) {
            throw (ThreadDeath) failure;
        }
    }

    static boolean isFatal(Throwable failure) {
        boolean fatal = failure instanceof VirtualMachineError || failure instanceof ThreadDeath;
        return fatal;
    }
}
