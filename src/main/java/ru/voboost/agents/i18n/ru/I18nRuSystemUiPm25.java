package ru.voboost.agents.i18n.ru;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import android.app.Application;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.text.SpannableStringBuilder;
import android.widget.RelativeLayout;
import android.widget.TextView;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Repairs only the OEM outside-air quality prefix, never a temperature or sensor value. */
final class I18nRuSystemUiPm25 implements AutoCloseable {
    private static final String OWNER = "com.qinggan.systemui";
    private static final String PREFIX = "车外";
    private static final String RUSSIAN = "Снаружи ";
    private final Object fence = new Object();
    private final Host host;
    private final Method update;
    private final Map<Object, Integer> observed = new WeakHashMap<Object, Integer>();
    private HookHandle hook;
    private boolean started, registered;
    private volatile boolean closing;
    private final ComponentCallbacks observer =
            new ComponentCallbacks() {
                @Override
                public void onConfigurationChanged(Configuration value) {
                    replay();
                }

                @Override
                public void onLowMemory() {}
            };

    interface Host {
        String owner();

        String process();

        HookHandle hook(Method method, HookMethod callback);

        void main(Runnable action);

        void register(ComponentCallbacks callback);

        void unregister(ComponentCallbacks callback);

        Locale locale(Object receiver);

        CharSequence text(Object receiver);

        void replacePrefix(Object receiver, int count, String prefix);

        void original(Object receiver, int value);
    }

