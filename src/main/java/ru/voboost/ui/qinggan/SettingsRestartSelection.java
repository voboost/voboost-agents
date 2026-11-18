package ru.voboost.ui.qinggan;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

import ru.voboost.agents.AgentExecutor;

/** Advisory UI state only: never changes startup mode or privileged configuration. */
final class SettingsRestartSelection {
    static final String KEY = AgentExecutor.restartStateKey("ui-qinggan");
    private static final long MAX_AGE_MS = 30000;

    private SettingsRestartSelection() {}

    static Bundle capture(
            Context context, ComponentName target, String tag, String mode, String generation) {
        if (context == null
                || target == null
                || !context.getPackageName().equals(target.getPackageName())
                || tag == null
                || tag.isEmpty()
                || tag.length() > 128
                || !"interface".equals(mode)
                || !validGeneration(generation)
                || Process.myPid() <= 0) return null;
        int boot = bootCount(context);
        if (boot < 0) return null;
        Bundle state = new Bundle();
        state.putInt("schema", 1);
        state.putInt("boot", boot);
        state.putInt("pid", Process.myPid());
        state.putLong("elapsed", SystemClock.elapsedRealtime());
        state.putString("generation", generation);
        state.putString("tab", tag);
        state.putString("component", target.flattenToString());
        return state;
    }

    static String take(
            Context context,
            Intent intent,
            ComponentName target,
            String mode,
            String generation,
            Set<String> published) {
        if (context == null || intent == null) return null;
        try {
            if (!intent.hasExtra(KEY)) return null;
            Bundle state = intent.getBundleExtra(KEY);
            intent.removeExtra(KEY);
            if (!"interface".equals(mode)
                    || !validGeneration(generation)
                    || target == null
                    || !target.equals(intent.getComponent())
                    || !context.getPackageName().equals(target.getPackageName())
                    || state == null
                    || !state.keySet()
                            .equals(
                                    new HashSet<String>(
                                            Arrays.asList(
                                                    "schema",
                                                    "boot",
                                                    "pid",
                                                    "elapsed",
                                                    "generation",
                                                    "tab",
                                                    "component")))
                    || !(state.get("schema") instanceof Integer)
                    || state.getInt("schema") != 1
                    || !(state.get("boot") instanceof Integer)
                    || state.getInt("boot") < 0
                    || state.getInt("boot") != bootCount(context)
                    || !(state.get("pid") instanceof Integer)
                    || state.getInt("pid") <= 0
                    || state.getInt("pid") == Process.myPid()
                    || !(state.get("elapsed") instanceof Long)
                    || !(state.get("generation") instanceof String)
                    || !generation.equals(state.getString("generation"))
                    || !(state.get("component") instanceof String)
                    || !target.flattenToString().equals(state.getString("component"))
                    || !(state.get("tab") instanceof String)) return null;
            long age = SystemClock.elapsedRealtime() - state.getLong("elapsed");
            String tag = state.getString("tab");
            return age >= 0
                            && age <= MAX_AGE_MS
                            && tag != null
                            && !tag.isEmpty()
                            && tag.length() <= 128
                            && published.contains(tag)
                    ? tag
                    : null;
        } catch (RuntimeException malformed) {
            try {
                intent.removeExtra(KEY);
            } catch (RuntimeException unreadable) {
                /* No state applied. */
            }
            return null;
        }
    }

    private static boolean validGeneration(String value) {
        return value != null && value.matches("[0-9a-f]{64}");
    }

    private static int bootCount(Context context) {
        try {
            return Settings.Global.getInt(
                    context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException unavailable) {
            return -1;
        }
    }
}
