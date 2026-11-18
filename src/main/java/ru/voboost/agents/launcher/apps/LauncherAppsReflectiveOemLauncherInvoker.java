package ru.voboost.agents.launcher.apps;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import ru.voboost.agents.*;

/** Calls the exact contract-resolved static OEM launch capability with a null receiver. */
public final class LauncherAppsReflectiveOemLauncherInvoker
        implements LauncherAppsClickHandler.LauncherInvoker {
    private final Method startApp;

    public LauncherAppsReflectiveOemLauncherInvoker(Method startApp) {
        if (startApp == null) throw new IllegalArgumentException("start-app-method-required");
        this.startApp = startApp;
        this.startApp.setAccessible(true);
    }

    @Override
    public void start(Object context, Object intent, int screenId) throws Throwable {
        try {
            startApp.invoke(null, context, intent, screenId);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }
}
