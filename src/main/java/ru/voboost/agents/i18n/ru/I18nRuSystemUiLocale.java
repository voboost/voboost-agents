package ru.voboost.agents.i18n.ru;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;

import android.app.Application;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.widget.TextClock;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Unregistered, process-local clock locale capability; no language controls or system mutation. */
final class I18nRuSystemUiLocale implements AutoCloseable {
    private static final String OWNER = "com.qinggan.systemui";
    private final Host host;
    private final Method override;
    private final Object fence = new Object();
    private volatile boolean closing;
    private boolean started;
    private boolean registered;
    private boolean ownsDefault;
    // Observed process default at first ownership; close restores it, not a fresh projection.
    private Locale beforeOwnership;
    private HookHandle hook;
    private final ComponentCallbacks observer =
            new ComponentCallbacks() {
                @Override
                public void onConfigurationChanged(Configuration value) {
                    reconcile();
                }

                @Override
                public void onLowMemory() {}
            };

    interface Host {
        String packageName();

        String processName();

        Locale configured();

        Locale current();

        void set(Locale value);

        HookHandle hook(Method method, HookMethod callback);

        void register(ComponentCallbacks callback);

        void unregister(ComponentCallbacks callback);

        void main(Runnable action);
    }

    static I18nRuSystemUiLocale prepare(final AgentContext context) throws Exception {
        final Context android = context.androidContext();
        return new I18nRuSystemUiLocale(
                new Host() {
                    @Override
                    public String packageName() {
                        return android.getPackageName();
                    }

                    @Override
                    public String processName() {
                        return Application.getProcessName();
                    }

                    @Override
                    public Locale configured() {
                        return android.getResources().getConfiguration().getLocales().get(0);
                    }

                    @Override
                    public Locale current() {
                        return Locale.getDefault();
                    }

                    @Override
                    public void set(Locale value) {
                        Locale.setDefault(value);
                    }

                    @Override
                    public HookHandle hook(Method method, HookMethod callback) {
                        return context.hooker().hook(method, callback);
                    }

                    @Override
                    public void register(ComponentCallbacks callback) {
                        android.registerComponentCallbacks(callback);
                    }

                    @Override
                    public void unregister(ComponentCallbacks callback) {
                        android.unregisterComponentCallbacks(callback);
                    }

                    @Override
                    public void main(Runnable action) {
                        context.scheduler().runOnMainThreadAndWait(action);
                    }
                },
                Class.forName(
                        "com.qinggan.systemui.statusbar.views.StatusBarTextColor",
                        false,
                        context.targetClassLoader()));
    }

    I18nRuSystemUiLocale(Host host, Class<?> clock) throws Exception {
        if (host == null || !OWNER.equals(host.packageName()) || !OWNER.equals(host.processName()))
            throw new IllegalStateException("i18n-systemui-owner-unsupported");
        this.host = host;
        override = probe(clock);
    }

    static Method probe(Class<?> clock) throws Exception {
        if (clock == null || clock.getSuperclass() != TextClock.class)
            throw new IllegalStateException("i18n-systemui-clock-unsupported");
        Method init = clock.getDeclaredMethod("init", Context.class);
        if (!instanceVoid(init) || !Modifier.isPrivate(init.getModifiers()))
            throw new IllegalStateException("i18n-systemui-init-unsupported");
        Method method;
        try {
            method = clock.getDeclaredMethod("updateLocal", Locale.class);
        } catch (NoSuchMethodException absent) {
            try {
                clock.getDeclaredMethod("onConfigurationChanged", Configuration.class);
            } catch (NoSuchMethodException noOverride) {
                return null;
            }
            throw new IllegalStateException("i18n-systemui-partial-override");
        }
        Method configuration =
                clock.getDeclaredMethod("onConfigurationChanged", Configuration.class);
        if (!instanceVoid(method)
                || !Modifier.isPrivate(method.getModifiers())
                || !instanceVoid(configuration)
                || !Modifier.isProtected(configuration.getModifiers()))
            throw new IllegalStateException("i18n-systemui-locale-shape-unsupported");
        return method;
    }

