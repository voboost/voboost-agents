package ru.voboost.agents.settings;

import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;

/** User-facing failures of the configuration channel, not agent lifecycle diagnoses. */
final class SettingsMutationFailure {
    enum Reason {
        BUSY,
        TRANSPORT_UNAVAILABLE,
        CONFIRMATION_TIMEOUT,
        SNAPSHOT_REJECTED
    }

    private SettingsMutationFailure() {}

    static String message(String language, String key, Reason reason) {
        int slash = key.indexOf('/');
        String type = slash < 0 ? "" : key.substring(0, slash);
        String payload = slash < 0 ? key : key.substring(slash + 1);
        int colon = payload.indexOf(':');
        String field = colon < 0 ? payload : payload.substring(0, colon);
        String value = colon < 0 ? "" : payload.substring(colon + 1);
        int option = field.indexOf('/');
        String id = option < 0 ? field : field.substring(0, option);
        boolean ru = language != null && language.startsWith("ru");
        boolean zh = language != null && language.startsWith("zh");
        String name;
        if ("group".equals(type) && field.startsWith("groups/")) {
            name = SettingsMenuPolicy.groupTitle(field.substring("groups/".length()), language);
        } else if (SettingsMenuPolicy.STARTUP_FIELD.equals(field)) {
            name = zh ? "启动方式" : ru ? "Режим запуска" : "Startup mode";
        } else {
            AgentProfile profile = AgentProfileState.latest();
            AgentProfile.Entry entry = profile == null ? null : profile.entry(id);
            name = entry == null ? null : entry.title(language);
            if (name == null || name.trim().isEmpty()) name = id;
        }
        String action =
                "group".equals(type) || ("checkbox".equals(type) && option < 0)
                        ? "true".equals(value)
                                ? zh ? "启用" : ru ? "включение" : "enable"
                                : zh ? "停用" : ru ? "выключение" : "disable"
                        : zh ? "保存设置" : ru ? "сохранение настройки" : "save setting";
        return name + ": " + action + " — " + explanation(ru, zh, reason);
    }

    private static String explanation(boolean ru, boolean zh, Reason reason) {
        switch (reason) {
            case BUSY:
                return zh
                        ? "待处理更改过多，请稍后重试。"
                        : ru
                                ? "слишком много незавершённых изменений. Повторите позже."
                                : "too many changes are pending. Try again shortly.";
            case TRANSPORT_UNAVAILABLE:
                return zh
                        ? "无法将请求发送到服务。请重试。"
                        : ru
                                ? "не удалось передать запрос службе. Повторите попытку."
                                : "the request could not be sent to the service. Try again.";
            case CONFIRMATION_TIMEOUT:
                return zh
                        ? "服务在10秒内未确认保存。设置可能已保存，请检查其状态。"
                        : ru
                                ? "служба не подтвердила сохранение за 10 секунд. Настройка могла"
                                        + " сохраниться; проверьте её состояние."
                                : "the service did not confirm saving within 10 seconds. The"
                                        + " setting may have been saved; check its state.";
            case SNAPSHOT_REJECTED:
                return zh
                        ? "已收到确认，但当前界面无法应用其结果。请重新打开此页面。"
                        : ru
                                ? "подтверждение получено, но текущий интерфейс не смог применить"
                                        + " его результат. Откройте страницу заново."
                                : "confirmation arrived, but this interface could not apply its"
                                        + " result. Reopen this page.";
            default:
                throw new IllegalArgumentException("unknown mutation failure");
        }
    }
}
