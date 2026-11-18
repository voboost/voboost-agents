package ru.voboost.agents.i18n.ru;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import android.content.res.Configuration;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.LocaleList;

/** One-shot root entry point. Never started as a resident agent. */
public final class I18nRuNoneCleanup {
    private static final long DEADLINE_MS = 12000;
    private static final long PROCESS_DEADLINE_MS = 15000;
    private static final long RETRY_MS = 100;

    interface Platform {
        Snapshot read() throws Exception;

        void english(int userId) throws Exception;

        void persistCurrent(int userId, String expectedTags) throws Exception;

        long now();

        void pause(long millis) throws Exception;
    }

    interface ProviderCall {
        String call(String method, String key, int user) throws Exception;

        void put(String method, String key, int user, String value) throws Exception;
    }

    static String readPersisted(ProviderCall provider, int user) throws Exception {
        if (user < 0) throw new IllegalArgumentException("invalid user");
        return provider.call("GET_system", "system_locales", user);
    }

    static String providerValue(boolean hasValue, Object value) {
        if (!hasValue || (value != null && !(value instanceof String)))
            throw new IllegalStateException("provider read unavailable");
        return (String) value;
    }

    static void persistAbsent(ProviderCall provider, int user, String tags) throws Exception {
        if (!validTags(tags) || !("en".equals(primary(tags)) || "zh".equals(primary(tags))))
            throw new IllegalArgumentException("invalid current locale list");
        String persisted = readPersisted(provider, user);
        if (persisted != null) {
            if (!tags.equals(persisted))
                throw new IllegalStateException("persisted locale changed");
            return;
        }
        provider.put("PUT_system", "system_locales", user, tags);
    }

    static final class Snapshot {
        final int userId;
        final int userAfter;
        final String actual;
        final String actualAfter;
        final String persisted;

        Snapshot(int userId, int userAfter, String actual, String actualAfter, String persisted) {
            this.userId = userId;
            this.userAfter = userAfter;
            this.actual = actual;
            this.actualAfter = actualAfter;
            this.persisted = persisted;
        }

        boolean stable() {
            return userId >= 0 && userId == userAfter && actual.equals(actualAfter);
        }
    }

    static final class Result {
        final boolean confirmed;
        final boolean updateRequested;
        final String status;
        final Snapshot observed;

        Result(boolean confirmed, boolean updateRequested, String status, Snapshot observed) {
            this.confirmed = confirmed;
            this.updateRequested = updateRequested;
            this.status = status;
            this.observed = observed;
        }

        String json() {
            return "{\"schema\":1,\"status\":\""
                    + status
                    + "\",\"updateRequested\":"
                    + updateRequested
                    + ",\"userId\":"
                    + (observed == null ? -1 : observed.userId)
                    + ",\"actualLocales\":"
                    + quoted(observed == null ? null : observed.actual)
                    + ",\"persistedLocales\":"
                    + quoted(observed == null ? null : observed.persisted)
                    + "}";
        }
    }

    private I18nRuNoneCleanup() {}

