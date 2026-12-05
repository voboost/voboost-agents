package ru.voboost.agents.settings;

import ru.voboost.agents.*;
import ru.voboost.agents.common.CommonAgentOptionPayload;
import ru.voboost.ui.UninstallCopy;

/** Pure ordering, localization, and event contract for the Voboost settings panel. */
public final class SettingsMenuPolicy {
    public static final String STARTUP_FIELD = "voboost-startup";

    private static final String DEFAULT_STARTUP = "interface";

    private static final String[] STARTUP_MODES = {"none", "hidden", "interface"};
    private static final String[][] STARTUP_LABELS = {
        {"Do not start", "Hidden", "Normal start"},
        {"Не запускать", "Скрытно", "Обычный запуск"},
        {"不启动", "隐藏启动", "正常启动"}
    };

    private SettingsMenuPolicy() {}

    public static int checkboxRowCount() {
        return GeneratedAgentCatalog.CHECKBOXES.length;
    }

    public static int interfaceRowCount() {
        return count("interface", "stable");
    }

    public static int vehicleRowCount() {
        return count("vehicle", "stable");
    }

    public static int unstableRowCount() {
        return count(null, "unstable");
    }

    public static String checkboxRowId(int index) {
        return GeneratedAgentCatalog.CHECKBOXES[index].id;
    }

    public static String checkboxConfigField(int index) {
        return checkboxRowId(index);
    }

    public static String checkboxConfigKey(int index) {
        return checkboxRowId(index);
    }

    public static String checkboxTitle(int index, String language) {
        return localized(GeneratedAgentCatalog.CHECKBOXES[index].title, language);
    }

    public static String checkboxDescription(int index, String language) {
        return localized(GeneratedAgentCatalog.CHECKBOXES[index].description, language);
    }

    public static String interfaceGroup(String language) {
        return isChinese(language) ? "界面" : isRussian(language) ? "Интерфейс" : "Interface";
    }

    public static String vehicleGroup(String language) {
        return isChinese(language) ? "车辆" : isRussian(language) ? "Автомобиль" : "Vehicle";
    }

    public static String unstableGroup(String language) {
        return isChinese(language) ? "测试功能" : isRussian(language) ? "Нестабильные" : "Unstable";
    }

    /** Localized title for a feature section; catalog categories remain independent. */
    public static String groupTitle(String sectionKey, String language) {
        if ("english-localization".equals(sectionKey))
            return isChinese(language)
                    ? "英语本地化"
                    : isRussian(language) ? "Английская локализация" : "English localization";
        if ("russian-localization".equals(sectionKey))
            return isChinese(language)
                    ? "俄语本地化"
                    : isRussian(language) ? "Русская локализация" : "Russian localization";
        if ("interface".equals(sectionKey)) return interfaceGroup(language);
        if ("cluster".equals(sectionKey))
            return isChinese(language) ? "仪表" : isRussian(language) ? "Приборная панель" : "Cluster";
        if ("vehicle".equals(sectionKey)) return vehicleGroup(language);
        if ("unstable".equals(sectionKey)) return unstableGroup(language);
        if ("media".equals(sectionKey))
            return isChinese(language) ? "多媒体" : isRussian(language) ? "Медиа" : "Media";
        if ("system".equals(sectionKey))
            return isChinese(language) ? "系统" : isRussian(language) ? "Система" : "System";
        throw new IllegalArgumentException("unknown section key: " + sectionKey);
    }

    public static String uninstallGroup(String language) {
        return UninstallCopy.group(language);
    }

    public static String uninstallDescription(String language) {
        return UninstallCopy.description(language);
    }

    public static String uninstallButtonText(String language) {
        return UninstallCopy.buttonText(language);
    }

    public static String uninstallAwaitingConfirmation(String language) {
        return UninstallCopy.awaitingConfirmation(language);
    }

    public static String uninstallStarted(String language) {
        return UninstallCopy.started(language);
    }

    public static String uninstallRetryableError(String language) {
        return UninstallCopy.retryableError(language);
    }

    private static int count(String category, String status) {
        int count = 0;
        for (GeneratedAgentCatalog.Entry entry : GeneratedAgentCatalog.CHECKBOXES) {
            if ((category == null || category.equals(entry.category))
                    && status.equals(entry.status)) {
                count++;
            }
        }
        return count;
    }

    private static String localized(java.util.Map<String, String> values, String language) {
        String normalized = language == null ? "en" : language;
        String exact = values.get(normalized);
        if (exact != null) return exact;
        int separator = normalized.indexOf('-');
        if (separator > 0) {
            String base = values.get(normalized.substring(0, separator));
            if (base != null) return base;
        }
        String english = values.get("en");
        if (english != null) return english;
        return values.isEmpty() ? "" : values.values().iterator().next();
    }

