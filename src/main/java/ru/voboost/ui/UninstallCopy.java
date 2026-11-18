package ru.voboost.ui;

/**
 * Shared uninstall copy for the whole removal flow. Both module sides read
 * it: the settings agent renders the functional panel description and notifications, the
 * ui-qinggan executor renders the OEM confirm dialog — one source of truth,
 * no per-module copies drifting apart. Every method resolves the exact
 * three-language copy against the given language tag ("ru*" is Russian, anything
 * else is English; zh/zh-CN is Simplified Chinese).
 */
public final class UninstallCopy {

    private UninstallCopy() {}

    /** Section title of the Voboost tab's last section. */
    public static String group(String language) {
        if (isChinese(language)) return "卸载";
        return isRussian(language) ? "Удаление" : "Uninstall";
    }

    /** The anchored action button label. */
    public static String buttonText(String language) {
        if (isChinese(language)) return "卸载";
        return isRussian(language) ? "Удалить" : "Uninstall";
    }

    /** Idle description of the section; doubles as the confirm dialog message. */
    public static String description(String language) {
        if (isChinese(language)) return "完全卸载 Voboost。确认后请勿操作车机，等待最后一次车机重启。";
        return isRussian(language)
                ? "Полностью удалить Voboost. После подтверждения ничего не нажимайте и дождитесь"
                        + " одного завершающего перезапуска мультимедиа."
                : "Completely remove Voboost. After confirming, do not interact with the"
                        + " multimedia system and wait for one final multimedia reboot.";
    }

    /** Status while the OEM confirm dialog is open. */
    public static String awaitingConfirmation(String language) {
        if (isChinese(language)) return "Voboost 确认对话框已打开。请在其中确认或取消卸载。";
        return isRussian(language)
                ? "Открыто подтверждение Voboost. Подтвердите или отмените удаление в нём."
                : "Voboost confirmation is open. Confirm or cancel removal there.";
    }

    /** Status after the daemon accepted the removal. */
    public static String started(String language) {
        if (isChinese(language)) return "卸载已开始，清理将自动继续。请勿操作车机，等待最后一次重启。";
        return isRussian(language)
                ? "Удаление запущено. Очистка продолжится автоматически. Ничего не нажимайте и"
                        + " дождитесь одного завершающего перезапуска мультимедиа."
                : "Removal started. Cleanup will continue automatically. Do not interact with the"
                        + " multimedia system; wait for one final reboot.";
    }

    /** Status when the request could not be delivered; the user may retry. */
    public static String retryableError(String language) {
        if (isChinese(language)) return "无法打开 Voboost 确认对话框，或无法验证结果。点击“卸载 Voboost”重试。";
        return isRussian(language)
                ? "Не удалось открыть подтверждение Voboost или проверить его результат. Нажмите"
                        + " «Удалить Voboost», чтобы повторить попытку."
                : "The Voboost confirmation could not be opened or its result could not be"
                        + " verified. Select Uninstall Voboost to retry.";
    }

    /** Confirm (removal) label of the OEM dialog. */
    public static String confirmLabel(String language) {
        if (isChinese(language)) return "卸载";
        return isRussian(language) ? "Удалить" : "Remove";
    }

    /** Cancel label of the OEM dialog. */
    public static String cancelLabel(String language) {
        if (isChinese(language)) return "取消";
        return isRussian(language) ? "Отмена" : "Cancel";
    }

    private static boolean isChinese(String language) {
        return "zh".equals(language) || "zh-CN".equals(language);
    }

    private static boolean isRussian(String language) {
        return language != null && language.startsWith("ru");
    }
}
