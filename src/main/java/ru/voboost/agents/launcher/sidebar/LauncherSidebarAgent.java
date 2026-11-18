package ru.voboost.agents.launcher.sidebar;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.content.Intent;

import ru.voboost.agents.*;
import ru.voboost.agents.launcher.apps.LauncherAppsHookTransaction;

/** OEM dock extension. Process restart restores visual state and queued OEM requests. */
public final class LauncherSidebarAgent implements Agent {
    private AgentContext context;
    private LauncherAppsHookTransaction hooks;
    private volatile boolean running;
    private volatile long epoch;
    private volatile Object model;
    private Method main, second, top, lift;
    private Field mainMoving, secondMoving, screenId, mainBar, secondBar;

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.RESTART_PROCESS;
    }

    @Override
    public synchronized void start(AgentContext context) throws Throwable {
        if (running) return;
        if (hooks != null) throw new IllegalStateException("sidebar-cleanup-pending");
        final int sdk = android.os.Build.VERSION.SDK_INT;
        if (sdk != 28 && sdk != 30) throw new IllegalStateException("sidebar-platform-unsupported");
        final long token = ++epoch;
        this.context = context;
        Class<?> owner = context.reflect().use("com.qinggan.app.launcher.LauncherModel");
        main =
                method(
                        owner,
                        "updateMainNavigationBar",
                        void.class,
                        String.class,
                        String.class,
                        boolean.class);
        second =
                method(
                        owner,
                        "updateSecondNavigationBar",
                        void.class,
                        String.class,
                        String.class,
                        boolean.class);
        Method receive = method(owner, "onReceive", void.class, Context.class, Intent.class);
        Method screenLift = method(owner, "doScreenLift", void.class, int.class);
        mainMoving = field(owner, "mMainScreenMoving", boolean.class);
        secondMoving = field(owner, "mSecondScreenMoving", boolean.class);
        // Bind the actual model-owned bar, rather than whichever unrelated bar class is loadable.
        mainBar = owner.getDeclaredField("mMainScreenNavigationBar");
        secondBar = owner.getDeclaredField("mSecondScreenNavigationBar");
        mainBar.setAccessible(true);
        secondBar.setAccessible(true);
        Class<?> declaredBar = mainBar.getType();
        if (secondBar.getType() != declaredBar)
            throw new IllegalStateException("sidebar-bar-owners-disagree");
        String appUtilsOwner = appUtilsOwner(declaredBar.getName());
        Class<?> bar =
                "com.qinggan.launcher.navigation.INavigationBarController"
                                .equals(declaredBar.getName())
                        ? context.reflect()
                                .use("com.qinggan.launcher.navigation.NavigationBarController")
                        : declaredBar;
        if (bar == null || !declaredBar.isAssignableFrom(bar))
            throw new IllegalStateException("sidebar-concrete-bar-contract");
        // A11 schedules update* onto its worker and executes/recurses inside handleUpdate*.
        // Hook that exact execution seam; show/reconcile still enters the OEM update* dispatcher.
        Method dispatchMain = executionMethod(owner, sdk, false);
        Method dispatchSecond = executionMethod(owner, sdk, true);
        Method dismiss = method(bar, "dismiss", void.class);
        screenId = field(bar, "mScreenId", int.class);
        top =
                method(
                        context.reflect().use(appUtilsOwner),
                        "getTopAppInfo",
                        String.class,
                        Context.class,
                        int.class,
                        int.class);
        lift =
                method(
                        context.reflect().use("com.qinggan.utils.ScreenLiftUtils"),
                        "getScreenLiftState",
                        int.class);
        if (!java.lang.reflect.Modifier.isStatic(top.getModifiers())
                || !java.lang.reflect.Modifier.isStatic(lift.getModifiers()))
            throw new IllegalStateException("sidebar-static-contract-required");
        List<LauncherAppsHookTransaction.Request> requests = new ArrayList<>();
        HookMethod dispatch =
                new HookMethod() {
                    @Override
                    protected void before(HookParam param) {
                        if (!running || epoch != token) return;
                        model = param.thiz();
                        if (eligible(param.<String>arg(0))) param.args()[3] = Boolean.TRUE;
                        // Original owns live package/activity and A11 float-app rules,
                        // and parks requests while either screen moves.
                    }
                };
        requests.add(new LauncherAppsHookTransaction.Request(dispatchMain, dispatch));
        requests.add(new LauncherAppsHookTransaction.Request(dispatchSecond, dispatch));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        receive,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                if (!running || epoch != token || param.throwable() != null) return;
                                model = param.thiz();
                                Intent intent = param.arg(1);
                                if (intent != null
                                        && "android.intent.action.TOP_ACTIVITY_CHANGED"
                                                .equals(intent.getAction())) {
                                    reconcile(intent.getIntExtra("displayId", -1));
                                }
                            }
                        }));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        screenLift,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam param) {
                                if (!running || epoch != token || param.throwable() != null) return;
                                model = param.thiz();
                                reconcile(0);
                                reconcile(1);
                            }
                        }));
        requests.add(
                new LauncherAppsHookTransaction.Request(
                        dismiss,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                if (!running || epoch != token || model == null) return;
                                try {
                                    int display = screenId.getInt(param.thiz());
                                    if (display != 0 && display != 1) return;
                                    if ((display == 0 ? mainBar : secondBar).get(model)
                                            != param.thiz()) return;
                                    if (LauncherSidebarPolicy.suppressDismiss(
                                            eligible(topPackage(display)),
                                            mainMoving.getBoolean(model),
                                            secondMoving.getBoolean(model))) param.setResult(null);
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(
                                            failure
                                                            instanceof
                                                            java.lang.reflect
                                                                    .InvocationTargetException
                                                    ? ((java.lang.reflect.InvocationTargetException)
                                                                    failure)
                                                            .getCause()
                                                    : failure);
                                }
                            }
                        }));
        try {
            hooks =
                    LauncherAppsHookTransaction.install(
                            new LauncherAppsHookTransaction.Installer() {
                                @Override
                                public HookHandle install(
                                        java.lang.reflect.Member member, HookMethod callback) {
                                    return context.hooker().hook(member, callback);
                                }
                            },
                            requests);
            running = true;
            context.scheduler()
                    .runOnMainThread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    if (!running || epoch != token) return;
                                    try {
                                        Object app = context.androidContext();
                                        model = context.reflect().call(app, "getLauncherModel");
                                        if (model == null)
                                            model =
                                                    context.reflect()
                                                            .getField(app, "mLauncherModel");
                                        reconcile(0);
                                        reconcile(1);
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
                                    }
                                }
                            });
        } catch (LauncherAppsHookTransaction.InstallCleanupPending pending) {
            hooks = pending.transaction();
            throw pending;
        } catch (Throwable failure) {
            running = false;
            if (hooks != null) {
                try {
                    hooks.close();
                    hooks = null;
                } catch (Throwable cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    private boolean eligible(String pkg) {
        try {
            Integer state = (Integer) lift.invoke(null);
            return LauncherSidebarPolicy.forceShow(
                    LauncherPackageAdmission.allows(context.androidContext(), pkg), state);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(
                    failure instanceof java.lang.reflect.InvocationTargetException
                            ? ((java.lang.reflect.InvocationTargetException) failure).getCause()
                            : failure);
            return false;
        }
    }

    private String topPackage(int display) throws Exception {
        return LauncherSidebarPolicy.packageOf(
                (String) top.invoke(null, context.androidContext(), display, 4));
    }

    private void reconcile(int display) {
        if (!running || model == null || (display != 0 && display != 1)) return;
        try {
            String component = (String) top.invoke(null, context.androidContext(), display, 4);
            String pkg = LauncherSidebarPolicy.packageOf(component);
            if (eligible(pkg))
                (display == 0 ? main : second)
                        .invoke(model, pkg, component.substring(component.indexOf('/') + 1), true);
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(
                    failure instanceof java.lang.reflect.InvocationTargetException
                            ? ((java.lang.reflect.InvocationTargetException) failure).getCause()
                            : failure);
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        epoch++;
        if (hooks != null) {
            hooks.close();
            hooks = null;
        }
        model = null;
    }

    static Method executionMethod(Class<?> owner, int sdk, boolean second) throws Exception {
        if (sdk != 28 && sdk != 30) throw new IllegalStateException("sidebar-platform-unsupported");
        return method(
                owner,
                (sdk == 30 ? "handleUpdate" : "update")
                        + (second ? "Second" : "Main")
                        + "NavigationBar",
                void.class,
                String.class,
                String.class,
                boolean.class);
    }

    static String appUtilsOwner(String barOwner) {
        if ("com.qinggan.mainlauncher.navigation.NavigationBar".equals(barOwner)
                || "com.qinggan.launcher.navigation.INavigationBarController".equals(barOwner))
            return "com.qinggan.launcher.base.utils.AppUtils";
        if ("com.qinggan.app.launcher.navigation.NavigationBar".equals(barOwner))
            return "com.qinggan.app.launcher.utils.AppUtils";
        throw new IllegalStateException("sidebar-bar-contract-unsupported");
    }

    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws Exception {
        if (owner == null) throw new IllegalStateException("sidebar-owner-unavailable");
        Method method = owner.getDeclaredMethod(name, args);
        if (method.getReturnType() != result)
            throw new IllegalStateException("sidebar-method-contract");
        method.setAccessible(true);
        return method;
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type) throw new IllegalStateException("sidebar-field-contract");
        field.setAccessible(true);
        return field;
    }
}