    public static int startupModeCount() {
        return STARTUP_MODES.length;
    }

    public static String startupMode(int index) {
        return STARTUP_MODES[index];
    }

    public static String startupLabel(int index, String language) {
        return STARTUP_LABELS[languageIndex(language)][index];
    }

    public static String startupDescription(String mode, String language) {
        String normalized = normalizeStartupMode(mode);
        if (isChinese(language)) {
            if ("none".equals(normalized))
                return "选择“不启动”后，Voboost 不会随车辆启动。连接电脑，通过 voboost-installer"
                        + " 将此设置改为“正常启动”或“隐藏启动”，即可重新开启。";
            if ("hidden".equals(normalized))
                return "下次启动车辆后，Voboost 正常运行，但设置标签页隐藏。在“系统”中连续快速点击 TBOX 版本即可打开。";
            return "下次启动车辆后，Voboost 正常运行，设置标签页始终可见。";
        }
        if (isRussian(language)) {
            if ("none".equals(normalized))
                return "При выборе «Не запускать» Voboost не будет запускаться при старте машины,"
                        + " пока вы не измените эту настройку на «Нормально» или «Скрытно». Для"
                        + " этого подключите компьютер и используйте voboost-installer.";
            if ("hidden".equals(normalized))
                return "При следующем запуске машины Voboost будет работать, но вкладка будет"
                        + " скрыта. Чтобы открыть её, несколько раз быстро нажмите на версию"
                        + " TBOX в разделе «Система».";
            return "При следующем запуске машины Voboost будет работать с видимой вкладкой"
                    + " настроек.";
        }
        if ("none".equals(normalized))
            return "Voboost will not start with the vehicle until you change this setting to Normal"
                    + " or Hidden. Connect a computer and use voboost-installer to change it.";
        if ("hidden".equals(normalized))
            return "From the next vehicle start, Voboost will work with its Settings tab hidden. To"
                    + " open it, tap the TBOX version several times quickly under System.";
        return "From the next vehicle start, Voboost will work with its Settings tab visible.";
    }

    public static String normalizeStartupMode(String value) {
        return contains(STARTUP_MODES, value) ? value : DEFAULT_STARTUP;
    }

    public static String booleanPayload(int index, boolean checked) {
        return checkboxConfigField(index) + ":" + checked;
    }

    public static String booleanPayload(String agentId, boolean checked) {
        if (agentId == null || agentId.isEmpty()) {
            throw new IllegalArgumentException("agent id required");
        }
        return agentId + ":" + checked;
    }

    /** Exact option payload consumed by daemon agent_events.rs. */
    public static String optionPayload(String agentId, String optionKey, String value) {
        return CommonAgentOptionPayload.optionPayload(agentId, optionKey, value);
    }

    public static String unknownApplicabilityWarning(String language) {
        if (isChinese(language)) return "兼容性尚未确认。请阅读此提示，然后再次启用以继续。";
        return isRussian(language)
                ? "Совместимость не подтверждена. Ознакомьтесь с предупреждением и повторите"
                        + " включение, чтобы продолжить."
                : "Compatibility is unverified. Review this warning and enable again to proceed.";
    }

    public static String startupPayload(String mode) {
        requireExact(STARTUP_MODES, mode, "startup mode");
        return STARTUP_FIELD + ":" + mode;
    }

    /**
     * Version banner of the first Voboost section. Single product version
     * (the separate voboost-inject version is gone); fail-safe on
     * null/empty input renders "unavailable".
     */
    public static String versionHeader(String version) {
        return "Voboost " + displayVersion(version);
    }

    public static int insertionIndex(int systemIndex, int childCount) {
        if (systemIndex < 0 || systemIndex >= childCount)
            throw new IllegalArgumentException("missing System row");
        return systemIndex + 1;
    }

    private static int languageIndex(String language) {
        return isChinese(language) ? 2 : isRussian(language) ? 1 : 0;
    }

    private static boolean isChinese(String language) {
        return "zh".equals(language) || "zh-CN".equals(language);
    }

    private static boolean isRussian(String language) {
        return "ru".equals(language);
    }

    private static boolean contains(String[] values, String candidate) {
        if (candidate == null) return false;
        for (String value : values) if (value.equals(candidate)) return true;
        return false;
    }

    private static void requireExact(String[] values, String candidate, String label) {
        if (!contains(values, candidate))
            throw new IllegalArgumentException("invalid " + label + ": " + candidate);
    }

    private static String displayVersion(String version) {
        return version == null || version.trim().isEmpty() ? "unavailable" : version.trim();
    }
}
