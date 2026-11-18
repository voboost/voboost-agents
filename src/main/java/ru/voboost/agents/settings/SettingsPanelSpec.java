package ru.voboost.agents.settings;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.List;

import ru.voboost.agents.AgentProfile;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;
import ru.voboost.ui.UninstallCopy;

/**
 * Builds the published Voboost tab {@link Panel} from the customer-side {@link SettingsPanelModel}.
 *
 * <p>Structure contains the version banner and startup radio first, then one section per nonempty
 * agent category with one checkbox row per cataloged agent — dynamic count, no count limits. All
 * strings carry both language variants through {@link Lang}; the executor resolves them against the
 * effective language.
 *
 * <p>Listeners route into the same daemon mutation contracts the panel uses ({@code
 * radio|voboost-startup}, {@code checkbox|<agent-id>}) through {@link SettingsMutations}, which
 * also completes the correlated-ack loop so the confirmed state (including the daemon-side conflict
 * auto-disable, e.g. keyboard-en vs keyboard-ru) re-renders the panel.
 */
final class SettingsPanelSpec {

    private SettingsPanelSpec() {}

    /** Builds the tab panel for the confirmed model; null when unavailable. */
    static Panel panelFor(SettingsPanelModel model, SettingsUninstall uninstall) {
        if (model == null || !model.isAvailable()) return null;
        Panel panel = Panel.of();
        panel.section(startupSection(model));
        addGroupSection(
                panel, "english-localization", model.englishRows(), model.desiredRevision());
        addGroupSection(
                panel, "russian-localization", model.russianRows(), model.desiredRevision());
        addCategorySection(panel, "vehicle", model.vehicleRows(), model.desiredRevision());
        addCategorySection(panel, "interface", model.interfaceRows(), model.desiredRevision());
        addCategorySection(panel, "unstable", model.unstableRows(), model.desiredRevision());
        addGroupSection(panel, "media", model.mediaRows(), model.desiredRevision());
        addGroupSection(panel, "system", model.systemRows(), model.desiredRevision());
        panel.section(uninstallSection(uninstall));
        return panel;
    }

    /**
     * The last section of the Voboost tab: the anchored Uninstall action. The button hands the
     * confirmation to the executor-side OEM dialog flow over the event bus ({@link
     * SettingsUninstall}); the functional description is independent of flow state.
     */
    private static SectionSpec uninstallSection(final SettingsUninstall uninstall) {
        return SectionSpec.of("uninstall")
                .title(
                        Lang.of(
                                "ru",
                                UninstallCopy.group("ru"),
                                "en",
                                UninstallCopy.group("en"),
                                "zh",
                                UninstallCopy.group("zh")))
                .button(
                        ButtonSpec.of(
                                        "uninstall",
                                        Lang.of(
                                                "ru",
                                                UninstallCopy.buttonText("ru"),
                                                "en",
                                                UninstallCopy.buttonText("en"),
                                                "zh",
                                                UninstallCopy.buttonText("zh")))
                                .description(
                                        Lang.of(
                                                "ru", uninstall.description("ru"),
                                                "en", uninstall.description("en"),
                                                "zh", uninstall.description("zh")))
                                .busy(uninstall.busy())
                                .onClick(
                                        new Consumer<ButtonSpec>() {
                                            @Override
                                            public void accept(ButtonSpec button) {
                                                uninstall.onClick();
                                            }
                                        }));
    }

    /** Product version and next-boot startup selection. */
    private static SectionSpec startupSection(SettingsPanelModel model) {
        return SectionSpec.of("startup")
                .title(
                        Lang.of(
                                "ru",
                                "Voboost 1.0.0-beta1",
                                "en",
                                "Voboost 1.0.0-beta1",
                                "zh",
                                "Voboost 1.0.0-beta1"))
                .radio(startupRadio(model));
    }

    /** Startup mode override (none/hidden/interface) — the profile startup radio. */
    private static RadioSpec startupRadio(SettingsPanelModel model) {
        SettingsMutations.readDesired("radio", SettingsMenuPolicy.STARTUP_FIELD);
        RadioSpec startup =
                RadioSpec.of("startup")
                        .option(
                                "interface",
                                Lang.of(
                                        "ru",
                                        SettingsMenuPolicy.startupLabel(2, "ru"),
                                        "en",
                                        SettingsMenuPolicy.startupLabel(2, "en"),
                                        "zh",
                                        SettingsMenuPolicy.startupLabel(2, "zh")))
                        .option(
                                "hidden",
                                Lang.of(
                                        "ru",
                                        SettingsMenuPolicy.startupLabel(1, "ru"),
                                        "en",
                                        SettingsMenuPolicy.startupLabel(1, "en"),
                                        "zh",
                                        SettingsMenuPolicy.startupLabel(1, "zh")))
                        .option(
                                "none",
                                Lang.of(
                                        "ru",
                                        SettingsMenuPolicy.startupLabel(0, "ru"),
                                        "en",
                                        SettingsMenuPolicy.startupLabel(0, "en"),
                                        "zh",
                                        SettingsMenuPolicy.startupLabel(0, "zh")))
                        .descriptionBeside(startupDescription(model.startup()))
                        .optionDescription("none", startupDescription("none"))
                        .optionDescription("hidden", startupDescription("hidden"))
                        .optionDescription("interface", startupDescription("interface"))
                        .selected(
                                SettingsMutations.pendingRadioValue(
                                        SettingsMenuPolicy.STARTUP_FIELD,
                                        SettingsMenuPolicy.normalizeStartupMode(model.startup())))
                        .onValueChange(
                                new BiConsumer<RadioSpec, String>() {
                                    @Override
                                    public void accept(RadioSpec radio, String value) {
                                        String payload = SettingsMenuPolicy.startupPayload(value);
                                        if (SettingsMutations.inFlight("radio", payload)) return;
                                        SettingsMutations.submit("radio", payload);
                                    }
                                });
        return startup;
    }

