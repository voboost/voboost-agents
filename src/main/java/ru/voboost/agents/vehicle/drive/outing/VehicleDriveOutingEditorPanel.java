package ru.voboost.agents.vehicle.drive.outing;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;

/**
 * Editor {@link Panel} for the case 2 outing anchor: the two policy axes the
 * agent actually manages ({@code exit-target}, {@code above-speed}) as radios
 * plus a close button. Composed and shown by the ui-qinggan family executor
 * ({@code UiQingganOutingEditor}); every radio change is emitted through
 * {@code Events} with the agent id as owner, so mutations flow back through
 * {@link VehicleDriveOutingUiPublication}.
 */
final class VehicleDriveOutingEditorPanel {

    static final String SECTION_KEY = "outing";
    static final String EXIT_TARGET_KEY = "exit-target";
    static final String ABOVE_SPEED_KEY = "above-speed";
    static final String SAVE_KEY = "outing-save";
    static final String CLOSE_KEY = "outing-close";

    private VehicleDriveOutingEditorPanel() {}

    static Panel of(VehicleDriveOutingPolicyConfig policy) {
        VehicleDriveOutingPolicyConfig effective =
                policy == null ? VehicleDriveOutingPolicyConfig.original() : policy;
        return Panel.of()
                .section(
                        SectionSpec.of(SECTION_KEY)
                                .title(Lang.of("ru", "Режим Outing", "en", "Outing", "zh", "郊游模式"))
                                .radio(exitTarget(effective))
                                .radio(aboveSpeed(effective))
                                .button(save())
                                .button(close()));
    }

    private static RadioSpec exitTarget(VehicleDriveOutingPolicyConfig policy) {
        return RadioSpec.of(EXIT_TARGET_KEY)
                .title(Lang.of("ru", "При выходе", "en", "On exit", "zh", "退出时"))
                .option(
                        VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT,
                        Lang.of("ru", "Комфорт", "en", "Comfort", "zh", "舒适"))
                .option(
                        VehicleDriveOutingPolicyConfig.EXIT_TARGET_PREVIOUS,
                        Lang.of("ru", "Предыдущий", "en", "Previous mode", "zh", "上一个模式"))
                .selected(policy.exitTarget);
    }

    private static RadioSpec aboveSpeed(VehicleDriveOutingPolicyConfig policy) {
        return RadioSpec.of(ABOVE_SPEED_KEY)
                .title(Lang.of("ru", "Ограничение скорости", "en", "Speed limit", "zh", "限速"))
                .option(
                        VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT,
                        Lang.of("ru", "Выйти из Outing", "en", "Exit Outing", "zh", "退出郊游模式"))
                .option(
                        VehicleDriveOutingPolicyConfig.ABOVE_SPEED_KEEP,
                        Lang.of("ru", "Оставить Outing", "en", "Keep Outing", "zh", "保持郊游模式"))
                .selected(policy.aboveSpeed);
    }

    private static ButtonSpec save() {
        return ButtonSpec.of(SAVE_KEY, Lang.of("ru", "Сохранить", "en", "Save", "zh", "保存"));
    }

    private static ButtonSpec close() {
        return ButtonSpec.of(CLOSE_KEY, Lang.of("ru", "Отмена", "en", "Cancel", "zh", "取消"))
                .secondary(true);
    }
}
