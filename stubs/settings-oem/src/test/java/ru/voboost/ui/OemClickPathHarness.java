package ru.voboost.ui;

/**
 * Test-only CORE07 harness: publishes the production SettingsPanelSpec panel
 * through the production Show mount (the same publish the SettingsAgent's
 * AgentContext.ui() performs), so the OEM widget click path is the real one:
 * Events.get().emit(owner, key, value) → the Show.wireField subscription →
 * the CheckboxSpec onCheck listener → SettingsMutations.submit.
 *
 * <p>Lives in this package only because Show's constructor is the
 * package-private production entry the AgentContext ui surface uses.
 */
public final class OemClickPathHarness {

    private OemClickPathHarness() {}

    /** Publish + re-publish lifecycle identical to the settings agent's. */
    public static Registration publishSettingsTab(Panel panel) {
        return new Show("settings", "settings", "voboost")
                .position(10)
                .title(Lang.of("ru", "Voboost", "en", "Voboost"))
                .panel(panel)
                .publish();
    }

    /** The OEM SettingListener.onCommonSwitchClick equivalent (Checkbox.java). */
    public static void clickCheckbox(String rowKey, boolean checked) {
        Events.get().emit("settings", rowKey, Boolean.toString(checked));
    }
}
