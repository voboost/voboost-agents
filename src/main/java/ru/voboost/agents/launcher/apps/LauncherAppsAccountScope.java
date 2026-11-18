package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;

/** Exact OEM account identity plus the strongly captured preferences handle. */
public final class LauncherAppsAccountScope {
    private final String accountId;
    private final Object preferencesHandle;

    public LauncherAppsAccountScope(String accountId, Object preferencesHandle) {
        if (accountId == null || accountId.isEmpty()) {
            throw new IllegalArgumentException("account-id-required");
        }
        if (preferencesHandle == null) {
            throw new IllegalArgumentException("preferences-handle-required");
        }
        this.accountId = accountId;
        this.preferencesHandle = preferencesHandle;
    }

    public static String normalizeSetupAccountId(String accountId) {
        return accountId == null ? "guest" : requireResolvedAccountId(accountId);
    }

    public static String requireResolvedAccountId(String accountId) {
        if (accountId == null || accountId.isEmpty()) {
            throw new IllegalArgumentException("account-id-unresolved");
        }
        return accountId;
    }

    public String accountId() {
        return accountId;
    }

    public Object preferencesHandle() {
        return preferencesHandle;
    }

    public boolean sameCapturedScope(LauncherAppsAccountScope other) {
        return other != null
                && accountId.equals(other.accountId)
                && preferencesHandle == other.preferencesHandle;
    }
}
