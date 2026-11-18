package ru.voboost.agents.settings.engineeringmenu;

/** Process boundary for the capability-detected Settings validation seam. */
public final class SettingsEngineeringMenuProfilePolicy {
    public static final String TARGET_PROCESS = "com.qinggan.app.setting";

    public static final class Profile {
        public final String id;

        private Profile(String id) {
            this.id = id;
        }
    }

    private static final Profile DETECTED = new Profile("validation-view-capability");

    private SettingsEngineeringMenuProfilePolicy() {}

    public static Profile matchProcess(String process) {
        return TARGET_PROCESS.equals(process) ? DETECTED : null;
    }
}
