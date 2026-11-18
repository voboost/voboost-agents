package ru.voboost.agents.launcher.apps;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Opaque stable keys, scoped independently from labels and display positions. */
public final class LauncherAppsIdentity {
    private LauncherAppsIdentity() {}

    public static String user(int userId, String packageName) {
        if (userId < 0
                || packageName == null
                || !packageName.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")) {
            throw new IllegalArgumentException("invalid-launcher-identity");
        }
        return digest("i.", Integer.toString(userId), packageName);
    }

    public static String original(int userId, String account, String contract, String nativeToken) {
        if (userId < 0) throw new IllegalArgumentException("invalid-launcher-identity");
        LauncherAppsOrder.of(java.util.Collections.singletonList(nativeToken));
        return digest("o.", Integer.toString(userId), account, contract, nativeToken);
    }

    public static void validate(String identity) {
        if (identity == null || !identity.matches("[io]\\.[0-9a-f]{64}")) {
            throw new IllegalArgumentException("invalid-launcher-identity");
        }
    }

    private static String digest(String prefix, String... fields) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                if (field == null || field.isEmpty())
                    throw new IllegalArgumentException("invalid-launcher-identity");
                byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
                digest.update((byte) (bytes.length >>> 24));
                digest.update((byte) (bytes.length >>> 16));
                digest.update((byte) (bytes.length >>> 8));
                digest.update((byte) bytes.length);
                digest.update(bytes);
            }
            StringBuilder result = new StringBuilder(prefix);
            for (byte value : digest.digest()) {
                result.append(Character.forDigit((value >>> 4) & 15, 16));
                result.append(Character.forDigit(value & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("sha256-unavailable", failure);
        }
    }
}
