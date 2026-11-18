package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** Executes exact production capture bytes against a bounded, disposable Android model. */
class AgentLauncherPageObservationCaptureTest {
    @Test
    void capturePreservesVisiblePageLabelsAndGeometry() throws Exception {
        try (Fixture f = new Fixture()) {
            JSONObject result = f.capture(0);
            assertEquals("observed", result.getString("outcome"));
            JSONObject value = result.getJSONObject("observation");
            assertEquals(12, value.getInt("firstPosition"));
            assertEquals(3, value.getInt("pageCount"));
            assertEquals(25, value.getInt("itemCount"));
            assertEquals(12, value.getJSONArray("items").getJSONObject(0).getInt("position"));
            assertEquals("中文", value.getJSONArray("items").getJSONObject(0).getString("label"));
            assertEquals(
                    "[10,20,110,120]",
                    value.getJSONArray("items").getJSONObject(0).getJSONArray("bounds").toString());
            assertEquals(2, f.bindings.get());
            assertEquals(0, f.integer("mutations"));
            f.set("main", false);
            assertEquals("observed", f.capture(0).getString("reason"));
        }
    }

    @Test
    void bindingRevocationBeforeAndAfterReadNeverPublishesAnObservation() throws Exception {
        try (Fixture f = new Fixture()) {
            assertUnavailable(f.capture(1), "binding-mismatch");
            assertEquals(0, f.integer("reads"));
            assertUnavailable(f.capture(2), "binding-mismatch");
            assertEquals(2, f.integer("reads"));
        }
    }

    @Test
    void refusesUnstableOrBusyLayoutAndDuplicatePositions() throws Exception {
        try (Fixture f = new Fixture()) {
            f.set("changing", true);
            assertUnavailable(f.capture(0), "unstable");
            f.set("changing", false);
            for (String flag :
                    Arrays.asList(
                            "scrolling",
                            "computing",
                            "layout",
                            "outerScrolling",
                            "duplicatePosition",
                            "invalidPosition",
                            "wrongPages")) {
                f.set(flag, true);
                assertUnavailable(f.capture(0), "unstable");
                f.set(flag, false);
            }
        }
    }

    @Test
    void rejectsMissingWrongOrAmbiguousActivityAndWindowIdentity() throws Exception {
        try (Fixture f = new Fixture()) {
            for (String flag :
                    Arrays.asList(
                            "noActivity",
                            "twoActivities",
                            "finishing",
                            "destroyed",
                            "noWindow",
                            "wrongWindow",
                            "detached",
                            "hidden",
                            "unfocused",
                            "wrongDisplay",
                            "noToken",
                            "zeroWidth")) {
                f.set(flag, true);
                assertUnavailable(f.capture(0), "no-activity");
                f.set(flag, false);
            }
            f.set("wrongPackage", true);
            assertUnavailable(f.capture(0), "wrong-process");
        }
    }

    @Test
    void rejectsAbsentOrAmbiguousGridAndUnboundedOrAmbiguousLabels() throws Exception {
        try (Fixture f = new Fixture()) {
            for (String flag :
                    Arrays.asList(
                            "missingGrid",
                            "duplicateGrid",
                            "wrongOuterPage",
                            "wrongManager",
                            "gridTokenMismatch")) {
                f.set(flag, true);
                assertUnavailable(f.capture(0), "no-grid");
                f.set(flag, false);
            }
            for (String flag :
                    Arrays.asList(
                            "tooManyChildren",
                            "missingLabel",
                            "duplicateLabel",
                            "longLabel",
                            "brokenAdapter")) {
                f.set(flag, true);
                assertUnavailable(f.capture(0), "capture-failed");
                f.set(flag, false);
            }
        }
    }

    @Test
    void expiredOrRejectedDispatchCannotReadOrMutateTheLauncher() throws Exception {
        try (Fixture f = new Fixture()) {
            f.set("expired", true);
            assertUnavailable(f.capture(0), "timeout");
            assertEquals(0, f.integer("reads"));
            assertEquals(0, f.bindings.get());
            f.set("expired", false);
            f.set("main", false);
            f.set("rejectPost", true);
            assertUnavailable(f.capture(0), "timeout");
            assertEquals(0, f.integer("reads"));
            assertEquals(0, f.integer("mutations"));
        }
    }

    private static void assertUnavailable(JSONObject result, String reason) throws Exception {
        assertEquals("unavailable", result.getString("outcome"));
        assertEquals(reason, result.getString("reason"));
        assertFalse(result.has("observation"));
    }

    private static final class Fixture implements AutoCloseable {
        final Path root;
        final ClassLoader loader;
        final Class<?> model, observation, binding, request;
        final AtomicInteger bindings = new AtomicInteger();
        Process compiler;

