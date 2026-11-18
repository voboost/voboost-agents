package ru.voboost.agents.launcher.gesture;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;

import ru.voboost.agents.*;
import ru.voboost.agents.launcher.sidebar.LauncherPackageAdmission;

/** Extends live OEM allowlist admission; gesture, focus and movement remain untouched. */
public final class LauncherTransferAgent implements Agent {
    private HookHandle hook;
    private volatile boolean running;
    private volatile long epoch;

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    @Override
    public synchronized void start(final AgentContext context) throws Throwable {
        if (running) return;
        if (hook != null) throw new IllegalStateException("transfer-cleanup-pending");
        if (android.os.Build.VERSION.SDK_INT != 28 && android.os.Build.VERSION.SDK_INT != 30)
            throw new IllegalStateException("transfer-platform-unsupported");
        Class<?> owner =
                context.reflect().use("com.qinggan.systemservice.multidisplay.MultiDisplayImpl");
        if (owner == null) throw new IllegalStateException("transfer-owner-unavailable");
        Method check = owner.getDeclaredMethod("isWhiteListApp", String.class);
        if (check.getReturnType() != boolean.class)
            throw new IllegalStateException("transfer-method-contract");
        check.setAccessible(true);
        final Field list = owner.getDeclaredField("mWhiteListApps");
        if (list.getType() != ArrayList.class)
            throw new IllegalStateException("transfer-list-contract");
        list.setAccessible(true);
        final Method property =
                context.reflect()
                        .use("android.os.SystemProperties")
                        .getDeclaredMethod("get", String.class);
        final Class<?> stateClass = context.reflect().use("com.qinggan.vehicle.VehicleOnlineState");
        final Object threeScreenState = stateClass.getField("THREE_SCREEN").get(null);
        final Method hardware =
                context.reflect()
                        .use("com.qinggan.vehicle.VehicleConfigHelper")
                        .getDeclaredMethod("readOnlineConfigItem", stateClass);
        if (property.getReturnType() != String.class
                || hardware.getReturnType() != int.class
                || !java.lang.reflect.Modifier.isStatic(property.getModifiers())
                || !java.lang.reflect.Modifier.isStatic(hardware.getModifiers()))
            throw new IllegalStateException("transfer-hardware-contract");
        property.setAccessible(true);
        hardware.setAccessible(true);
        final long token = ++epoch;
        try {
            hook =
                    context.hooker()
                            .hook(
                                    check,
                                    new HookMethod() {
                                        @Override
                                        protected void after(HookParam param) {
                                            // Never erase OEM exceptions or reinterpret an OEM
                                            // allow result.
                                            if (!running
                                                    || epoch != token
                                                    || param.throwable() != null
                                                    || !Boolean.FALSE.equals(param.result()))
                                                return;
                                            try {
                                                String pkg = param.arg(0);
                                                String product =
                                                        (String)
                                                                property.invoke(
                                                                        null, "ro.product.name");
                                                Integer threeScreen =
                                                        "f0505h".equals(product)
                                                                ? (Integer)
                                                                        hardware.invoke(
                                                                                null,
                                                                                threeScreenState)
                                                                : null;
                                                final ArrayList<?> liveList =
                                                        (ArrayList<?>) list.get(param.thiz());
                                                if (LauncherTransferPolicy.extend(
                                                        android.os.Build.VERSION.SDK_INT,
                                                        product,
                                                        threeScreen,
                                                        liveList == null
                                                                ? null
                                                                : new ArrayList<Object>(liveList),
                                                        pkg,
                                                        LauncherPackageAdmission.allows(
                                                                context.androidContext(), pkg),
                                                        new LauncherTransferPolicy.OemCheck() {
                                                            @Override
                                                            public boolean admits(String member)
                                                                    throws Throwable {
                                                                Object[] originalArgs =
                                                                        param.args().clone();
                                                                originalArgs[1] = member;
                                                                return Boolean.TRUE.equals(
                                                                        param.invokeOriginal(
                                                                                originalArgs));
                                                            }
                                                        })) {
                                                    synchronized (LauncherTransferAgent.this) {
                                                        if (running
                                                                && epoch == token
                                                                && list.get(param.thiz())
                                                                        == liveList)
                                                            param.setResult(true);
                                                    }
                                                }
                                            } catch (Throwable failure) {
                                                AgentContractFailures.rethrowIfFatal(
                                                        failure
                                                                        instanceof
                                                                        java.lang.reflect
                                                                                .InvocationTargetException
                                                                ? ((java.lang.reflect
                                                                                        .InvocationTargetException)
                                                                                failure)
                                                                        .getCause()
                                                                : failure);
                                                // Any unavailable live gate leaves the OEM verdict
                                                // intact.
                                            }
                                        }
                                    });
            if (hook == null || !hook.installed())
                throw new IllegalStateException("transfer-hook-not-installed");
            running = true;
        } catch (Throwable failure) {
            running = false;
            if (hook != null) {
                try {
                    closeHook();
                } catch (Throwable cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        epoch++;
        closeHook();
    }

    private void closeHook() {
        if (hook == null) return;
        hook.unhook();
        if (hook.installed()) throw new IllegalStateException("transfer-hook-cleanup-pending");
        hook = null;
    }
}
