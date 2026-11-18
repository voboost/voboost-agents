package ru.voboost.agents;

/** Agent-scoped authority to register exactly the Settings tab declared in signed metadata. */
public final class AgentSettingsTabs {
    private final String ownerId;
    private final AgentSettingsTabRegistry.Declaration declaration;
    private final String title;

    AgentSettingsTabs(
            String ownerId, AgentSettingsTabRegistry.Declaration declaration, String title) {
        if (ownerId == null || ownerId.isEmpty()) {
            throw new IllegalArgumentException("settings tab owner required");
        }
        this.ownerId = ownerId;
        this.declaration = declaration;
        this.title = title;
    }

    public boolean declared() {
        return declaration != null;
    }

    public AgentSettingsTabRegistry.Registration register(
            AgentSettingsTabRegistry.FragmentFactory factory) {
        return AgentSettingsTabRegistry.register(ownerId, declaration, title, factory);
    }
}