    /** stdout contains one JSON result; a blocked Binder call cannot keep this process alive. */
    public static void main(String[] args) {
        if (args.length != 0) {
            System.out.println(new Result(false, false, "invalid-arguments", null).json());
            System.exit(2);
            return;
        }
        ExecutorService worker =
                Executors.newSingleThreadExecutor(
                        new ThreadFactory() {
                            @Override
                            public Thread newThread(Runnable runnable) {
                                Thread thread = new Thread(runnable, "i18n-none-cleanup");
                                thread.setDaemon(true);
                                return thread;
                            }
                        });
        Result result;
        try {
            Future<Result> future =
                    worker.submit(
                            new Callable<Result>() {
                                @Override
                                public Result call() throws Exception {
                                    return run(new AndroidPlatform(), DEADLINE_MS);
                                }
                            });
            result = future.get(PROCESS_DEADLINE_MS, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException timeout) {
            result = new Result(false, false, "process-timeout", null);
        } catch (Exception failure) {
            result = new Result(false, false, "capability-or-execution-failed", null);
        } finally {
            worker.shutdownNow();
        }
        System.out.println(result.json());
        System.out.flush();
        System.exit(result.confirmed ? 0 : 1);
    }

    static Result run(Platform platform, long budgetMs) throws Exception {
        long start = platform.now();
        if (budgetMs <= 0 || budgetMs > DEADLINE_MS)
            throw new IllegalArgumentException("invalid cleanup budget");
        String expected = null;
        int user = -1;
        boolean updated = false;
        boolean persistenceRequested = false;
        Snapshot previous = null;
        Snapshot observed = null;
        for (int attempts = 0; attempts < 122; attempts++) {
            long elapsed = platform.now() - start;
            if (elapsed < 0 || elapsed >= budgetMs) break;
            try {
                observed = platform.read();
                if (!validTags(observed.actual)
                        || !validTags(observed.actualAfter)
                        || !observed.stable()) {
                    previous = null;
                } else {
                    String current = primary(observed.actual);
                    if (expected == null) {
                        user = observed.userId;
                        if ("ru".equals(current)) {
                            expected = "en";
                            updated = true;
                            persistenceRequested = true;
                            platform.english(user);
                            previous = null;
                            platform.pause(RETRY_MS);
                            continue;
                        }
                        if (!"en".equals(current) && !"zh".equals(current))
                            return new Result(false, false, "unsupported-language", observed);
                        expected = current;
                    }
                    if (observed.userId == user
                            && expected.equals(current)
                            && observed.persisted == null
                            && !persistenceRequested) {
                        persistenceRequested = true;
                        platform.persistCurrent(user, observed.actual);
                        previous = null;
                        platform.pause(RETRY_MS);
                        continue;
                    }
                    if (observed.userId == user
                            && expected.equals(current)
                            && validTags(observed.persisted)
                            && observed.actual.equals(observed.persisted)) {
                        if (previous != null
                                && previous.userId == observed.userId
                                && previous.actual.equals(observed.actual)
                                && previous.persisted.equals(observed.persisted))
                            return new Result(true, updated, "confirmed", observed);
                        previous = observed;
                    } else {
                        previous = null;
                    }
                }
            } catch (Exception retryable) {
                previous = null;
            }
            platform.pause(RETRY_MS);
        }
        return new Result(false, updated, "observation-timeout", observed);
    }

    private static String primary(String tags) {
        int end = tags.indexOf(',');
        String first = end < 0 ? tags : tags.substring(0, end);
        int dash = first.indexOf('-');
        return dash < 0 ? first : first.substring(0, dash);
    }

    private static boolean validTags(String tags) {
        if (tags == null || tags.length() == 0 || tags.length() > 512) return false;
        String[] locales = tags.split(",", -1);
        if (locales.length > 16) return false;
        for (String locale : locales) {
            String[] parts = locale.split("-", -1);
            if (parts.length == 0 || parts[0].length() < 2 || parts[0].length() > 8) return false;
            for (int index = 0; index < parts.length; index++) {
                String part = parts[index];
                if (part.length() == 0 || part.length() > 8) return false;
                for (int n = 0; n < part.length(); n++) {
                    char c = part.charAt(n);
                    if (!((c >= 'a' && c <= 'z')
                            || (c >= 'A' && c <= 'Z')
                            || (index > 0 && c >= '0' && c <= '9'))) return false;
                }
            }
        }
        return true;
    }

    private static String quoted(String value) {
        // Only validated ASCII locale tags can be published, never exception text/provider junk.
        return validTags(value) ? "\"" + value + "\"" : "null";
    }

    private static final class AndroidPlatform implements Platform, ProviderCall {
        private final Method service;
        private final Method configuration;
        private final Method update;
        private final Method currentUser;
        private final Method acquireProvider;
        private final Method releaseProvider;
        private final Method providerCall;
        private final Field provider;
        private final Field userSetLocale;

        AndroidPlatform() throws Exception {
            Class<?> manager = Class.forName("android.app.ActivityManager");
            Class<?> binder = Class.forName("android.app.IActivityManager");
            service = manager.getDeclaredMethod("getService");
            service.setAccessible(true);
            configuration = binder.getMethod("getConfiguration");
            update = binder.getMethod("updatePersistentConfiguration", Configuration.class);
            currentUser = manager.getDeclaredMethod("getCurrentUser");
            currentUser.setAccessible(true);
            userSetLocale = Configuration.class.getDeclaredField("userSetLocale");
            userSetLocale.setAccessible(true);
            if (configuration.getReturnType() != Configuration.class
                    || currentUser.getReturnType() != int.class
                    || update.getReturnType() != void.class
                    || userSetLocale.getType() != boolean.class)
                throw new NoSuchMethodException("unsupported framework locale contract");
            Class<?> holder = Class.forName("android.app.ContentProviderHolder");
            Class<?> contentProvider = Class.forName("android.content.IContentProvider");
            Method acquire =
                    optional(
                            binder,
                            "getContentProviderExternal",
                            String.class,
                            int.class,
                            IBinder.class,
                            String.class);
            if (acquire == null)
                acquire =
                        binder.getMethod(
                                "getContentProviderExternal",
                                String.class,
                                int.class,
                                IBinder.class);
            acquireProvider = acquire;
            Method release =
                    optional(
                            binder,
                            "removeContentProviderExternalAsUser",
                            String.class,
                            IBinder.class,
                            int.class);
            if (release == null)
                release =
                        binder.getMethod(
                                "removeContentProviderExternal", String.class, IBinder.class);
            releaseProvider = release;
            Method call =
                    optional(
                            contentProvider,
                            "call",
                            String.class,
                            String.class,
                            String.class,
                            String.class,
                            String.class,
                            Bundle.class);
            if (call == null)
                call =
                        optional(
                                contentProvider,
                                "call",
                                String.class,
                                String.class,
                                String.class,
                                String.class,
                                Bundle.class);
            if (call == null)
                call =
                        contentProvider.getMethod(
                                "call", String.class, String.class, String.class, Bundle.class);
            providerCall = call;
            provider = holder.getField("provider");
            if (acquireProvider.getReturnType() != holder
                    || releaseProvider.getReturnType() != void.class
                    || providerCall.getReturnType() != Bundle.class
                    || provider.getType() != contentProvider)
                throw new NoSuchMethodException("unsupported external provider contract");
        }

        private static Method optional(Class<?> owner, String name, Class<?>... arguments) {
            try {
                return owner.getMethod(name, arguments);
            } catch (NoSuchMethodException missing) {
                return null;
            }
        }

        private Bundle settings(String method, String key, int user, Bundle arguments)
                throws Exception {
            boolean releaseAsUser = releaseProvider.getParameterTypes().length == 3;
            // Legacy release selects the root caller's user, not the acquisition user.
            if (user < 0 || (!releaseAsUser && user != 0))
                throw new IllegalStateException("external provider user unsupported");
            Object manager = service.invoke(null);
            if (manager == null) throw new IllegalStateException("activity service unavailable");
            IBinder token = new Binder();
            Object holder =
                    acquireProvider.getParameterTypes().length == 4
                            ? acquireProvider.invoke(
                                    manager, "settings", user, token, "voboost-none-cleanup")
                            : acquireProvider.invoke(manager, "settings", user, token);
            if (holder == null) throw new IllegalStateException("settings provider unavailable");
            try {
                Object target = provider.get(holder);
                if (target == null)
                    throw new IllegalStateException("settings provider unavailable");
                int parameters = providerCall.getParameterTypes().length;
                if (parameters == 6)
                    return (Bundle)
                            providerCall.invoke(
                                    target, "root", null, "settings", method, key, arguments);
                if (parameters == 5)
                    return (Bundle)
                            providerCall.invoke(target, "root", "settings", method, key, arguments);
                return (Bundle) providerCall.invoke(target, "root", method, key, arguments);
            } finally {
                if (releaseAsUser) releaseProvider.invoke(manager, "settings", token, user);
                else releaseProvider.invoke(manager, "settings", token);
            }
        }

        private Configuration current() throws Exception {
            Object manager = service.invoke(null);
            if (manager == null) throw new IllegalStateException("activity service unavailable");
            Object value = configuration.invoke(manager);
            if (!(value instanceof Configuration))
                throw new IllegalStateException("framework configuration unavailable");
            return (Configuration) value;
        }

        private static String tags(Configuration value) {
            LocaleList locales = value.getLocales();
            if (locales == null || locales.isEmpty())
                throw new IllegalStateException("framework locale list empty");
            return locales.toLanguageTags();
        }

        @Override
        public Snapshot read() throws Exception {
            int beforeUser = ((Integer) currentUser.invoke(null)).intValue();
            String before = tags(current());
            String persisted = readPersisted(this, beforeUser);
            String after = tags(current());
            int afterUser = ((Integer) currentUser.invoke(null)).intValue();
            return new Snapshot(beforeUser, afterUser, before, after, persisted);
        }

        @Override
        public String call(String method, String key, int user) throws Exception {
            Bundle args = new Bundle();
            args.putInt("_user", user);
            Bundle reply = settings(method, key, user, args);
            if (reply == null) throw new IllegalStateException("provider read unavailable");
            return providerValue(reply.containsKey("value"), reply.get("value"));
        }

        @Override
        public void persistCurrent(int userId, String expectedTags) throws Exception {
            persistAbsent(this, userId, expectedTags);
        }

        @Override
        public void put(String method, String key, int userId, String expectedTags)
                throws Exception {
            if (((Integer) currentUser.invoke(null)).intValue() != userId)
                throw new IllegalStateException("current user changed");
            Configuration actual = current();
            String first = primary(tags(actual));
            if (!expectedTags.equals(tags(actual)) || !("en".equals(first) || "zh".equals(first)))
                throw new IllegalStateException("current locale changed");
            String persisted = readPersisted(this, userId);
            if (persisted != null) {
                if (!expectedTags.equals(persisted))
                    throw new IllegalStateException("persisted locale changed");
                return;
            }
            if (((Integer) currentUser.invoke(null)).intValue() != userId
                    || !expectedTags.equals(tags(current())))
                throw new IllegalStateException("current configuration changed");
            Bundle args = new Bundle();
            args.putInt("_user", userId);
            args.putString("value", expectedTags);
            // No tracker/cache, no same-configuration AMS no-op. The caller
            // still requires two fresh full-list provider/Binder observations.
            settings(method, key, userId, args);
        }

        @Override
        public void english(int userId) throws Exception {
            if (((Integer) currentUser.invoke(null)).intValue() != userId)
                throw new IllegalStateException("current user changed");
            Configuration actual = current();
            if (!"ru".equals(primary(tags(actual))))
                throw new IllegalStateException("current locale changed");
            Configuration next = new Configuration(actual);
            next.setLocales(new LocaleList(Locale.ENGLISH));
            userSetLocale.setBoolean(next, true);
            if (((Integer) currentUser.invoke(null)).intValue() != userId)
                throw new IllegalStateException("current user changed");
            update.invoke(service.invoke(null), next);
        }

        @Override
        public long now() {
            return System.nanoTime() / 1000000L;
        }

        @Override
        public void pause(long millis) throws InterruptedException {
            Thread.sleep(millis);
        }
    }
}
