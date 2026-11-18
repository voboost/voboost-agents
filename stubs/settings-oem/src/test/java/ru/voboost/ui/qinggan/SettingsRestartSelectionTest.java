package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import java.lang.reflect.*;
import java.util.*;
import java.time.Duration;
import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowProcess;
import org.robolectric.shadows.ShadowSystemClock;
import ru.voboost.agents.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
@LooperMode(LooperMode.Mode.PAUSED)
public final class SettingsRestartSelectionTest {
    private static final String GENERATION = String.join("", Collections.nCopies(64, "a"));
    private Context context;

    public static class Owner extends Activity {
        @Override public int getTaskId() { return 167; }
        public RadioGroup radioGroup;
        public int lastClickTabId;
        public int currentMenuItemClick;
        public String openedTag;
        @Override protected void onCreate(Bundle state) { super.onCreate(state); radioGroup = new RadioGroup(this); setContentView(radioGroup); }
        public void changeOrCreateFragment(String tag) { openedTag = tag; }
    }

    private final class Host {
        final Owner owner = Robolectric.buildActivity(Owner.class).setup().get();
        final RadioButton network = new RadioButton(owner), voboost = new RadioButton(owner);
        final HookSetting hook;
        Host(Intent intent) throws Exception {
            network.setId(android.R.id.button1); voboost.setId(android.R.id.button2);
            owner.radioGroup.addView(network); owner.radioGroup.addView(voboost);
            owner.radioGroup.check(network.getId()); owner.lastClickTabId = owner.currentMenuItemClick = network.getId();
            owner.setIntent(intent == null ? new Intent().setComponent(owner.getComponentName()) : intent);
            Constructor<HookSetting> constructor = HookSetting.class.getDeclaredConstructor(HookEngine.class); constructor.setAccessible(true);
            hook = constructor.newInstance((Object) null);
            set(hook, "activity", owner); set(hook, "running", true); set(hook, "appContext", context);
            set(hook, "radioGroupField", Owner.class.getField("radioGroup"));
            set(hook, "lastClickTabIdField", Owner.class.getField("lastClickTabId"));
            set(hook, "currentMenuItemClickField", Owner.class.getField("currentMenuItemClick"));
            set(hook, "changeFragmentMethod", Owner.class.getMethod("changeOrCreateFragment", String.class));
            @SuppressWarnings("unchecked") Map<String, android.view.View> buttons = (Map<String, android.view.View>) field("buttons").get(hook);
            buttons.put("voboost", voboost);
        }
        void select() throws Exception { owner.radioGroup.check(voboost.getId()); call(hook, "changeTab", new Class<?>[] {String.class}, "voboost"); }
        void restore() throws Exception { call(hook, "restoreRestartSelection", new Class<?>[0]); }
    }

