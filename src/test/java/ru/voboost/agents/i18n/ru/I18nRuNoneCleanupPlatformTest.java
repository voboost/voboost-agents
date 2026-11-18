package ru.voboost.agents.i18n.ru;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** Exercises the production Android adapter without registering an application process. */
class I18nRuNoneCleanupPlatformTest {
    @Test
    void standaloneProviderWorksWithoutAnApplicationRecordOnBothContracts() throws Exception {
        for (boolean modern : new boolean[] {false, true}) {
            try (Fixture fixture = new Fixture(modern)) {
                JSONObject result = fixture.run();
                assertEquals("confirmed", result.getString("status"));
                assertEquals(0, fixture.count("regularCalls"));
                assertEquals(2, fixture.count("externalCalls"));
                assertEquals(2, fixture.count("releases"));
                assertEquals(0, fixture.count("contextCalls"));
                assertEquals(0, fixture.count("writes"));
                assertEquals("en-US,zh-CN", result.getString("persistedLocales"));
            }
        }
    }

    @Test
    void externalTokensAreReleasedAfterCallFailureAndMalformedReply() throws Exception {
        for (boolean modern : new boolean[] {false, true}) {
            for (String flag : new String[] {"failCall", "malformed", "missingProvider"}) {
                try (Fixture fixture = new Fixture(modern)) {
                    fixture.set(flag, true);
                    assertEquals("observation-timeout", fixture.run().getString("status"));
                    assertTrue(fixture.count("externalCalls") > 0);
                    assertEquals(fixture.count("externalCalls"), fixture.count("releases"));
                    assertEquals(0, fixture.count("regularCalls"));
                }
            }
        }
    }

    @Test
    void rejectedAcquireAndReleaseNeverBecomeConfirmation() throws Exception {
        for (String flag : new String[] {"failAcquire", "failRelease"}) {
            try (Fixture fixture = new Fixture(true)) {
                fixture.set(flag, true);
                assertEquals("observation-timeout", fixture.run().getString("status"));
                assertTrue(fixture.count("externalCalls") > 0);
                assertEquals(
                        "failAcquire".equals(flag) ? 0 : fixture.count("externalCalls"),
                        fixture.count("releases"));
            }
        }
    }

    @Test
    void currentUserAndTokenAreBoundToAcquisitionAndRelease() throws Exception {
        try (Fixture fixture = new Fixture(true)) {
            fixture.setInt("user", 10);
            fixture.setInt("expectedUser", 10);
            assertEquals("confirmed", fixture.run().getString("status"));
            assertEquals(2, fixture.count("releases"));
        }
        try (Fixture fixture = new Fixture(false)) {
            fixture.setInt("user", 10);
            fixture.setInt("expectedUser", 10);
            assertEquals("observation-timeout", fixture.run().getString("status"));
            assertEquals(0, fixture.count("externalCalls"));
            assertEquals(0, fixture.count("releases"));
        }
    }

    @Test
    void absentValueIsPersistedThenReadBackThroughExternalProvider() throws Exception {
        for (boolean modern : new boolean[] {false, true}) {
            try (Fixture fixture = new Fixture(modern)) {
                fixture.setString("persisted", null);
                JSONObject result = fixture.run();
                assertEquals("confirmed", result.getString("status"));
                assertEquals("en-US,zh-CN", result.getString("actualLocales"));
                assertEquals("en-US,zh-CN", result.getString("persistedLocales"));
                assertEquals(1, fixture.count("writes"));
                assertEquals(fixture.count("externalCalls"), fixture.count("releases"));
            }
        }
    }

    @Test
    void russianConfigurationIsUpdatedAndConfirmedWithoutCreatingAContext() throws Exception {
        for (boolean modern : new boolean[] {false, true}) {
            try (Fixture fixture = new Fixture(modern)) {
                fixture.setString("actual", "ru-RU,en-US");
                fixture.setString("persisted", "ru-RU,en-US");
                JSONObject result = fixture.run();
                assertEquals("confirmed", result.getString("status"));
                assertTrue(result.getBoolean("updateRequested"));
                assertEquals("en", result.getString("actualLocales"));
                assertEquals("en", result.getString("persistedLocales"));
                assertEquals(fixture.count("externalCalls"), fixture.count("releases"));
                assertEquals(0, fixture.count("contextCalls"));
            }
        }
    }

