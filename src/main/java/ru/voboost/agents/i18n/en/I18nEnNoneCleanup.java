package ru.voboost.agents.i18n.en;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import android.content.res.Configuration;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;

/** Standalone read-only root helper; native code owns English overlay removal. */
public final class I18nEnNoneCleanup {
    private I18nEnNoneCleanup() {}

    interface Platform {
        Snapshot read() throws Exception;

        long now();

        void pause(long millis) throws Exception;
    }

    static final class Snapshot {
        final int user;
        final int userAfter;
        final String actual;
        final String actualAfter;
        final String persisted;

        Snapshot(int user, int userAfter, String actual, String actualAfter, String persisted) {
            this.user = user;
            this.userAfter = userAfter;
            this.actual = actual;
            this.actualAfter = actualAfter;
            this.persisted = persisted;
        }

        boolean valid() {
            return user >= 0
                    && user == userAfter
                    && validTags(actual)
                    && actual.equals(actualAfter)
                    && actual.equals(persisted);
        }
    }

    static final class Result {
        final boolean confirmed;
        final Snapshot observed;
        final String status;

        Result(boolean confirmed, Snapshot observed, String status) {
            this.confirmed = confirmed;
            this.observed = observed;
            this.status = status;
        }

        String json() {
            return "{\"schema\":1,\"status\":\""
                    + status
                    + "\",\"updateRequested\":false,\"userId\":"
                    + (observed == null ? -1 : observed.user)
                    + ",\"actualLocales\":"
                    + quoted(observed == null ? null : observed.actual)
                    + ",\"persistedLocales\":"
                    + quoted(observed == null ? null : observed.persisted)
                    + "}";
        }
    }

    static Result run(Platform platform, long budget) throws Exception {
        if (budget <= 0 || budget > 12000)
            throw new IllegalArgumentException("invalid cleanup budget");
        long start = platform.now();
        Snapshot previous = null;
        Snapshot observed = null;
        for (int attempt = 0; attempt < 122; attempt++) {
            long elapsed = platform.now() - start;
            if (elapsed < 0 || elapsed >= budget) break;
            try {
                observed = platform.read();
                if (observed != null && observed.valid()) {
                    if (previous != null
                            && previous.user == observed.user
                            && previous.actual.equals(observed.actual))
                        return new Result(true, observed, "confirmed");
                    previous = observed;
                } else previous = null;
            } catch (Exception unavailable) {
                previous = null;
            }
            platform.pause(100);
        }
        return new Result(false, observed, "observation-timeout");
    }

    private static boolean validTags(String tags) {
        if (tags == null || tags.length() == 0 || tags.length() > 512) return false;
        String[] locales = tags.split(",", -1);
        if (locales.length > 16) return false;
        for (String locale : locales)
            if (!locale.matches("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")) return false;
        String first = locales[0].split("-", 2)[0];
        return "en".equals(first) || "zh".equals(first) || "ru".equals(first);
    }

    private static String quoted(String tags) {
        return validTags(tags) ? "\"" + tags + "\"" : "null";
    }