    @Before public void before() throws Exception {
        context = RuntimeEnvironment.getApplication(); ShadowProcess.setPid(4332);
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 7);
        AgentEntry.registerGeneration(GENERATION, GENERATION); profile("interface");
    }
    @After public void after() { AgentProfileState.clear(); }

    @Test public void freshProcessRestoresRadioNativeFieldsAndConsumesHintOnce() throws Exception {
        Host old = new Host(null); old.select();
        Intent restart = new Intent(old.owner.getIntent());
        Bundle hint = old.hook.captureRestartState(restart.getComponent()); assertNotNull(hint);
        restart.putExtra(SettingsRestartSelection.KEY, hint); old.hook.close();
        ShadowProcess.setPid(4333); Host fresh = new Host(restart); fresh.restore();
        assertTrue(fresh.voboost.isChecked()); assertEquals("voboost", fresh.owner.openedTag);
        assertEquals(fresh.voboost.getId(), fresh.owner.lastClickTabId);
        assertEquals(fresh.owner.lastClickTabId, fresh.owner.currentMenuItemClick);
        assertFalse(restart.hasExtra(SettingsRestartSelection.KEY));
        fresh.owner.radioGroup.check(fresh.network.getId()); fresh.owner.lastClickTabId = fresh.owner.currentMenuItemClick = fresh.network.getId();
        fresh.restore(); assertTrue(fresh.network.isChecked()); fresh.hook.close();
    }

    public static final class Record {
        public Activity activity;
        public Intent intent;
        Record(Activity activity, Intent intent) { this.activity = activity; this.intent = intent; }
    }

    private android.app.ActivityManager.AppTask task(Host host, int id, ComponentName component) {
        android.app.ActivityManager.RecentTaskInfo info = new android.app.ActivityManager.RecentTaskInfo();
        info.id = id; info.baseIntent = new Intent().setComponent(component); info.topActivity = component;
        android.app.ActivityManager.AppTask task = org.robolectric.shadows.ShadowAppTask.newInstance();
        Shadows.shadowOf(task).setTaskInfo(info);
        return task;
    }

    private void tasks(android.app.ActivityManager.AppTask... tasks) {
        android.app.ActivityManager manager = (android.app.ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        Shadows.shadowOf(manager).setAppTasks(Arrays.asList(tasks));
    }

    private Intent received(Host old) throws Exception {
        old.select(); Intent intent = new Intent().setComponent(old.owner.getComponentName()).putExtra("stock-extra", "retained");
        intent.putExtra(SettingsRestartSelection.KEY, old.hook.captureRestartState(intent.getComponent()));
        return intent;
    }

    @Test public void clearedActivityIntentRestoresFromMatchingFrameworkRecord() throws Exception {
        Host old = new Host(null); Intent launch = received(old); old.hook.close();
        ShadowProcess.setPid(4333); Host fresh = new Host(launch);
        Record record = new Record(fresh.owner, launch);
        fresh.owner.setIntent(new Intent()); // Actual OEM checkFromHUI behavior.
        android.app.ActivityManager.AppTask own = task(fresh, 167, fresh.owner.getComponentName()); tasks(own);
        call(fresh.hook, "rememberRestartRecord", new Class<?>[] {Object.class, Object.class}, record, fresh.owner);
        fresh.restore();
        assertTrue(fresh.voboost.isChecked()); assertEquals("voboost", fresh.owner.openedTag);
        assertTrue(Shadows.shadowOf(own).hasMovedToFront());
        assertFalse(launch.hasExtra(SettingsRestartSelection.KEY)); assertEquals("retained", launch.getStringExtra("stock-extra"));
        assertNull(fresh.owner.getIntent().getComponent());
        fresh.owner.radioGroup.check(fresh.network.getId()); fresh.restore(); assertTrue(fresh.network.isChecked());
        fresh.hook.close();
    }

    @Test public void incomingIntentTransfersOnlyOwnHintAndCloseClearsIt() throws Exception {
        Host old = new Host(null); Intent incoming = received(old); old.hook.close();
        ShadowProcess.setPid(4333); Host fresh = new Host(null); tasks();
        call(fresh.hook, "rememberRestartIntent", new Class<?>[] {Object.class, Intent.class, String.class}, fresh.owner, incoming, "new-intent");
        assertFalse(incoming.hasExtra(SettingsRestartSelection.KEY)); assertEquals("retained", incoming.getStringExtra("stock-extra"));
        fresh.restore(); assertTrue(fresh.voboost.isChecked()); fresh.hook.close();
        assertNull(field("restartIntent").get(fresh.hook)); assertNull(field("restartIntentOwner").get(fresh.hook));
    }

    @Test public void foregroundRestoreRejectsMissingAmbiguousAndForeignTasks() throws Exception {
        for (String kind : new String[] {"missing", "ambiguous", "foreign", "foreign-record"}) {
            ShadowProcess.setPid(4332); Host old = new Host(null); Intent incoming = received(old); old.hook.close();
            ShadowProcess.setPid(4333); Host fresh = new Host(null);
            android.app.ActivityManager.AppTask own = task(fresh, 167, fresh.owner.getComponentName());
            android.app.ActivityManager.AppTask foreign = task(fresh, 167, new ComponentName("foreign", "foreign.Activity"));
            if (kind.equals("ambiguous")) tasks(own, task(fresh, 167, fresh.owner.getComponentName()));
            else if (kind.equals("foreign")) tasks(foreign); else tasks();
            if (kind.equals("foreign-record")) {
                call(fresh.hook, "rememberRestartRecord", new Class<?>[] {Object.class, Object.class}, new Record(old.owner, incoming), fresh.owner);
            } else {
                call(fresh.hook, "rememberRestartIntent", new Class<?>[] {Object.class, Intent.class, String.class}, fresh.owner, incoming, "new-intent");
            }
            fresh.restore(); assertFalse(Shadows.shadowOf(own).hasMovedToFront()); assertFalse(Shadows.shadowOf(foreign).hasMovedToFront());
            assertEquals(!kind.equals("foreign-record"), fresh.voboost.isChecked()); fresh.hook.close();
        }
    }

    @Test public void resumeReconcilesAcceptedSelectionOnceAndHonorsUserAndLifecycleCancellation() throws Exception {
        for (String boundary : new String[] {"resume", "late-attach", "field-reset", "late-attach-field-reset", "stock", "stock-stale-fields", "hidden", "none", "close"}) {
            ShadowProcess.setPid(4332); Host old = new Host(null); Intent incoming = received(old); old.hook.close();
            ShadowProcess.setPid(4333); Host fresh = new Host(incoming); tasks(); fresh.restore();
            assertEquals("voboost", fresh.owner.openedTag);
            fresh.owner.openedTag = "network"; // OEM lifecycle changed content after early selection.
            if (boundary.endsWith("field-reset")) {
                // OEM lifecycle fields can change without another radio selection.
                fresh.owner.lastClickTabId = fresh.owner.currentMenuItemClick = fresh.network.getId();
                assertTrue(boundary, fresh.voboost.isChecked());
                assertEquals(boundary, fresh.voboost.getId(), fresh.owner.radioGroup.getCheckedRadioButtonId());
            } else if (boundary.equals("stock") || boundary.equals("stock-stale-fields")) {
                fresh.owner.radioGroup.check(fresh.network.getId());
                if (boundary.equals("stock"))
                    fresh.owner.lastClickTabId = fresh.owner.currentMenuItemClick = fresh.network.getId();
                else
                    assertEquals(boundary, fresh.voboost.getId(), fresh.owner.lastClickTabId);
                assertFalse(boundary, fresh.voboost.isChecked());
            } else if (boundary.equals("hidden") || boundary.equals("none")) profile(boundary);
            else if (boundary.equals("close")) fresh.hook.close();
            if (!boundary.startsWith("late-attach"))
                call(fresh.hook, "scheduleRestartSelection", new Class<?>[] {Object.class}, fresh.owner);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            boolean resumes = boundary.equals("resume") || boundary.startsWith("late-attach") || boundary.equals("field-reset");
            assertEquals(boundary, resumes ? "voboost" : "network", fresh.owner.openedTag);
            if (resumes) {
                assertTrue(boundary, fresh.voboost.isChecked());
                assertEquals(boundary, fresh.voboost.getId(), fresh.owner.lastClickTabId);
                assertEquals(boundary, fresh.voboost.getId(), fresh.owner.currentMenuItemClick);
            } else if (boundary.startsWith("stock")) {
                assertTrue(boundary, fresh.network.isChecked());
                assertEquals(boundary, fresh.network.getId(), fresh.owner.radioGroup.getCheckedRadioButtonId());
            }
            assertNull(boundary, field("restartResumeOwner").get(fresh.hook));
            assertNull(boundary, field("restartResumeSelection").get(fresh.hook));
            fresh.owner.openedTag = "network";
            call(fresh.hook, "scheduleRestartSelection", new Class<?>[] {Object.class}, fresh.owner);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals("network", fresh.owner.openedTag);
            fresh.hook.close(); profile("interface");
        }
    }

    @Test public void bootGenerationPidAgeAndStartupBoundariesDiscardHints() throws Exception {
        ComponentName target = new ComponentName(context.getPackageName(), Owner.class.getName());
        for (String boundary : new String[] {"boot", "generation", "pid", "age", "hidden", "none"}) {
            ShadowProcess.setPid(4332); Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 7);
            Bundle hint = SettingsRestartSelection.capture(context, target, "voboost", "interface", GENERATION); assertNotNull(hint);
            ShadowProcess.setPid(boundary.equals("pid") ? 4332 : 4333);
            String mode = boundary.equals("hidden") || boundary.equals("none") ? boundary : "interface";
            String generation = boundary.equals("generation") ? String.join("", Collections.nCopies(64, "b")) : GENERATION;
            if (boundary.equals("boot")) Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 8);
            if (boundary.equals("age")) ShadowSystemClock.advanceBy(Duration.ofSeconds(31));
            Intent intent = new Intent().setComponent(target).putExtra(SettingsRestartSelection.KEY, hint);
            assertNull(boundary, SettingsRestartSelection.take(context, intent, target, mode, generation, Collections.singleton("voboost")));
            assertFalse(intent.hasExtra(SettingsRestartSelection.KEY));
        }
    }

    @Test public void unknownMalformedAndStockHintsCannotSelectUi() throws Exception {
        Host host = new Host(null); assertNull(host.hook.captureRestartState(host.owner.getComponentName()));
        host.select(); host.owner.radioGroup.check(host.network.getId()); host.owner.lastClickTabId = host.network.getId();
        call(host.hook, "selectedTabForReconcile", new Class<?>[0]);
        assertNull(host.hook.captureRestartState(host.owner.getComponentName()));
        host.select(); profile("hidden"); assertNull(host.hook.captureRestartState(host.owner.getComponentName()));
        profile("none"); assertNull(host.hook.captureRestartState(host.owner.getComponentName())); profile("interface");
        ComponentName target = host.owner.getComponentName();
        for (String kind : new String[] {"unknown", "malformed", "foreign-component", "extra-field", "outer-component"}) {
            ShadowProcess.setPid(4332); Bundle hint = SettingsRestartSelection.capture(context, target, "voboost", "interface", GENERATION);
            if (kind.equals("unknown")) hint.putString("tab", "unpublished");
            if (kind.equals("malformed")) hint.putString("pid", "bad");
            if (kind.equals("foreign-component")) hint.putString("component", "foreign/.Main");
            if (kind.equals("extra-field")) hint.putBoolean("startup", true);
            ShadowProcess.setPid(4333); Intent intent = new Intent().setComponent(target).putExtra(SettingsRestartSelection.KEY, hint);
            if (kind.equals("outer-component")) intent.setComponent(new ComponentName("foreign", "foreign.Main"));
            assertNull(SettingsRestartSelection.take(context, intent, target, "interface", GENERATION, Collections.singleton("voboost")));
        }
        host.hook.close(); assertNull(host.hook.captureRestartState(target));
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        assertNull(SettingsRestartSelection.capture(context, target, "voboost", "interface", GENERATION));
    }

    @Test public void captureDoesNotAcquireRenderingHostMonitor() throws Exception {
        Host host = new Host(null); host.select();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Bundle> value = new java.util.concurrent.atomic.AtomicReference<>();
        Thread reader = new Thread(() -> { value.set(host.hook.captureRestartState(host.owner.getComponentName())); done.countDown(); });
        try {
            synchronized (host.hook) { reader.start(); assertTrue(done.await(2, java.util.concurrent.TimeUnit.SECONDS)); }
            reader.join(2000); assertNotNull(value.get());
        } finally { reader.join(2000); host.hook.close(); }
    }

    private static void profile(String mode) throws Exception {
        Method create = AgentProfile.class.getDeclaredMethod("create", String.class, Map.class); create.setAccessible(true);
        AgentProfileState.publish((AgentProfile) create.invoke(null, mode, Collections.emptyMap()));
    }
    private static Field field(String name) throws Exception { Field f = HookSetting.class.getDeclaredField(name); f.setAccessible(true); return f; }
    private static void set(Object target, String name, Object value) throws Exception { field(name).set(target, value); }
    private static Object call(Object target, String name, Class<?>[] types, Object... values) throws Exception { Method m = HookSetting.class.getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(target, values); }
}