    static I18nRuSystemUiPm25 prepare(final AgentContext context) throws Exception {
        final Context android = context.androidContext();
        final Class<?> type =
                Class.forName(
                        "com.qinggan.systemui.statusbar.views.StatusBarView",
                        false,
                        context.targetClassLoader());
        final Method method = probe(type);
        final Field text = type.getDeclaredField("pm25Outcar");
        text.setAccessible(true);
        // Full typed resource admission remains separate; these are this method's exact suffixes.
        for (int i = 0; i < 6; i++) {
            int id =
                    android.getResources()
                            .getIdentifier("status_pm25_level_" + i + "_out", "string", OWNER);
            if (id == 0 || !"string".equals(android.getResources().getResourceTypeName(id)))
                throw new IllegalStateException("i18n-systemui-pm25-resource-unsupported");
        }
        return new I18nRuSystemUiPm25(
                new Host() {
                    private TextView view(Object receiver) {
                        try {
                            return (TextView) text.get(receiver);
                        } catch (IllegalAccessException failure) {
                            throw new IllegalStateException(failure);
                        }
                    }

                    @Override
                    public String owner() {
                        return android.getPackageName();
                    }

                    @Override
                    public String process() {
                        return Application.getProcessName();
                    }

                    @Override
                    public HookHandle hook(Method value, HookMethod callback) {
                        return context.hooker().hook(value, callback);
                    }

                    @Override
                    public void main(Runnable action) {
                        context.scheduler().runOnMainThreadAndWait(action);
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
                    public Locale locale(Object receiver) {
                        return view(receiver).getResources().getConfiguration().getLocales().get(0);
                    }

                    @Override
                    public CharSequence text(Object receiver) {
                        return view(receiver).getText();
                    }

                    @Override
                    public void replacePrefix(Object receiver, int count, String prefix) {
                        TextView target = view(receiver);
                        // Copy the styled original; never rebuild the suffix with String
                        // concatenation.
                        target.setText(
                                new SpannableStringBuilder(target.getText())
                                        .replace(0, count, prefix));
                    }

                    @Override
                    public void original(Object receiver, int value) {
                        try {
                            method.invoke(receiver, value);
                        } catch (Exception failure) {
                            throw new IllegalStateException(
                                    "i18n-systemui-pm25-replay-failed", failure);
                        }
                    }
                },
                type);
    }

    I18nRuSystemUiPm25(Host host, Class<?> type) throws Exception {
        if (host == null || !OWNER.equals(host.owner()) || !OWNER.equals(host.process()))
            throw new IllegalStateException("i18n-systemui-pm25-owner");
        this.host = host;
        update = probe(type);
    }

    static Method probe(Class<?> type) throws Exception {
        if (type == null || type.getSuperclass() != RelativeLayout.class)
            throw new IllegalStateException("i18n-systemui-pm25-view");
        Method method = type.getDeclaredMethod("setPm25Outcar", Integer.TYPE);
        Field text = type.getDeclaredField("pm25Outcar");
        if (!Modifier.isPublic(method.getModifiers())
                || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != Void.TYPE
                || text.getType() != TextView.class
                || Modifier.isStatic(text.getModifiers())
                || !Modifier.isPrivate(text.getModifiers()))
            throw new IllegalStateException("i18n-systemui-pm25-shape");
        return method;
    }

    void start() {
        try {
            host.main(
                    new Runnable() {
                        @Override
                        public void run() {
                            synchronized (fence) {
                                if (closing)
                                    throw new IllegalStateException("i18n-systemui-pm25-closed");
                                if (started)
                                    throw new IllegalStateException(
                                            "i18n-systemui-pm25-already-started");
                                started = true;
                                hook =
                                        host.hook(
                                                update,
                                                new HookMethod() {
                                                    @Override
                                                    protected void after(final HookParam param) {
                                                        if (closing || param.throwable() != null)
                                                            return;
                                                        final Object receiver = param.thiz();
                                                        final int value = (Integer) param.arg(0);
                                                        host.main(
                                                                new Runnable() {
                                                                    @Override
                                                                    public void run() {
                                                                        synchronized (fence) {
                                                                            if (closing || !started)
                                                                                return;
                                                                            observed.put(
                                                                                    receiver,
                                                                                    value);
                                                                            Locale locale =
                                                                                    host.locale(
                                                                                            receiver);
                                                                            if (value < 0
                                                                                    || locale
                                                                                            == null
                                                                                    || !"ru"
                                                                                            .equals(
                                                                                                    locale
                                                                                                            .getLanguage()))
                                                                                return;
                                                                            CharSequence text =
                                                                                    host.text(
                                                                                            receiver);
                                                                            if (hasPrefix(text))
                                                                                host.replacePrefix(
                                                                                        receiver,
                                                                                        PREFIX
                                                                                                .length(),
                                                                                        RUSSIAN);
                                                                        }
                                                                    }
                                                                });
                                                    }
                                                });
                                if (hook == null || !hook.installed())
                                    throw new IllegalStateException("i18n-systemui-pm25-hook");
                                registered = true;
                                host.register(observer);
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

    static boolean hasPrefix(CharSequence value) {
        return value != null
                && value.length() >= PREFIX.length()
                && value.charAt(0) == PREFIX.charAt(0)
                && value.charAt(1) == PREFIX.charAt(1);
    }

    private void replay() {
        if (closing) return;
        host.main(
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (fence) {
                            if (closing || !started) return;
                            for (Map.Entry<Object, Integer> item :
                                    new ArrayList<Map.Entry<Object, Integer>>(observed.entrySet()))
                                host.original(item.getKey(), item.getValue());
                        }
                    }
                });
    }

    @Override
    public void close() {
        closing = true;
        host.main(
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (fence) {
                            RuntimeException failure = null;
                            for (Map.Entry<Object, Integer> item :
                                    new ArrayList<Map.Entry<Object, Integer>>(
                                            observed.entrySet())) {
                                try {
                                    host.original(item.getKey(), item.getValue());
                                    observed.remove(item.getKey());
                                } catch (RuntimeException problem) {
                                    failure = collect(failure, problem);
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
                                                "i18n-systemui-pm25-unhook");
                                    hook = null;
                                } catch (RuntimeException problem) {
                                    failure = collect(failure, problem);
                                }
                            }
                            started = false;
                            if (failure != null)
                                throw new IllegalStateException(
                                        "i18n-systemui-pm25-restart-required", failure);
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
