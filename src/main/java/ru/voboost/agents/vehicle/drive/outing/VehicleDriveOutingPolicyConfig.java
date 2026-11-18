package ru.voboost.agents.vehicle.drive.outing;

import java.util.Iterator;

import org.json.JSONObject;

import ru.voboost.agents.*;

/** Closed two-axis Outing policy config. Any malformed slice resolves to OEM behavior. */
public final class VehicleDriveOutingPolicyConfig {
    public static final String EXIT_TARGET_COMFORT = "comfort";
    public static final String EXIT_TARGET_PREVIOUS = "previous";
    public static final String ABOVE_SPEED_EXIT = "exit";
    public static final String ABOVE_SPEED_KEEP = "keep";
    public static final String LANGUAGE_EN = "en";
    public static final String LANGUAGE_RU = "ru";
    public static final String LANGUAGE_ZH = "zh";

    public final String exitTarget;
    public final String aboveSpeed;
    public final String voboostLanguage;

    private VehicleDriveOutingPolicyConfig(
            String exitTarget, String aboveSpeed, String voboostLanguage) {
        this.exitTarget = exitTarget;
        this.aboveSpeed = aboveSpeed;
        this.voboostLanguage = voboostLanguage;
    }

    public static VehicleDriveOutingPolicyConfig parse(String raw) {
        try {
            JSONObject value = new JSONObject(raw == null ? "{}" : raw);
            if (!hasOnlyKnownKeys(value)) return original();
            String target = value.optString("exit-target", EXIT_TARGET_COMFORT);
            String speed = value.optString("above-speed", ABOVE_SPEED_EXIT);
            String language = value.optString("voboost-language", LANGUAGE_EN);
            if (!isExitTarget(target) || !isAboveSpeed(speed) || !isLanguage(language)) {
                return original();
            }
            return new VehicleDriveOutingPolicyConfig(target, speed, language);
        } catch (Throwable ignored) {
            return original();
        }
    }

    public static VehicleDriveOutingPolicyConfig original() {
        return new VehicleDriveOutingPolicyConfig(
                EXIT_TARGET_COMFORT, ABOVE_SPEED_EXIT, LANGUAGE_EN);
    }

    /** Copy with a new exit target; invalid values keep the current one. */
    public VehicleDriveOutingPolicyConfig withExitTarget(String value) {
        return isExitTarget(value)
                ? new VehicleDriveOutingPolicyConfig(value, aboveSpeed, voboostLanguage)
                : this;
    }

    /** Copy with a new above-speed behavior; invalid values keep the current one. */
    public VehicleDriveOutingPolicyConfig withAboveSpeed(String value) {
        return isAboveSpeed(value)
                ? new VehicleDriveOutingPolicyConfig(exitTarget, value, voboostLanguage)
                : this;
    }

    public boolean restoresPrevious() {
        return EXIT_TARGET_PREVIOUS.equals(exitTarget);
    }

    public boolean keepsOuting() {
        return ABOVE_SPEED_KEEP.equals(aboveSpeed);
    }

    private static boolean hasOnlyKnownKeys(JSONObject value) {
        Iterator<String> keys = value.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!"exit-target".equals(key)
                    && !"above-speed".equals(key)
                    && !"voboost-language".equals(key)) return false;
        }
        return true;
    }

    private static boolean isExitTarget(String value) {
        return EXIT_TARGET_COMFORT.equals(value) || EXIT_TARGET_PREVIOUS.equals(value);
    }

    private static boolean isAboveSpeed(String value) {
        return ABOVE_SPEED_EXIT.equals(value) || ABOVE_SPEED_KEEP.equals(value);
    }

    private static boolean isLanguage(String value) {
        return LANGUAGE_EN.equals(value) || LANGUAGE_RU.equals(value) || LANGUAGE_ZH.equals(value);
    }
}