    @Test
    void incompatibleHolderFieldIsRejectedBeforeAcquiringAnyReference() throws Exception {
        try (Fixture fixture = new Fixture(true, true)) {
            java.lang.reflect.InvocationTargetException rejected =
                    assertThrows(
                            java.lang.reflect.InvocationTargetException.class,
                            new org.junit.jupiter.api.function.Executable() {
                                @Override
                                public void execute() throws Exception {
                                    fixture.run();
                                }
                            });
            assertInstanceOf(NoSuchMethodException.class, rejected.getCause());
            assertEquals(0, fixture.count("externalCalls"));
            assertEquals(0, fixture.count("contextCalls"));
        }
    }

    @Test
    void authorityOnlyProviderCallContractIsProbedWithoutAnSdkGate() throws Exception {
        try (Fixture fixture = new Fixture(true, "authority-call")) {
            assertEquals("confirmed", fixture.run().getString("status"));
            assertEquals(2, fixture.count("externalCalls"));
            assertEquals(2, fixture.count("releases"));
            assertEquals(0, fixture.count("regularCalls"));
        }
    }

    @Test
    void incompatibleMethodReturnTypesAreRejectedBeforeAcquiringAReference() throws Exception {
        for (String mutation : new String[] {"acquire-return", "call-return", "release-return"}) {
            try (Fixture fixture = new Fixture(true, mutation)) {
                java.lang.reflect.InvocationTargetException rejected =
                        assertThrows(
                                java.lang.reflect.InvocationTargetException.class,
                                new org.junit.jupiter.api.function.Executable() {
                                    @Override
                                    public void execute() throws Exception {
                                        fixture.run();
                                    }
                                });
                assertInstanceOf(NoSuchMethodException.class, rejected.getCause());
                assertEquals(0, fixture.count("externalCalls"));
                assertEquals(0, fixture.count("contextCalls"));
            }
        }
    }

    private static final class Fixture implements AutoCloseable {
        final Path root;
        final ClassLoader loader;
        final Class<?> model;
        final Class<?> cleanup;
        Process compiler;

        Fixture(boolean modern) throws Exception {
            this(modern, false);
        }

        Fixture(boolean modern, boolean incompatibleField) throws Exception {
            this(modern, incompatibleField ? "field" : "");
        }

