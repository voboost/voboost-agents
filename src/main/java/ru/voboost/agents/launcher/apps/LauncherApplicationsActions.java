package ru.voboost.agents.launcher.apps;

import java.util.List;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.net.Uri;

/** Uses the host Settings authority and native Android package-management UI. */
final class LauncherApplicationsActions {
    private LauncherApplicationsActions() {}

    static String resolvePackage(Context context, String identity) {
        LauncherAppsIdentity.validate(identity);
        int user = android.os.Process.myUid() / 100000;
        List<ApplicationInfo> applications =
                context.getPackageManager().getInstalledApplications(0);
        String result = null;
        for (ApplicationInfo application : applications) {
            if ((application.flags
                                    & (ApplicationInfo.FLAG_SYSTEM
                                            | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
                            != 0
                    || application.uid / 100000 != user
                    || application.packageName.equals(context.getPackageName())) continue;
            if (!LauncherAppsIdentity.user(user, application.packageName).equals(identity))
                continue;
            if (result != null) throw new IllegalStateException("application-identity-ambiguous");
            result = application.packageName;
        }
        if (result == null)
            throw new IllegalStateException("application-action-target-unavailable");
        return result;
    }

    static void stop(Context context, String identity) throws Exception {
        String name = resolvePackage(context, identity);
        Object manager = context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) throw new IllegalStateException("application-manager-unavailable");
        manager.getClass().getMethod("forceStopPackage", String.class).invoke(manager, name);
    }

    static void requestUninstall(Context context, String identity) {
        String name = resolvePackage(context, identity);
        context.startActivity(
                new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", name, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