    public static void main(String[] args) {
        if (args.length != 0) {
            System.out.println(new Result(false, null, "invalid-arguments").json());
            System.exit(2);
            return;
        }
        ExecutorService worker =
                Executors.newSingleThreadExecutor(
                        new ThreadFactory() {
                            public Thread newThread(Runnable action) {
                                Thread thread = new Thread(action, "i18n-en-none-readback");
                                thread.setDaemon(true);
                                return thread;
                            }
                        });
        Result result;
        try {
            result =
                    worker.submit(
                                    new Callable<Result>() {
                                        public Result call() throws Exception {
                                            return run(new AndroidPlatform(), 12000);
                                        }
                                    })
                            .get(15000, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException timeout) {
            result = new Result(false, null, "process-timeout");
        } catch (Exception failure) {
            result = new Result(false, null, "capability-or-execution-failed");
        } finally {
            worker.shutdownNow();
        }
        System.out.println(result.json());
        System.out.flush();
        System.exit(result.confirmed ? 0 : 1);
    }

    private static final class AndroidPlatform implements Platform {
        final Method service;
        final Method configuration;
        final Method user;
        final Method acquire;
        final Method release;
        final Method call;
        final Field provider;

        AndroidPlatform() throws Exception {
            Class<?> manager = Class.forName("android.app.ActivityManager");
            Class<?> binder = Class.forName("android.app.IActivityManager");
            Class<?> holder = Class.forName("android.app.ContentProviderHolder");
            Class<?> content = Class.forName("android.content.IContentProvider");
            service = manager.getDeclaredMethod("getService");
            user = manager.getDeclaredMethod("getCurrentUser");
            configuration = binder.getMethod("getConfiguration");
            service.setAccessible(true);
            user.setAccessible(true);
            if (configuration.getReturnType() != Configuration.class
                    || user.getReturnType() != Integer.TYPE)
                throw new NoSuchMethodException("framework locale readback contract");
            Method found =
                    optional(
                            binder,
                            "getContentProviderExternal",
                            String.class,
                            Integer.TYPE,
                            IBinder.class,
                            String.class);
            acquire =
                    found != null
                            ? found
                            : binder.getMethod(
                                    "getContentProviderExternal",
                                    String.class,
                                    Integer.TYPE,
                                    IBinder.class);
            found =
                    optional(
                            binder,
                            "removeContentProviderExternalAsUser",
                            String.class,
                            IBinder.class,
                            Integer.TYPE);
            release =
                    found != null
                            ? found
                            : binder.getMethod(
                                    "removeContentProviderExternal", String.class, IBinder.class);
            found =
                    optional(
                            content,
                            "call",
                            String.class,
                            String.class,
                            String.class,
                            String.class,
                            String.class,
                            Bundle.class);
            if (found == null)
                found =
                        optional(
                                content,
                                "call",
                                String.class,
                                String.class,
                                String.class,
                                String.class,
                                Bundle.class);
            call =
                    found != null
                            ? found
                            : content.getMethod(
                                    "call", String.class, String.class, String.class, Bundle.class);
            provider = holder.getField("provider");
            if (acquire.getReturnType() != holder
                    || release.getReturnType() != Void.TYPE
                    || call.getReturnType() != Bundle.class
                    || provider.getType() != content)
                throw new NoSuchMethodException("provider locale readback contract");
        }

        static Method optional(Class<?> owner, String name, Class<?>... types) {
            try {
                return owner.getMethod(name, types);
            } catch (NoSuchMethodException missing) {
                return null;
            }
        }

        String actual(Object manager) throws Exception {
            Object value = configuration.invoke(manager);
            if (!(value instanceof Configuration))
                throw new IllegalStateException("configuration unavailable");
            Configuration config = (Configuration) value;
            if (config.getLocales() == null || config.getLocales().isEmpty())
                throw new IllegalStateException("locales unavailable");
            return config.getLocales().toLanguageTags();
        }

        public Snapshot read() throws Exception {
            int beforeUser = ((Integer) user.invoke(null)).intValue();
            if (beforeUser < 0 || (release.getParameterTypes().length == 2 && beforeUser != 0))
                throw new IllegalStateException("provider user unsupported");
            Object manager = service.invoke(null);
            String before = actual(manager);
            IBinder token = new Binder();
            Object holder =
                    acquire.getParameterTypes().length == 4
                            ? acquire.invoke(
                                    manager,
                                    "settings",
                                    beforeUser,
                                    token,
                                    "voboost-en-none-readback")
                            : acquire.invoke(manager, "settings", beforeUser, token);
            if (holder == null) throw new IllegalStateException("provider unavailable");
            String persisted;
            try {
                Object target = provider.get(holder);
                Bundle args = new Bundle();
                args.putInt("_user", beforeUser);
                Object reply;
                int parameters = call.getParameterTypes().length;
                if (parameters == 6)
                    reply =
                            call.invoke(
                                    target,
                                    "root",
                                    null,
                                    "settings",
                                    "GET_system",
                                    "system_locales",
                                    args);
                else if (parameters == 5)
                    reply =
                            call.invoke(
                                    target,
                                    "root",
                                    "settings",
                                    "GET_system",
                                    "system_locales",
                                    args);
                else reply = call.invoke(target, "root", "GET_system", "system_locales", args);
                if (!(reply instanceof Bundle) || !((Bundle) reply).containsKey("value"))
                    throw new IllegalStateException("provider read unavailable");
                Object value = ((Bundle) reply).get("value");
                if (!(value instanceof String))
                    throw new IllegalStateException("persisted locale unavailable");
                persisted = (String) value;
            } finally {
                if (release.getParameterTypes().length == 3)
                    release.invoke(manager, "settings", token, beforeUser);
                else release.invoke(manager, "settings", token);
            }
            String after = actual(manager);
            int afterUser = ((Integer) user.invoke(null)).intValue();
            return new Snapshot(beforeUser, afterUser, before, after, persisted);
        }

        public long now() {
            return System.nanoTime() / 1000000L;
        }

        public void pause(long millis) throws Exception {
            Thread.sleep(millis);
        }
    }
}
