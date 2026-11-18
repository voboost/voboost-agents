package ru.voboost.agents.launcher.sidebar;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import ru.voboost.agents.AgentContractFailures;

/** Live package admission: removal, disabled apps and unknown packages fail closed. */
public final class LauncherPackageAdmission {
    private LauncherPackageAdmission() {}

    public static boolean allows(Context context, String packageName) {
        if (context == null || packageName == null || packageName.isEmpty()) return false;
        try {
            ApplicationInfo app = context.getPackageManager().getApplicationInfo(packageName, 0);
            return app != null
                    && app.enabled
                    && thirdParty(app.flags)
                    && context.getPackageManager().getLaunchIntentForPackage(packageName) != null;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            return false;
        }
    }

    public static boolean thirdParty(int flags) {
        return (flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
                == 0;
    }
}