        Fixture(boolean modern, String mutation) throws Exception {
            Path workspace = Paths.get(System.getProperty("user.dir"), "build", "test-fixtures");
            Files.createDirectories(workspace);
            root = Files.createTempDirectory(workspace, "none-cleanup-");
            try {
                final Map<String, String> sources = sources(modern);
                if ("field".equals(mutation))
                    sources.put(
                            "android.app.ContentProviderHolder",
                            sources.get("android.app.ContentProviderHolder")
                                    .replace(
                                            "public android.content.IContentProvider provider;",
                                            "public Object provider;"));
                if ("acquire-return".equals(mutation))
                    for (String owner :
                            new String[] {
                                "android.app.IActivityManager", "android.app.ActivityManager"
                            })
                        sources.put(
                                owner,
                                sources.get(owner)
                                        .replace(
                                                "ContentProviderHolder getContentProviderExternal(",
                                                "Object getContentProviderExternal("));
                if ("call-return".equals(mutation))
                    for (String owner :
                            new String[] {"android.content.IContentProvider", "fixture.Provider"})
                        sources.put(
                                owner,
                                sources.get(owner)
                                        .replace("android.os.Bundle call(", "Object call("));
                if ("release-return".equals(mutation)) {
                    for (String owner :
                            new String[] {
                                "android.app.IActivityManager", "android.app.ActivityManager"
                            })
                        sources.put(
                                owner,
                                sources.get(owner)
                                        .replace(
                                                "void removeContentProviderExternalAsUser(",
                                                "int removeContentProviderExternalAsUser("));
                    sources.put(
                            "android.app.ActivityManager",
                            sources.get("android.app.ActivityManager")
                                    .replace(
                                            "fixture.Model.release(n,u,t);}",
                                            "fixture.Model.release(n,u,t);return 0;}"));
                }
                if ("authority-call".equals(mutation))
                    for (String owner :
                            new String[] {"android.content.IContentProvider", "fixture.Provider"})
                        sources.put(
                                owner,
                                sources.get(owner)
                                        .replace(
                                                "String p,String attribution,String authority,",
                                                "String p,String authority,")
                                        .replace(
                                                "if(attribution!=null)throw new"
                                                        + " AssertionError(\"attribution\");",
                                                ""));
                ArrayList<String> command =
                        new ArrayList<>(
                                Arrays.asList(
                                        Paths.get(System.getProperty("java.home"), "bin", "javac")
                                                .toString(),
                                        "-encoding",
                                        "UTF-8",
                                        "-d",
                                        root.toString()));
                for (Map.Entry<String, String> item : sources.entrySet()) {
                    Path file = root.resolve(item.getKey().replace('.', '/') + ".java");
                    Files.createDirectories(file.getParent());
                    Files.write(file, item.getValue().getBytes(StandardCharsets.UTF_8));
                    command.add(file.toString());
                }
                Path log = root.resolve("javac.log");
                compiler =
                        new ProcessBuilder(command)
                                .redirectErrorStream(true)
                                .redirectOutput(log.toFile())
                                .start();
                assertTrue(compiler.waitFor(30, TimeUnit.SECONDS), "Fixture javac timed out");
                assertEquals(
                        0,
                        compiler.exitValue(),
                        new String(Files.readAllBytes(log), StandardCharsets.UTF_8));
                final ClassLoader parent = getClass().getClassLoader();
                loader =
                        new ClassLoader(parent) {
                            @Override
                            protected Class<?> loadClass(String name, boolean resolve)
                                    throws ClassNotFoundException {
                                boolean production =
                                        name.equals(I18nRuNoneCleanup.class.getName())
                                                || name.startsWith(
                                                        I18nRuNoneCleanup.class.getName() + "$");
                                boolean fixture =
                                        sources.containsKey(name)
                                                || name.startsWith("fixture.")
                                                || name.startsWith("android.app.ActivityManager$");
                                if (!production && !fixture) return super.loadClass(name, resolve);
                                synchronized (this) {
                                    Class<?> value = findLoadedClass(name);
                                    if (value == null) {
                                        try {
                                            byte[] bytes;
                                            String resource = name.replace('.', '/') + ".class";
                                            if (fixture)
                                                bytes = Files.readAllBytes(root.resolve(resource));
                                            else {
                                                try (InputStream input =
                                                        parent.getResourceAsStream(resource)) {
                                                    if (input == null)
                                                        throw new ClassNotFoundException(name);
                                                    bytes = input.readAllBytes();
                                                }
                                            }
                                            value = defineClass(name, bytes, 0, bytes.length);
                                        } catch (Exception failure) {
                                            throw new ClassNotFoundException(name, failure);
                                        }
                                    }
                                    if (resolve) resolveClass(value);
                                    return value;
                                }
                            }
                        };
                model = loader.loadClass("fixture.Model");
                cleanup = loader.loadClass(I18nRuNoneCleanup.class.getName());
            } catch (Throwable failure) {
                close();
                throw failure;
            }
        }

        JSONObject run() throws Exception {
            Class<?> platform = loader.loadClass(cleanup.getName() + "$AndroidPlatform");
            Constructor<?> constructor = platform.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object instance = constructor.newInstance();
            Method run =
                    cleanup.getDeclaredMethod(
                            "run", loader.loadClass(cleanup.getName() + "$Platform"), long.class);
            run.setAccessible(true);
            Object result = run.invoke(null, instance, 400L);
            Method json = result.getClass().getDeclaredMethod("json");
            json.setAccessible(true);
            return new JSONObject((String) json.invoke(result));
        }

        int count(String name) throws Exception {
            return model.getField(name).getInt(null);
        }

        void set(String name, boolean value) throws Exception {
            model.getField(name).setBoolean(null, value);
        }

        void setInt(String name, int value) throws Exception {
            model.getField(name).setInt(null, value);
        }

        void setString(String name, String value) throws Exception {
            model.getField(name).set(null, value);
        }

