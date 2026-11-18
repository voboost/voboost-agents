package ru.voboost.agents.i18n.ru;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;

/** Reads installed bytes and real target Resources; it never installs or enables an overlay. */
public final class RussianResourceProbe {
    private RussianResourceProbe() {}

    /** Must run on the agent worker, not on the Settings UI thread. */
    public static void verify(Context target, RussianResourceAdmission admission) throws Exception {
        if (target == null
                || admission == null
                || Build.VERSION.SDK_INT != 28
                || !admission.targetPackage.equals(target.getPackageName()))
            throw new IllegalArgumentException("i18n-resource-probe-owner-mismatch");
        if (!admission.targetApkSha256.equals(digest(target.getApplicationInfo().sourceDir)))
            throw new IllegalStateException("i18n-resource-probe-target-changed");
        ApplicationInfo overlay =
                target.getPackageManager().getApplicationInfo(admission.overlayPackage, 0);
        if (!admission.overlaySha256.equals(digest(overlay.sourceDir)))
            throw new IllegalStateException("i18n-resource-probe-overlay-changed");
        Configuration configuration = new Configuration(target.getResources().getConfiguration());
        configuration.setLocales(new LocaleList(new Locale("ru", "RU"), Locale.ENGLISH));
        Resources resources = target.createConfigurationContext(configuration).getResources();
        for (Map.Entry<String, String> item : admission.readback.entrySet()) {
            int id = resources.getIdentifier(item.getKey(), "string", admission.targetPackage);
            if (id == 0 || !item.getValue().equals(resources.getString(id)))
                throw new IllegalStateException("i18n-resource-probe-readback-mismatch");
        }
        // Detect package replacement during lookup, not just before it.
        if (!admission.targetApkSha256.equals(digest(target.getApplicationInfo().sourceDir))
                || !admission.overlaySha256.equals(digest(overlay.sourceDir)))
            throw new IllegalStateException("i18n-resource-probe-generation-changed");
    }

    private static String digest(String path) throws Exception {
        if (path == null) throw new IllegalArgumentException("i18n-resource-path-required");
        File file = new File(path);
        long size = file.length();
        long modified = file.lastModified();
        if (!file.isFile() || size <= 0 || size > 512L * 1024 * 1024)
            throw new IllegalStateException("i18n-resource-file-invalid");
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long read = 0;
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[16384];
            for (int count; (count = input.read(buffer)) != -1; ) {
                read += count;
                if (read > size) throw new IllegalStateException("i18n-resource-file-grew");
                hash.update(buffer, 0, count);
            }
        }
        if (read != size || file.length() != size || file.lastModified() != modified)
            throw new IllegalStateException("i18n-resource-file-changed");
        StringBuilder result = new StringBuilder(64);
        for (byte value : hash.digest()) {
            result.append(Character.forDigit((value >>> 4) & 15, 16));
            result.append(Character.forDigit(value & 15, 16));
        }
        return result.toString();
    }
}
