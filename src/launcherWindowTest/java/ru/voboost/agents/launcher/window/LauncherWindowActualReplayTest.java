package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.*;
import java.util.*;

import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.Rect;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Executes production replay/apply/restore bytecode over isolated functional Android fixtures. */
class LauncherWindowActualReplayTest {
    @Test
    void a9UpdatesAlreadyRunningRecordAndRestoresOwnedState() throws Exception {
        scenario(28);
    }

    @Test
    void a11UpdatesAlreadyRunningRecordAndRestoresOwnedState() throws Exception {
        scenario(30);
    }

    @Test
    void a9PreservesApplicationLocaleWhenSystemChinese() throws Exception {
        scenario(28, Locale.SIMPLIFIED_CHINESE);
    }

    @Test
    void a11PreservesApplicationLocaleWhenSystemChinese() throws Exception {
        scenario(30, Locale.SIMPLIFIED_CHINESE);
    }

    private void scenario(int sdk) throws Exception {
        scenario(sdk, Locale.ENGLISH);
    }

    private void scenario(int sdk, Locale selected) throws Exception {
        LauncherWindowAgent agent = new LauncherWindowAgent();
        Owner owner = new Owner();
        owner.requiredLock = sdk == 28 ? owner : owner.mGlobalLock;
        Record user = new Record(owner, "org.example.player", 10001, 0);
        Record system = new Record(owner, "com.qinggan.system", 1000, 1);
        owner.mRootWindowContainer = new Container(user, system);
        owner.mStackSupervisor = new Supervisor(owner.mRootWindowContainer);
        android.os.ServiceManager.owner = owner;
        set(agent, "contract", LauncherWindowContract.forSdk(sdk));
        set(agent, "activityRecord", Record.class);
        set(agent, "systemContext", new android.content.Context());
        bindField(agent, "service", Record.class, sdk == 28 ? "service" : "mAtmService");
        bind(agent, "globalConfiguration", Owner.class, "getGlobalConfiguration");
        bindField(agent, "appInfo", Record.class, "appInfo");
        bindField(agent, "activityInfo", Record.class, "info");
        bindField(agent, "windowController", Record.class, "mWindowContainerController");
        bind(agent, "parent", Record.class, "getParent");
        bind(
                agent,
                "update",
                Record.class,
                sdk == 28 ? "updateOverrideConfiguration" : "onConfigurationChanged",
                sdk == 28 ? new Class<?>[0] : new Class<?>[] {Configuration.class});
        bind(
                agent,
                "ensure",
                Record.class,
                "ensureActivityConfiguration",
                int.class,
                boolean.class);
        bind(
                agent,
                "override",
                Record.class,
                sdk == 28 ? "getOverrideConfiguration" : "getRequestedOverrideConfiguration");
        bind(agent, "configuration", Record.class, "getConfiguration");
        bind(
                agent,
                "applyOverride",
                Record.class,
                sdk == 28
                        ? "onOverrideConfigurationChanged"
                        : "onRequestedOverrideConfigurationChanged",
                Configuration.class);
        bind(agent, "displayId", Record.class, "getDisplayId");
        bind(agent, "getRequestedOrientation", Record.class, "getRequestedOrientation");
        bind(agent, "setRequestedOrientation", Record.class, "setRequestedOrientation", int.class);
        bindField(agent, "infoOrientation", ActivityInfo.class, "screenOrientation");
        bindField(agent, "windowConfiguration", Configuration.class, "windowConfiguration");
        bind(agent, "getBounds", android.app.WindowConfiguration.class, "getBounds");
        bind(agent, "setBounds", android.app.WindowConfiguration.class, "setBounds", Rect.class);
        bind(agent, "getAppBounds", android.app.WindowConfiguration.class, "getAppBounds");
        bind(
                agent,
                "setAppBounds",
                android.app.WindowConfiguration.class,
                "setAppBounds",
                Rect.class);
        agent.onConfigChanged(config(160, null));
        assertEquals(160, user.client.densityDpi);
        assertEquals(1, user.ensures);
        assertEquals(0, system.ensures);
        assertEquals(2, user.client.orientation);
        assertEquals(new Rect(140, 50, 1920, 720), user.client.windowConfiguration.getAppBounds());
        agent.onConfigChanged(config(240, null));
        assertEquals(240, user.client.densityDpi);
        assertEquals(3, user.ensures);
        assertEquals(Integer.valueOf(200), user.writes.get(user.writes.size() - 2));
        assertEquals(1186, user.client.screenWidthDp);
        assertEquals(446, user.client.screenHeightDp);
        owner.selected.setLocale(selected);
        agent.onConfigChanged(config(210, "fullscreen"));
        assertEquals(300, user.client.densityDpi);
        assertEquals(new Rect(0, 0, 1920, 720), user.client.windowConfiguration.getAppBounds());
        assertEquals(
                "en",
                user.client.getLocales().get(0).toLanguageTag(),
                "A non-Russian system locale does not overwrite application locale");
        assertEquals(0, system.ensures);
        JSONObject local = new JSONObject(config(300, "left-inset").raw());
        local.getJSONObject("appPreferences")
                .getJSONObject(
                        ru.voboost.agents.launcher.apps.LauncherAppsIdentity.user(
                                0, "org.example.player"))
                .put("densityDpi", 210);
        agent.onConfigChanged(new AgentConfig(local, true));
        assertEquals(210, user.client.densityDpi);
        assertEquals(new Rect(140, 0, 1920, 720), user.client.windowConfiguration.getAppBounds());
        assertEquals("en", user.client.getLocales().get(0).toLanguageTag());
        Method apply = LauncherWindowAgent.class.getDeclaredMethod("apply", Object.class);
        apply.setAccessible(true);
        AgentContext context = AgentContext.create("launcher", new JSONObject());
        HookMethod delivery = agent.configurationDeliveryHook(context);
        HookMethod attach = agent.configurationAttachHook(context);
        for (boolean russianEnabled : new boolean[] {false, true, false, true}) {
            agent.onConfigChanged(
                    new AgentConfig(
                            new JSONObject(config(210, "fullscreen").raw())
                                    .put("i18nRuEnabled", russianEnabled),
                            true));
            for (Locale language :
                    Arrays.asList(new Locale("ru", "RU"), Locale.UK, Locale.SIMPLIFIED_CHINESE)) {
                android.os.LocaleList selectedLocales =
                        new android.os.LocaleList(language, Locale.JAPANESE);
                owner.selected.setLocales(selectedLocales);
                Record launched = new Record(owner, "org.example.next", 10002, 0);
                launch(attach, launched);
                android.os.LocaleList expected =
                        russianEnabled && "ru".equals(language.getLanguage())
                                ? selectedLocales
                                : new android.os.LocaleList(Locale.ENGLISH);
                assertEquals(expected, launched.client.getLocales());
                deliver(delivery, user);
                assertEquals(
                        expected,
                        user.client.getLocales(),
                        "A reused record restores only its owned locale");
                assertEquals(
                        selectedLocales, owner.selected.getLocales(), "Global locale stays intact");
            }
        }
        owner.selected.setLocale(new Locale("ru", "RU"));
        agent.onConfigChanged(
                new AgentConfig(
                        new JSONObject(config(210, "fullscreen").raw()).put("i18nRuEnabled", true),
                        true));
        user.value.setLocale(Locale.JAPANESE);
        agent.onConfigChanged(
                new AgentConfig(
                        new JSONObject(config(210, "fullscreen").raw()).put("i18nRuEnabled", false),
                        true));
        assertEquals(
                "ja",
                user.client.getLocales().toLanguageTags(),
                "Disable preserves a later external write");
        user.value.setLocale(Locale.ENGLISH);
        String originalIdentity =
                "o.aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        JSONObject originalConfig = new JSONObject(config(160, null).raw());
        originalConfig.put(
                "appPreferences",
                new JSONObject()
                        .put(
                                originalIdentity,
                                new JSONObject()
                                        .put("densityDpi", 240)
                                        .put("displayMode", "fullscreen")));
        originalConfig.put(
                "originalBindings",
                new JSONObject()
                        .put("0:org.example.stock", originalIdentity)
                        .put("0:com.qinggan.app.launcher", originalIdentity));
        agent.onConfigChanged(new AgentConfig(originalConfig, true));
        Record originalApp = new Record(owner, "org.example.stock", 1000, 1);
        deliver(delivery, originalApp);
        assertEquals("en", originalApp.client.getLocales().toLanguageTags());
        assertEquals(1, originalApp.client.orientation, "Original apps retain native orientation");
        Record launcher = new Record(owner, "com.qinggan.app.launcher", 1000, 1);
        deliver(delivery, launcher);
        assertEquals("en", launcher.client.getLocales().toLanguageTags());
        assertTrue(launcher.writes.isEmpty(), "Bindings cannot admit the launcher itself");
        Record detached = new Record(owner, "org.example.detached", 10004, 0);
        detached.mWindowContainerController = null;
        detached.attached = false;
        int detachedReads = owner.reads;
        deliver(delivery, detached);
        assertTrue(detached.writes.isEmpty());
        assertEquals(detachedReads, owner.reads, "Detached callbacks do not read system locale");
        Record rejecting = new Record(owner, "org.example.reject", 10003, 0);
        agent.onConfigChanged(
                new AgentConfig(
                        new JSONObject(config(160, null).raw()).put("i18nRuEnabled", true), true));
        rejecting.rejectLocales = true;
        Configuration rejectedBefore = new Configuration(rejecting.value);
        InvocationTargetException rejected =
                assertThrows(
                        InvocationTargetException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                apply.invoke(agent, rejecting);
                            }
                        });
        assertEquals("launcher-window-config-readback-mismatch", rejected.getCause().getMessage());
        assertEquals(rejectedBefore, rejecting.value, "A rejected locale write must roll back");
        owner.selected.setLocales(new android.os.LocaleList());
        apply.invoke(agent, user);
        assertEquals(
                "en",
                user.value.getLocales().toLanguageTags(),
                "An empty system locale releases the owned override");
        Configuration beforeFailure = new Configuration(user.value);
        owner.unavailable = true;
        apply.invoke(agent, user);
        assertEquals(beforeFailure, user.value, "A null read must not publish a fallback");
        owner.unavailable = false;
        agent.onConfigChanged(new AgentConfig(new JSONObject(), false));
        assertEquals(200, user.client.densityDpi);
        assertEquals(1, user.client.orientation);
        assertEquals("en", user.client.getLocales().get(0).toLanguageTag());
        assertEquals(new Rect(0, 0, 1920, 720), user.client.windowConfiguration.getAppBounds());
        assertEquals(1, user.requested);
        assertEquals(0, system.writes.size());
        assertSame(user, owner.mRootWindowContainer.children.get(0));
        int reads = owner.reads;
        deliver(delivery, user);
        assertEquals(reads, owner.reads, "Disabled callbacks cannot read or apply locale");
        agent.stop();
    }

    private static void deliver(HookMethod hook, final Record record) throws Exception {
        try {
            hook.dispatchBefore(new Call(record, 0, false, false));
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
        record.ensureActivityConfiguration(0, false, false);
    }

    private static void launch(HookMethod hook, Record record) {
        Object process = new Object();
        record.setProcess(process);
        try {
            hook.dispatchAfter(new Call(record, process));
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
        record.client = new Configuration(record.getConfiguration());
    }

    private static class Call implements HookParam {
        private final Record record;
        private final Object[] arguments;

        Call(Record record, Object... arguments) {
            this.record = record;
            this.arguments = new Object[arguments.length + 1];
            this.arguments[0] = record;
            System.arraycopy(arguments, 0, this.arguments, 1, arguments.length);
        }

        public Object thiz() {
            return record;
        }

        public Object[] args() {
            return arguments;
        }

        public Object result() {
            return null;
        }

        public void setResult(Object result) {
            throw new AssertionError("No launch short circuit");
        }

        public Throwable throwable() {
            return null;
        }

        public void setThrowable(Throwable error) {
            throw new AssertionError(error);
        }

        public Object invokeOriginal(Object... args) {
            throw new AssertionError("No nested launch");
        }
    }

    private static AgentConfig config(int global, String mode) throws Exception {
        JSONObject root =
                new JSONObject()
                        .put("schemaVersion", 2)
                        .put("enabled", true)
                        .put("itemVisibility", new JSONObject())
                        .put("densityDpi", global);
        if (mode != null)
            root.put(
                    "appPreferences",
                    new JSONObject()
                            .put(
                                    ru.voboost.agents.launcher.apps.LauncherAppsIdentity.user(
                                            0, "org.example.player"),
                                    new JSONObject()
                                            .put("densityDpi", 300)
                                            .put("displayMode", mode)));
        return new AgentConfig(root, true);
    }

    private static void set(Object a, String n, Object v) throws Exception {
        Field f = LauncherWindowAgent.class.getDeclaredField(n);
        f.setAccessible(true);
        f.set(a, v);
    }

    private static void bindField(Object a, String n, Class<?> c, String f) throws Exception {
        set(a, n, c.getField(f));
    }

    private static void bind(Object a, String n, Class<?> c, String f, Class<?>... types)
            throws Exception {
        set(a, n, c.getMethod(f, types));
    }

    public static class Container {
        final List<Object> children;

        Container(Object... x) {
            children = Arrays.asList(x);
        }

        public int getChildCount() {
            return children.size();
        }

        public Object getChildAt(int i) {
            return children.get(i);
        }
    }

    public static class Displays {
        Object value;

        Displays(Object v) {
            value = v;
        }

        public int size() {
            return 1;
        }

        public Object valueAt(int i) {
            return value;
        }
    }

    public static class Supervisor {
        public Displays mActivityDisplays;

        Supervisor(Object r) {
            mActivityDisplays = new Displays(r);
        }
    }

    public static class Owner {
        public final Object mGlobalLock = new Object();
        public WM mWindowManager = new WM();
        public Container mRootWindowContainer;
        public Supervisor mStackSupervisor;
        public final Configuration selected = new Configuration();
        Object requiredLock;
        boolean unavailable;
        int reads;

        public Configuration getGlobalConfiguration() {
            assertTrue(Thread.holdsLock(requiredLock), "Read system locale under the Android lock");
            reads++;
            return unavailable ? null : selected;
        }
    }

    public static class WM {
        public Map<Integer, Window> mWindowMap = new LinkedHashMap<>();
        public Root mRoot = new Root();

        WM() {
            mWindowMap.put(1, new Window(2110, new Rect(0, 0, 140, 720)));
            mWindowMap.put(2, new Window(2118, new Rect(140, 0, 1920, 50)));
        }
    }

    public static class Root {
        public Display getDisplayContent(int id) {
            return new Display();
        }
    }

    public static class Display {
        public Info getDisplayInfo() {
            return new Info();
        }
    }

    public static class Info {
        public int logicalWidth = 1920, logicalHeight = 720;
    }

    public static class Attrs {
        public int type;

        Attrs(int t) {
            type = t;
        }
    }

    public static class Window {
        Attrs attrs;
        Rect frame;

        Window(int t, Rect r) {
            attrs = new Attrs(t);
            frame = r;
        }

        public int getDisplayId() {
            return 0;
        }

        public boolean isVisibleLw() {
            return true;
        }

        public Attrs getAttrs() {
            return attrs;
        }

        public Rect getFrameLw() {
            return frame;
        }
    }

    public static class Parent {
        public Configuration getConfiguration() {
            return new Configuration();
        }
    }

    public static class Record {
        public Owner service, mAtmService;
        public ApplicationInfo appInfo = new ApplicationInfo();
        public ActivityInfo info = new ActivityInfo();
        public Object mWindowContainerController = new Object();
        Configuration value = new Configuration(), client;
        int requested = 1, ensures;
        boolean rejectLocales;
        boolean attached = true;
        final List<Integer> writes = new ArrayList<>();

        Record(Owner o, String pkg, int uid, int flags) {
            service = mAtmService = o;
            appInfo.packageName = pkg;
            appInfo.uid = uid;
            appInfo.flags = flags;
            info.applicationInfo = appInfo;
            info.packageName = info.processName = pkg;
            info.screenOrientation = 1;
            value.densityDpi = 200;
            value.orientation = 1;
            value.windowConfiguration.setBounds(new Rect(0, 0, 1920, 720));
            value.windowConfiguration.setAppBounds(new Rect(0, 0, 1920, 720));
        }

        public Parent getParent() {
            return attached ? new Parent() : null;
        }

        public void setProcess(Object process) {}

        public void updateOverrideConfiguration() {
            recompute();
        }

        public void onConfigurationChanged(Configuration c) {
            recompute();
        }

        private void recompute() {
            if (value.windowConfiguration.getBounds().isEmpty())
                value.windowConfiguration.setBounds(new Rect(0, 0, 1920, 720));
            if (value.windowConfiguration.getAppBounds() == null)
                value.windowConfiguration.setAppBounds(new Rect(0, 0, 1920, 720));
        }

        public boolean ensureActivityConfiguration(int c, boolean p) {
            return ensureActivityConfiguration(c, p, false);
        }

        public boolean ensureActivityConfiguration(int c, boolean p, boolean ignoreVisibility) {
            ensures++;
            client = new Configuration(value);
            return true;
        }

        public Configuration getOverrideConfiguration() {
            return value;
        }

        public Configuration getRequestedOverrideConfiguration() {
            return value;
        }

        public Configuration getConfiguration() {
            return value;
        }

        public void onOverrideConfigurationChanged(Configuration c) {
            android.os.LocaleList oldLocales = value.getLocales();
            value = new Configuration(c);
            if (rejectLocales) value.setLocales(oldLocales);
            writes.add(c.densityDpi);
        }

        public void onRequestedOverrideConfigurationChanged(Configuration c) {
            onOverrideConfigurationChanged(c);
        }

        public int getDisplayId() {
            return 0;
        }

        public int getRequestedOrientation() {
            return requested;
        }

        public void setRequestedOrientation(int v) {
            requested = v;
        }
    }
}