        @Override
        public void close() throws Exception {
            if (compiler != null && compiler.isAlive()) {
                compiler.destroyForcibly();
                if (!compiler.waitFor(10, TimeUnit.SECONDS))
                    throw new IllegalStateException("Owned fixture compiler did not exit");
            }
            if (root == null || !Files.exists(root)) return;
            ArrayList<Path> paths = new ArrayList<>();
            try (java.util.stream.Stream<Path> stream = Files.walk(root)) {
                java.util.Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) paths.add(iterator.next());
            }
            paths.sort(Comparator.reverseOrder());
            for (Path path : paths) Files.delete(path);
        }
    }

    private static Map<String, String> sources(boolean modern) {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("android.os.IBinder", "package android.os; public interface IBinder {}");
        sources.put(
                "android.os.Binder",
                "package android.os; public class Binder implements IBinder {}");
        sources.put(
                "android.os.Bundle",
                "package android.os; public class Bundle { private final"
                    + " java.util.Map<String,Object> values=new java.util.HashMap<>();public void"
                    + " putInt(String k,int v){values.put(k,v);}public void putString(String"
                    + " k,String v){values.put(k,v);}public boolean containsKey(String k){return"
                    + " values.containsKey(k);}public Object get(String k){return values.get(k);}"
                    + " }");
        sources.put(
                "android.os.LocaleList",
                "package android.os; public class LocaleList {private final String tags;public"
                    + " LocaleList(java.util.Locale..."
                    + " values){tags=values[0].toLanguageTag();}public LocaleList(String"
                    + " v){tags=v;}public boolean isEmpty(){return tags.isEmpty();}public String"
                    + " toLanguageTags(){return tags;} }");
        sources.put(
                "android.content.res.Configuration",
                "package android.content.res; public class Configuration {public boolean"
                    + " userSetLocale;private android.os.LocaleList locales=new"
                    + " android.os.LocaleList(fixture.Model.actual);public Configuration(){}public"
                    + " Configuration(Configuration value){locales=value.locales;}public"
                    + " android.os.LocaleList getLocales(){return locales;}public void"
                    + " setLocales(android.os.LocaleList v){locales=v;} }");
        sources.put(
                "android.os.Looper",
                "package android.os; public class Looper {public static Looper"
                        + " getMainLooper(){return null;}public static Looper myLooper(){return"
                        + " null;}public static void prepareMainLooper(){} }");
        sources.put(
                "android.net.Uri",
                "package android.net; public class Uri {public static Uri parse(String v){return"
                        + " new Uri();} }");
        sources.put(
                "android.content.ContentResolver",
                "package android.content; public class ContentResolver {public android.os.Bundle"
                        + " call(android.net.Uri u,String m,String k,android.os.Bundle"
                        + " a){fixture.Model.regularCalls++;throw new SecurityException(\"Unable to"
                        + " find app for caller when getting content provider settings\");} }");
        sources.put(
                "android.content.Context",
                "package android.content; public class Context {public ContentResolver"
                        + " getContentResolver(){return new ContentResolver();} }");
        sources.put(
                "android.app.ActivityThread",
                "package android.app; public class ActivityThread {public static ActivityThread"
                    + " currentActivityThread(){return null;}public static ActivityThread"
                    + " systemMain(){fixture.Model.contextCalls++;return new"
                    + " ActivityThread();}public android.content.Context getSystemContext(){return"
                    + " new android.content.Context();} }");
        sources.put(
                "fixture.Model",
                "package fixture; public class Model {public static String"
                    + " actual=\"en-US,zh-CN\",persisted=actual;public static int"
                    + " user,expectedUser,regularCalls,externalCalls,releases,contextCalls,writes;public"
                    + " static boolean"
                    + " failAcquire,failCall,failRelease,malformed,missingProvider;public static"
                    + " android.os.IBinder token;public static android.app.ContentProviderHolder"
                    + " acquire(String authority,int user,android.os.IBinder"
                    + " value){if(!\"settings\".equals(authority)||user!=expectedUser||value==null||token!=null)throw"
                    + " new AssertionError(\"acquire"
                    + " identity\");externalCalls++;if(failAcquire)throw new"
                    + " SecurityException(\"acquire denied\");token=value;return new"
                    + " android.app.ContentProviderHolder(missingProvider?null:new"
                    + " Provider());}public static void release(String authority,int"
                    + " user,android.os.IBinder"
                    + " value){if(!\"settings\".equals(authority)||user!=expectedUser||value!=token)throw"
                    + " new AssertionError(\"release"
                    + " identity\");releases++;token=null;if(failRelease)throw new"
                    + " SecurityException(\"release denied\");}public static android.os.Bundle"
                    + " call(String pkg,String authority,String method,String key,android.os.Bundle"
                    + " args){"
                    + "if(!\"root\".equals(pkg)||!\"settings\".equals(authority)||!\"system_locales\".equals(key)||!Integer.valueOf(expectedUser).equals(args.get(\"_user\")))throw"
                    + " new AssertionError(\"call identity\");if(failCall)throw new"
                    + " SecurityException(\"provider denied\");android.os.Bundle reply=new"
                    + " android.os.Bundle();"
                    + "if(\"PUT_system\".equals(method)){writes++;persisted=(String)args.get(\"value\");}else"
                    + " if(!\"GET_system\".equals(method))throw new"
                    + " AssertionError(\"method\");if(!malformed)reply.putString(\"value\",persisted);return"
                    + " reply;} }");
        sources.put(
                "android.app.ContentProviderHolder",
                "package android.app; public class ContentProviderHolder {public"
                    + " android.content.IContentProvider provider;public"
                    + " ContentProviderHolder(android.content.IContentProvider v){provider=v;} }");
        sources.put(
                "android.app.IActivityManager",
                "package android.app; public interface IActivityManager"
                        + " {android.content.res.Configuration getConfiguration();void"
                        + " updatePersistentConfiguration(android.content.res.Configuration c);"
                        + (modern
                                ? "ContentProviderHolder getContentProviderExternal(String n,int"
                                        + " u,android.os.IBinder t,String tag);void"
                                        + " removeContentProviderExternalAsUser(String"
                                        + " n,android.os.IBinder t,int u);"
                                : "ContentProviderHolder getContentProviderExternal(String n,int"
                                      + " u,android.os.IBinder t);void"
                                      + " removeContentProviderExternal(String n,android.os.IBinder"
                                      + " t);")
                        + " }");
        sources.put(
                "android.app.ActivityManager",
                "package android.app; public class ActivityManager {public static IActivityManager"
                    + " getService(){return new Service();}public static int"
                    + " getCurrentUser(){return fixture.Model.user;} public static class Service"
                    + " implements IActivityManager {public android.content.res.Configuration"
                    + " getConfiguration(){return new android.content.res.Configuration();}public"
                    + " void updatePersistentConfiguration(android.content.res.Configuration"
                    + " c){fixture.Model.actual=c.getLocales().toLanguageTags();fixture.Model.persisted=fixture.Model.actual;}"
                        + (modern
                                ? "public ContentProviderHolder getContentProviderExternal(String"
                                        + " n,int u,android.os.IBinder t,String"
                                        + " tag){if(!\"voboost-none-cleanup\".equals(tag))throw new"
                                        + " AssertionError(\"tag\");return"
                                        + " fixture.Model.acquire(n,u,t);}public void"
                                        + " removeContentProviderExternalAsUser(String"
                                        + " n,android.os.IBinder t,int"
                                        + " u){fixture.Model.release(n,u,t);}"
                                : "public ContentProviderHolder getContentProviderExternal(String"
                                      + " n,int u,android.os.IBinder t){return"
                                      + " fixture.Model.acquire(n,u,t);}public void"
                                      + " removeContentProviderExternal(String n,android.os.IBinder"
                                      + " t){fixture.Model.release(n,0,t);}")
                        + " } }");
        sources.put(
                "android.content.IContentProvider",
                "package android.content; public interface IContentProvider {android.os.Bundle"
                        + " call("
                        + (modern ? "String p,String attribution,String authority," : "String p,")
                        + "String method,String key,android.os.Bundle args); }");
        sources.put(
                "fixture.Provider",
                "package fixture; public class Provider implements android.content.IContentProvider"
                        + " {public android.os.Bundle call("
                        + (modern ? "String p,String attribution,String authority," : "String p,")
                        + "String method,String key,android.os.Bundle args){"
                        + (modern
                                ? "if(attribution!=null)throw new AssertionError(\"attribution\");"
                                : "")
                        + "return Model.call(p,"
                        + (modern ? "authority" : "\"settings\"")
                        + ",method,key,args);} }");
        return sources;
    }
}
