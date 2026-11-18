package ru.voboost.agents.launcher.apps;

import java.util.Objects;

import ru.voboost.agents.*;

/** Account-scoped OEM preference order bucket. */
public final class LauncherAppsBucketKey {
    private final String accountId;
    private final String preferenceKey;
    private final int screenId;

    public LauncherAppsBucketKey(String accountId, String preferenceKey, int screenId) {
        this.accountId = LauncherAppsAccountScope.requireResolvedAccountId(accountId);
        if (preferenceKey == null || preferenceKey.isEmpty()) {
            throw new IllegalArgumentException("preference-key-required");
        }
        if (screenId < 0) throw new IllegalArgumentException("invalid-screen-id");
        this.preferenceKey = preferenceKey;
        this.screenId = screenId;
    }

    public String accountId() {
        return accountId;
    }

    public String preferenceKey() {
        return preferenceKey;
    }

    public int screenId() {
        return screenId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof LauncherAppsBucketKey)) return false;
        LauncherAppsBucketKey that = (LauncherAppsBucketKey) other;
        return screenId == that.screenId
                && accountId.equals(that.accountId)
                && preferenceKey.equals(that.preferenceKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(accountId, preferenceKey, screenId);
    }
}