        Fixture() throws Exception {
            Path workspace = Paths.get(System.getProperty("user.dir"), "build", "test-fixtures");
            Files.createDirectories(workspace);
            root = Files.createTempDirectory(workspace, "launcher-observation-");
            try {
                Map<String, String> sources = sources();
                ArrayList<String> command = new ArrayList<>();
                command.add(Paths.get(System.getProperty("java.home"), "bin", "javac").toString());
                command.addAll(Arrays.asList("-encoding", "UTF-8", "-d", root.toString()));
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
                assertTrue(
                        compiler.waitFor(60, java.util.concurrent.TimeUnit.SECONDS),
                        "Fixture javac timed out");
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
                                boolean fixture =
                                        sources.containsKey(name)
                                                || name.equals("android.app.ActivityThread$Record")
                                                || name.equals(
                                                        "android.view.WindowManager$LayoutParams")
                                                || name.equals(
                                                        "com.qinggan.launcher.base.allapp.AllAppBarView$Adapter");
                                boolean production =
                                        name.equals("ru.voboost.agents.AgentContractFailures")
                                                || name.equals(
                                                        "ru.voboost.agents.AgentLauncherPageRequest")
                                                || name.equals(
                                                        "ru.voboost.agents.AgentLauncherPageObservation")
                                                || name.startsWith(
                                                        "ru.voboost.agents.AgentLauncherPageObservation$");
                                if (!fixture && !production) return super.loadClass(name, resolve);
                                synchronized (this) {
                                    Class<?> found = findLoadedClass(name);
                                    if (found == null) {
                                        try {
                                            byte[] bytes;
                                            if (fixture)
                                                bytes =
                                                        Files.readAllBytes(
                                                                root.resolve(
                                                                        name.replace('.', '/')
                                                                                + ".class"));
                                            else {
                                                try (InputStream input =
                                                        parent.getResourceAsStream(
                                                                name.replace('.', '/')
                                                                        + ".class")) {
                                                    if (input == null)
                                                        throw new ClassNotFoundException(name);
                                                    ByteArrayOutputStream output =
                                                            new ByteArrayOutputStream();
                                                    byte[] buffer = new byte[4096];
                                                    int count;
                                                    while ((count = input.read(buffer)) != -1)
                                                        output.write(buffer, 0, count);
                                                    bytes = output.toByteArray();
                                                }
                                            }
                                            found = defineClass(name, bytes, 0, bytes.length);
                                        } catch (Exception failure) {
                                            throw new ClassNotFoundException(name, failure);
                                        }
                                    }
                                    if (resolve) resolveClass(found);
                                    return found;
                                }
                            }
                        };
                model = loader.loadClass("fixture.Model");
                observation = loader.loadClass("ru.voboost.agents.AgentLauncherPageObservation");
                binding =
                        loader.loadClass("ru.voboost.agents.AgentLauncherPageObservation$Binding");
                request = loader.loadClass("ru.voboost.agents.AgentLauncherPageRequest");
            } catch (Throwable failure) {
                close();
                throw failure;
            }
        }

        void set(String name, boolean value) throws Exception {
            model.getField(name).setBoolean(null, value);
        }

        int integer(String name) throws Exception {
            return model.getField(name).getInt(null);
        }

        JSONObject capture(final int revokeOnCall) throws Exception {
            bindings.set(0);
            JSONObject command =
                    new JSONObject()
                            .put("requestId", "a".repeat(64))
                            .put("generationId", "runtime")
                            .put("catalogSha256", "b".repeat(64))
                            .put("documentGeneration", 1);
            Constructor<?> constructor = request.getDeclaredConstructor(JSONObject.class);
            constructor.setAccessible(true);
            Object parsed = constructor.newInstance(command);
            Object owner =
                    Proxy.newProxyInstance(
                            loader,
                            new Class<?>[] {binding},
                            new java.lang.reflect.InvocationHandler() {
                                public Object invoke(
                                        Object proxy, Method method, Object[] arguments) {
                                    return bindings.incrementAndGet() != revokeOnCall;
                                }
                            });
            Method capture = observation.getDeclaredMethod("capture", request, binding);
            capture.setAccessible(true);
            return new JSONObject((String) capture.invoke(null, parsed, owner));
        }

        public void close() throws Exception {
            if (compiler != null && compiler.isAlive()) {
                compiler.destroyForcibly();
                if (!compiler.waitFor(10, java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException(
                            "Owned fixture javac did not exit; preserving its files");
            }
            if (root == null || !Files.exists(root)) return;
            ArrayList<Path> paths = new ArrayList<>();
            try (java.util.stream.Stream<Path> stream = Files.walk(root)) {
                java.util.Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) paths.add(iterator.next());
            }
            paths.sort(java.util.Comparator.reverseOrder());
            for (Path path : paths) Files.delete(path);
        }
    }

    private static Map<String, String> sources() {
        Map<String, String> s = new LinkedHashMap<>();
        s.put(
                "fixture.Model",
                "package fixture; public class Model { public static boolean"
                    + " main=true,expired,rejectPost,changing,scrolling,computing,layout,outerScrolling,duplicatePosition,invalidPosition,wrongPages,noActivity,twoActivities,finishing,destroyed,noWindow,wrongWindow,detached,hidden,unfocused,wrongDisplay,noToken,zeroWidth,wrongPackage,missingGrid,duplicateGrid,wrongOuterPage,wrongManager,gridTokenMismatch,tooManyChildren,missingLabel,duplicateLabel,longLabel,brokenAdapter;"
                    + " public static int reads,mutations,clock; public static android.os.IBinder"
                    + " token=new android.os.Binder(); public static android.view.ViewGroup root(){"
                    + " android.view.ViewGroup v=new android.view.ViewGroup(); if(!missingGrid)"
                    + " v.children.add(new com.qinggan.launcher.base.allapp.AllAppBarView());"
                    + " if(duplicateGrid)v.children.add(new"
                    + " com.qinggan.launcher.base.allapp.AllAppBarView());v.children.add(new"
                    + " androidx.viewpager2.widget.ViewPager2());return v;} }");
        s.put("android.os.IBinder", "package android.os; public interface IBinder {}");
        s.put("android.os.Binder", "package android.os; public class Binder implements IBinder {}");
        s.put(
                "android.os.SystemClock",
                "package android.os; public class SystemClock {public static long"
                        + " elapsedRealtime(){return fixture.Model.expired ?"
                        + " (fixture.Model.clock++==0?0:2000):100;} }");
        s.put(
                "android.os.Looper",
                "package android.os; public class Looper {static final Looper MAIN=new Looper();"
                        + " public static Looper getMainLooper(){return MAIN;}public static Looper"
                        + " myLooper(){return fixture.Model.main?MAIN:null;} }");
        s.put(
                "android.os.Handler",
                "package android.os; public class Handler {public Handler(Looper l){} public"
                        + " boolean post(Runnable r){if(fixture.Model.rejectPost)return"
                        + " false;r.run();return true;} }");
        s.put("android.graphics.Rect", "package android.graphics; public class Rect {} ");
        s.put(
                "android.view.Display",
                "package android.view; public class Display {public int getDisplayId(){return"
                        + " fixture.Model.wrongDisplay?1:0;} }");
        s.put(
                "android.content.res.Resources",
                "package android.content.res; public class Resources {public String"
                        + " getResourceEntryName(int id){return"
                        + " id==1?\"all_app_view\":\"home_view_pager\";} }");
        s.put(
                "android.view.View",
                "package android.view; public class View {public static final int NO_ID=-1; public"
                    + " int getId(){return NO_ID;}public android.content.res.Resources"
                    + " getResources(){return new android.content.res.Resources();}public boolean"
                    + " isAttachedToWindow(){return !fixture.Model.detached;}public boolean"
                    + " isShown(){return !fixture.Model.hidden;}public android.os.IBinder"
                    + " getWindowToken(){return"
                    + " fixture.Model.noToken?null:fixture.Model.token;}public int"
                    + " getWidth(){return fixture.Model.zeroWidth?0:100;}public int"
                    + " getHeight(){return 100;}public Display getDisplay(){return new"
                    + " Display();}public boolean hasWindowFocus(){return"
                    + " !fixture.Model.unfocused;}public View getRootView(){return"
                    + " fixture.ModelHolder.root;}public boolean isLayoutRequested(){return"
                    + " fixture.Model.layout;}public boolean"
                    + " getGlobalVisibleRect(android.graphics.Rect r){return true;}public void"
                    + " getLocationOnScreen(int[] p){p[0]=10;p[1]=20;} }");
        s.put(
                "fixture.ModelHolder",
                "package fixture; public class ModelHolder {public static android.view.ViewGroup"
                        + " root;} ");
        s.put(
                "android.view.ViewGroup",
                "package android.view; public class ViewGroup extends View {public"
                        + " java.util.List<View> children=new java.util.ArrayList<>();public int"
                        + " getChildCount(){return children.size();}public View getChildAt(int"
                        + " i){return children.get(i);} }");
        s.put(
                "android.widget.TextView",
                "package android.widget; public class TextView extends android.view.View {public"
                        + " CharSequence getText(){return fixture.Model.longLabel?new String(new"
                        + " char[257]).replace((char)0,\"x\".charAt(0)):\"中文\";} }");
        s.put(
                "android.view.WindowManager",
                "package android.view; public interface WindowManager {public static class"
                        + " LayoutParams {public int type=1;} }");
        s.put(
                "android.view.Window",
                "package android.view; public class Window {public WindowManager.LayoutParams"
                    + " getAttributes(){WindowManager.LayoutParams p=new"
                    + " WindowManager.LayoutParams();p.type=fixture.Model.wrongWindow?2:1;return"
                    + " p;}public View peekDecorView(){return fixture.ModelHolder.root;} }");
        s.put(
                "android.app.Activity",
                "package android.app; public class Activity {public boolean isFinishing(){return"
                        + " fixture.Model.finishing;}public boolean isDestroyed(){return"
                        + " fixture.Model.destroyed;}public android.view.Window getWindow(){return"
                        + " fixture.Model.noWindow?null:new android.view.Window();}public String"
                        + " getPackageName(){return"
                        + " fixture.Model.wrongPackage?\"wrong\":\"com.qinggan.app.launcher\";} }");
        s.put(
                "com.qinggan.app.launcher.activity.MainActivity",
                "package com.qinggan.app.launcher.activity; public class MainActivity extends"
                        + " android.app.Activity {} ");
        s.put(
                "android.app.ActivityThread",
                "package android.app; public class ActivityThread {public"
                    + " java.util.Map<Object,Object> mActivities=new"
                    + " java.util.LinkedHashMap<>();public static class Record {public Activity"
                    + " activity=new com.qinggan.app.launcher.activity.MainActivity();}public"
                    + " static ActivityThread"
                    + " currentActivityThread(){fixture.Model.reads++;fixture.ModelHolder.root=fixture.Model.root();ActivityThread"
                    + " t=new ActivityThread();if(!fixture.Model.noActivity)t.mActivities.put(1,new"
                    + " Record());if(fixture.Model.twoActivities)t.mActivities.put(2,new"
                    + " Record());return t;} }");
        s.put(
                "androidx.viewpager2.widget.ViewPager2",
                "package androidx.viewpager2.widget; public class ViewPager2 extends"
                        + " android.view.View {public int getId(){return 2;}public int"
                        + " getCurrentItem(){return fixture.Model.wrongOuterPage?0:1;}public int"
                        + " getScrollState(){return fixture.Model.outerScrolling?1:0;} }");
        s.put(
                "com.qinggan.launcher.base.custom.PagerGridLayoutManager",
                "package com.qinggan.launcher.base.custom; public class PagerGridLayoutManager"
                    + " {public int getCurrentPageFirstPosition(){return 12;}public int"
                    + " getTotalPageCount(){return fixture.Model.wrongPages?2:3;}public int"
                    + " getOffsetX(){return fixture.Model.changing?fixture.Model.reads:1920;} }");
        s.put(
                "com.qinggan.launcher.base.allapp.AllAppBarView",
                "package com.qinggan.launcher.base.allapp; public class AllAppBarView extends"
                    + " android.view.ViewGroup {public AllAppBarView(){int"
                    + " count=fixture.Model.tooManyChildren?49:2;for(int"
                    + " i=0;i<count;i++){android.view.ViewGroup item=new"
                    + " android.view.ViewGroup();if(!fixture.Model.missingLabel)item.children.add(new"
                    + " android.widget.TextView());if(fixture.Model.duplicateLabel)item.children.add(new"
                    + " android.widget.TextView());children.add(item);}}public int getId(){return"
                    + " 1;}public android.os.IBinder getWindowToken(){return"
                    + " fixture.Model.gridTokenMismatch?new"
                    + " android.os.Binder():super.getWindowToken();}public Object"
                    + " getLayoutManager(){return fixture.Model.wrongManager?new Object():new"
                    + " com.qinggan.launcher.base.custom.PagerGridLayoutManager();}public int"
                    + " getScrollState(){return fixture.Model.scrolling?1:0;}public boolean"
                    + " isComputingLayout(){return fixture.Model.computing;}public static class"
                    + " Adapter {public int getItemCount(){return 25;}}public Object"
                    + " getAdapter(){return fixture.Model.brokenAdapter?null:new Adapter();}public"
                    + " int getChildAdapterPosition(android.view.View v){return"
                    + " fixture.Model.invalidPosition?-1:12+(fixture.Model.duplicatePosition?0:children.indexOf(v));}"
                    + " }");
        return s;
    }
}