    private static Lang startupDescription(String mode) {
        return Lang.of(
                "en",
                SettingsMenuPolicy.startupDescription(mode, "en"),
                "ru",
                SettingsMenuPolicy.startupDescription(mode, "ru"),
                "zh",
                SettingsMenuPolicy.startupDescription(mode, "zh"));
    }

    private static void addGroupSection(
            Panel panel,
            String key,
            final List<SettingsPanelModel.Row> rows,
            final long desiredRevision) {
        if (rows.isEmpty()) return;
        SectionSpec section = categorySection(key, rows, desiredRevision);
        boolean anyEnabled = false;
        boolean busy = false;
        for (SettingsPanelModel.Row row : rows) {
            anyEnabled |=
                    SettingsMutations.PENDING_ROW.choice(row.id, row.enabled, desiredRevision);
            busy |= SettingsMutations.PENDING_ROW.currentKey(row.id) != null;
        }
        section.headerCheckbox(
                CheckboxSpec.of(key, section.title())
                        .checked(anyEnabled)
                        .enabled(!busy)
                        .onCheck(
                                new BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec checkbox, Boolean checked) {
                                        boolean enabled = Boolean.TRUE.equals(checked);
                                        for (SettingsPanelModel.Row row : rows) {
                                            if (SettingsMutations.PENDING_ROW.choice(
                                                            row.id, row.enabled, desiredRevision)
                                                    == enabled) continue;
                                            String payload =
                                                    SettingsMenuPolicy.booleanPayload(
                                                            row.id, enabled);
                                            if (!SettingsMutations.inFlight("checkbox", payload))
                                                SettingsMutations.submit("checkbox", payload);
                                        }
                                    }
                                }));
        panel.section(section);
    }

    private static void addCategorySection(
            Panel panel, String key, List<SettingsPanelModel.Row> rows, long desiredRevision) {
        if (rows.isEmpty()) return;
        panel.section(categorySection(key, rows, desiredRevision));
    }

    private static SectionSpec categorySection(
            String key, List<SettingsPanelModel.Row> rows, long desiredRevision) {
        SectionSpec section =
                SectionSpec.of(key)
                        .title(
                                Lang.of(
                                        "ru",
                                        SettingsMenuPolicy.groupTitle(key, "ru"),
                                        "en",
                                        SettingsMenuPolicy.groupTitle(key, "en"),
                                        "zh",
                                        SettingsMenuPolicy.groupTitle(key, "zh")));
        for (SettingsPanelModel.Row row : rows) {
            section.checkbox(checkboxFor(row, desiredRevision));
        }
        return section;
    }

    /** One agent enable toggle; key is the agent id (dynamic, unlimited count). */
    private static CheckboxSpec checkboxFor(
            final SettingsPanelModel.Row row, long desiredRevision) {
        SettingsMutations.readDesired("checkbox", row.id);
        CheckboxSpec checkbox =
                CheckboxSpec.of(row.id, localized(row.entry, "title"))
                        .checked(
                                SettingsMutations.PENDING_ROW.choice(
                                        row.id, row.enabled, desiredRevision))
                        .enabled(SettingsMutations.PENDING_ROW.currentKey(row.id) == null)
                        .onCheck(
                                new BiConsumer<CheckboxSpec, Boolean>() {
                                    @Override
                                    public void accept(CheckboxSpec box, Boolean checked) {
                                        String payload =
                                                SettingsMenuPolicy.booleanPayload(
                                                        row.id, checked.booleanValue());
                                        if (SettingsMutations.inFlight("checkbox", payload)) return;
                                        SettingsMutations.submit("checkbox", payload);
                                    }
                                });
        Lang description = localized(row.entry, "description");
        if (description != null) {
            checkbox.description(description);
        }
        return checkbox;
    }

    /** Supported language variants of a catalog entry field, or null when blank. */
    private static Lang localized(AgentProfile.Entry entry, String field) {
        if (entry == null) return null;
        String ru;
        String en;
        if ("title".equals(field)) {
            ru = entry.title("ru");
            en = entry.title("en");
        } else {
            ru = entry.description("ru");
            en = entry.description("en");
        }
        if (isBlank(ru) || isBlank(en)) return null;
        String zh = "title".equals(field) ? entry.title("zh") : entry.description("zh");
        return Lang.of("ru", ru, "en", en, "zh", isBlank(zh) ? en : zh);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