    private static boolean instanceVoid(Method method) {
        return !Modifier.isStatic(method.getModifiers()) && method.getReturnType() == Void.TYPE;
    }

    void start() {
        try {
            host.main(
                    new Runnable() {
                        @Override
                        public void run() {
                            synchronized (fence) {
                                if (closing || started)
                                    throw new IllegalStateException(
                                            "i18n-systemui-lifecycle-closed");
                                started = true;
                                if (override == null) return;
                                hook =
                                        host.hook(
                                                override,
                                                new HookMethod() {
                                                    @Override
                                                    protected void before(HookParam param) {
                                                        synchronized (fence) {
                                                            if (closing || !started) return;
                                                            Locale requested = param.arg(0);
                                                            if (requested == null
                                                                    || !"ru"
                                                                            .equals(
                                                                                    requested
                                                                                            .getLanguage()))
                                                                return;
                                                            Locale configured =
                                                                    requiredConfiguration();
                                                            if (!"ru"
                                                                    .equals(
                                                                            configured
                                                                                    .getLanguage()))
                                                                return;
                                                            // Suppression alone leaves an already
                                                            // corrupted English default unchanged.
                                                            write(configured);
                                                            param.setResult(null);
                                                        }
                                                    }
                                                });
                                if (hook == null || !hook.installed())
                                    throw new IllegalStateException(
                                            "i18n-systemui-hook-unavailable");
                                registered = true;
                                host.register(observer);
                                reconcileLocked();
                            }
                        }
                    });
        } catch (RuntimeException failure) {
            try {
                close();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private Locale requiredConfiguration() {
        Locale value = host.configured();
        if (value == null)
            throw new IllegalStateException("i18n-systemui-configuration-unavailable");
        return value;
    }

    private static Locale projection(Locale value) {
        String language = value.getLanguage();
        return "zh".equals(language) || "en".equals(language) ? value : Locale.ENGLISH;
    }

    private void write(Locale value) {
        // Snapshot the untouched default at first ownership; close restores it, not a projection.
        if (!ownsDefault) beforeOwnership = host.current();
        host.set(value);
        if (!value.equals(host.current()))
            throw new IllegalStateException("i18n-systemui-default-not-observed");
        ownsDefault = true;
    }

    private void reconcileLocked() {
        if (closing || !started || override == null) return;
        Locale value = requiredConfiguration();
        write("ru".equals(value.getLanguage()) ? value : projection(value));
    }

    private void reconcile() {
        if (closing) return;
        host.main(
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (fence) {
                            reconcileLocked();
                        }
                    }
                });
    }

    @Override
    public void close() {
        // Revoke before waiting for main/fence; delayed callbacks cannot regain authority.
        closing = true;
        host.main(
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (fence) {
                            RuntimeException failure = null;
                            if (ownsDefault) {
                                try {
                                    // Restore the observed pre-ownership default, never a
                                    // fresh projection of the current configuration.
                                    Locale restore = beforeOwnership;
                                    host.set(
                                            restore == null
                                                    ? projection(requiredConfiguration())
                                                    : restore);
                                    ownsDefault = false;
                                } catch (RuntimeException problem) {
                                    failure = problem;
                                }
                            }
                            if (registered) {
                                try {
                                    host.unregister(observer);
                                    registered = false;
                                } catch (RuntimeException problem) {
                                    failure = collect(failure, problem);
                                }
                            }
                            if (hook != null) {
                                try {
                                    hook.unhook();
                                    if (hook.installed())
                                        throw new IllegalStateException(
                                                "i18n-systemui-hook-release-incomplete");
                                    hook = null;
                                } catch (RuntimeException problem) {
                                    failure = collect(failure, problem);
                                }
                            }
                            started = false;
                            if (failure != null)
                                throw new IllegalStateException(
                                        "i18n-systemui-cleanup-restart-required", failure);
                        }
                    }
                });
    }

    private static RuntimeException collect(RuntimeException first, RuntimeException next) {
        if (first == null) return next;
        first.addSuppressed(next);
        return first;
    }
}
