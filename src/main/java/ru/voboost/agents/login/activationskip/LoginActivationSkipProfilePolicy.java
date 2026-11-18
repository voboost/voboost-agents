package ru.voboost.agents.login.activationskip;

import org.json.JSONObject;

import ru.voboost.agents.*;

/** Login host and parameter-free config policy. */
public final class LoginActivationSkipProfilePolicy {
    public static final String PROFILE_ID = "activation-capability";
    public static final String TARGET_PROCESS = "com.qinggan.app.login";

    private LoginActivationSkipProfilePolicy() {}

    public static boolean isSupportedProcess(String process) {
        return TARGET_PROCESS.equals(process);
    }

    public static boolean isExactEmptyConfig(String rawConfig) {
        if (rawConfig == null) return false;
        try {
            JSONObject parsed = new JSONObject(rawConfig);
            return parsed.length() == 0;
        } catch (Throwable failure) {
            return false;
        }
    }
}
