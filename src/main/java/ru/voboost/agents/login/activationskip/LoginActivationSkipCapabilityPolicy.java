package ru.voboost.agents.login.activationskip;

import java.lang.reflect.Method;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;

/** Selects one complete activation presentation flow before any hook is installed. */
final class LoginActivationSkipCapabilityPolicy {
    static final String RESUME_CHECK = "qinggan-resume-check-v1";

    private LoginActivationSkipCapabilityPolicy() {}

    static Capabilities resolve(AgentContext context) {
        if (context == null) throw new IllegalArgumentException("activation-context-required");
        AgentContractExecutor executor = AgentContractExecutor.create(context);
        boolean transferred = false;
        try {
            AgentContractSelection selection =
                    new AgentContractSelector()
                            .select(
                                    LoginActivationSkipAgent.AGENT_ID,
                                    executor,
                                    LoginActivationSkipContracts.catalog());
            if (!selection.isSelected()) {
                throw new IllegalStateException("activation-contract-" + selection.reason());
            }
            AgentContractBinding binding = selection.bind(executor);
            Capabilities capabilities = new Capabilities(binding);
            transferred = true;
            return capabilities;
        } finally {
            if (!transferred) executor.close();
        }
    }

    static final class Capabilities implements AutoCloseable {
        final String profile;
        final Method checkActive;
        final Method onStop;
        final Method onDestroy;
        final Method isActive;
        final Method getInstance;
        final Method goLauncher;
        private final AgentContractBinding binding;

        Capabilities(AgentContractBinding binding) {
            this.binding = binding;
            this.profile = binding.id();
            this.checkActive = binding.method("activation-check");
            this.onStop = binding.method("on-stop");
            this.onDestroy = binding.method("on-destroy");
            this.isActive = binding.method("activation-read");
            this.getInstance = binding.method("application-get");
            this.goLauncher = binding.method("launcher-open");
            if (!RESUME_CHECK.equals(profile)) {
                throw new IllegalStateException("activation-adapter-shape-mismatch:" + profile);
            }
        }

        int hookCount() {
            return 3;
        }

        @Override
        public void close() {
            binding.close();
        }
    }
}
