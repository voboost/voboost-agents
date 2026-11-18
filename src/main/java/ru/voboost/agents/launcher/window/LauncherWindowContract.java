package ru.voboost.agents.launcher.window;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import android.content.res.Configuration;

/** Exact retained Free framework ABIs; an unknown SDK never guesses a compatible overload. */
final class LauncherWindowContract {
    final int sdk;
    final String name;
    final String activityRecord;
    final String processRecord;
    final String serviceField;
    final String overrideMethod;
    final String applyMethod;
    final int infoArgument;
    private final String[] constructorTypes;

    private LauncherWindowContract(int sdk) {
        this.sdk = sdk;
        boolean modern = sdk == 30;
        name = modern ? "android11-activity-record" : "android9-activity-record";
        String prefix = modern ? "com.android.server.wm." : "com.android.server.am.";
        activityRecord = prefix + "ActivityRecord";
        processRecord = prefix + (modern ? "WindowProcessController" : "ProcessRecord");
        serviceField = modern ? "mAtmService" : "service";
        overrideMethod = modern ? "getRequestedOverrideConfiguration" : "getOverrideConfiguration";
        applyMethod =
                modern
                        ? "onRequestedOverrideConfigurationChanged"
                        : "onOverrideConfigurationChanged";
        infoArgument = modern ? 8 : 7;
        String[] a9 = {
            prefix + "ActivityManagerService",
            prefix + "ProcessRecord",
            "int",
            "int",
            "java.lang.String",
            "android.content.Intent",
            "java.lang.String",
            "android.content.pm.ActivityInfo",
            "android.content.res.Configuration",
            activityRecord,
            "java.lang.String",
            "int",
            "boolean",
            "boolean",
            prefix + "ActivityStackSupervisor",
            "android.app.ActivityOptions",
            activityRecord
        };
        String[] a11 = {
            prefix + "ActivityTaskManagerService",
            prefix + "WindowProcessController",
            "int",
            "int",
            "java.lang.String",
            "java.lang.String",
            "android.content.Intent",
            "java.lang.String",
            "android.content.pm.ActivityInfo",
            "android.content.res.Configuration",
            activityRecord,
            "java.lang.String",
            "int",
            "boolean",
            "boolean",
            prefix + "ActivityStackSupervisor",
            "android.app.ActivityOptions",
            activityRecord
        };
        constructorTypes = modern ? a11 : a9;
    }

    static LauncherWindowContract forSdk(int sdk) {
        if (sdk != 28 && sdk != 30) {
            throw new IllegalArgumentException("launcher-window-android-version-unsupported");
        }
        return new LauncherWindowContract(sdk);
    }

    Method resolveUpdate(Class<?> owner) throws NoSuchMethodException {
        Method result =
                sdk == 30
                        ? owner.getDeclaredMethod("onConfigurationChanged", Configuration.class)
                        : owner.getDeclaredMethod("updateOverrideConfiguration");
        if (result.getReturnType() != void.class) {
            throw new NoSuchMethodException("launcher-window-update-return-type");
        }
        result.setAccessible(true);
        return result;
    }

    Method resolveAttach(Class<?> owner, Class<?> process) throws NoSuchMethodException {
        Method result = owner.getDeclaredMethod("setProcess", process);
        if (result.getReturnType() != void.class
                || java.lang.reflect.Modifier.isStatic(result.getModifiers()))
            throw new NoSuchMethodException("launcher-window-attach-shape");
        result.setAccessible(true);
        return result;
    }

    boolean matchesConstructor(String[] actual) {
        return java.util.Arrays.equals(constructorTypes, actual);
    }

    Constructor<?> resolveConstructor(Class<?> owner) throws NoSuchMethodException {
        Constructor<?> match = null;
        for (Constructor<?> candidate : owner.getDeclaredConstructors()) {
            Class<?>[] types = candidate.getParameterTypes();
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = types[i].getName();
            if (matchesConstructor(names)) {
                if (match != null)
                    throw new NoSuchMethodException("launcher-window-ambiguous-constructor");
                match = candidate;
            }
        }
        if (match == null)
            throw new NoSuchMethodException("launcher-window-activity-constructor-unavailable");
        match.setAccessible(true);
        return match;
    }
}
