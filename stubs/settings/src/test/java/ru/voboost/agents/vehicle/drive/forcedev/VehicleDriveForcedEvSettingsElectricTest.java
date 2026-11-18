package ru.voboost.agents.vehicle.drive.forcedev;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.LooperMode;

import ru.voboost.agents.*;

@RunWith(RobolectricTestRunner.class)
public class VehicleDriveForcedEvSettingsElectricTest {
    public static final Object STATE = new Object();
    static volatile String status;
    static final AtomicInteger requests = new AtomicInteger();
    static final AtomicInteger cancellations = new AtomicInteger();
    static final AtomicInteger reads = new AtomicInteger();

    public static class Data {
        int mode;
        boolean force;

        public void mode(int v) {
            mode = v;
        }

        public void force(boolean v) {
            force = v;
        }
    }

    public static class Fragment {
        int picture;
        int shown;

        public void picture(int value) {
            picture = value;
        }

        public void show(View view) {
            shown++;
        }
    }

    public static class Tool {
        public static Tool instance = new Tool();

        public void readback(Object state) {
            assertSame(STATE, state);
            reads.incrementAndGet();
        }
    }

    public static class Binding {
        final Data data = new Data();
        final Fragment fragment = new Fragment();
        public RadioButton electric, fuel, intelligence, save;
        public ImageView image;
        int original, last;

        public void callback(int index, View view) {
            original++;
            last = index;
        }

        public Data data() {
            return data;
        }

        public Fragment fragment() {
            return fragment;
        }
    }

    @After
    public void reset() {
        AgentEvents.installNativeBridge(null);
    }

    @Test
    @LooperMode(LooperMode.Mode.PAUSED)
    public void offInvalidatesAnAcceptedProjectionStillQueuedOnTheMainThread() throws Throwable {
        Fixture fixture = new Fixture();
        status = "accepted";
        fixture.adapter.install();
        fixture.hooks.invoke(fixture.callback, fixture.ui, 17, fixture.ui.electric);
        awaitWithoutMain(() -> terminal(fixture.adapter));
        assertFalse(fixture.ui.data.force);
        fixture.adapter.cancelForOff();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse("OFF must win over the already accepted queued projection", fixture.ui.data.force);
        assertEquals(0, fixture.ui.fragment.shown);
        assertEquals(0, reads.get());
        assertFalse(busy(fixture.adapter));
        fixture.hooks.invoke(fixture.callback, fixture.ui, 19, fixture.ui.save);
        assertEquals(1, fixture.ui.original);
        assertEquals(19, fixture.ui.last);
        fixture.adapter.close();
    }

    @Test
    public void drainedUncertainResultReleasesTheNewestModeWithoutElectricReplay() throws Throwable {
        Fixture fixture = new Fixture();
        status = "draining";
        fixture.adapter.install();
        fixture.hooks.invoke(fixture.callback, fixture.ui, 17, fixture.ui.electric);
        await(() -> requests.get() > 0);
        fixture.hooks.invoke(fixture.callback, fixture.ui, 19, fixture.ui.save);
        await(() -> fixture.ui.original == 1);
        assertEquals(1, cancellations.get());
        assertEquals(19, fixture.ui.last);
        assertFalse(fixture.ui.data.force);
        assertEquals(0, fixture.ui.fragment.shown);
        assertFalse(busy(fixture.adapter));
        fixture.adapter.close();
    }

    @Test
    public void newerModeAfterOffWaitsForDrainAndKeepsOnlyTheLastDriverChoice() throws Throwable {
        Fixture fixture = new Fixture();
        fixture.cancellationResult = null;
        status = "pending";
        fixture.adapter.install();
        fixture.hooks.invoke(fixture.callback, fixture.ui, 17, fixture.ui.electric);
        await(() -> requests.get() > 0);
        fixture.adapter.cancelForOff();
        await(() -> cancellations.get() == 1);
        fixture.hooks.invoke(fixture.callback, fixture.ui, 19, fixture.ui.save);
        fixture.hooks.invoke(fixture.callback, fixture.ui, 20, fixture.ui.fuel);
        assertEquals(0, fixture.ui.original);
        status = "drained";
        await(() -> fixture.ui.original == 1);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));
        assertEquals("the newest driver callback runs exactly once", 1, fixture.ui.original);
        assertEquals(20, fixture.ui.last);
        assertFalse(fixture.ui.data.force);
        fixture.adapter.close();
    }

    @Test
    public void newerDriverChoiceSurvivesObserverCloseWhileDrainIsPending() throws Throwable {
        Fixture fixture = new Fixture();
        fixture.cancellationResult = null;
        status = "pending";
        fixture.adapter.install();
        fixture.hooks.invoke(fixture.callback, fixture.ui, 17, fixture.ui.electric);
        await(() -> requests.get() > 0);
        fixture.hooks.invoke(fixture.callback, fixture.ui, 19, fixture.ui.save);
        try {
            fixture.adapter.close();
            fail("close must retain ownership until drain");
        } catch (IllegalStateException expected) {
        }
        await(() -> cancellations.get() > 0);
        assertEquals(0, fixture.ui.original);
        status = "drained";
        await(() -> fixture.ui.original == 1);
        assertEquals(19, fixture.ui.last);
        assertFalse(fixture.ui.data.force);
        fixture.adapter.close();
    }

    private static boolean busy(VehicleDriveForcedEvSettingsElectric adapter) {
        try {
            java.lang.reflect.Field field = adapter.getClass().getDeclaredField("busy");
            field.setAccessible(true);
            return field.getBoolean(adapter);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static boolean terminal(VehicleDriveForcedEvSettingsElectric adapter) {
        try {
            java.lang.reflect.Field field = adapter.getClass().getDeclaredField("current");
            field.setAccessible(true);
            Object gesture = field.get(adapter);
            if (gesture == null) return false;
            field = gesture.getClass().getDeclaredField("done");
            field.setAccessible(true);
            return field.getBoolean(gesture);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void awaitWithoutMain(java.util.function.BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 100; i++) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(20);
        }
        fail("timed out waiting for owner completion before UI dispatch");
    }

    private static final class Fixture {
        final Binding ui = new Binding();
        final AgentInputHookFixture hooks = new AgentInputHookFixture();
        final Method callback = Binding.class.getMethod("callback", int.class, View.class);
        final VehicleDriveForcedEvSettingsElectric adapter;
        volatile String cancellationResult = "drained";

        Fixture() throws Throwable {
            Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
            LinearLayout root = new LinearLayout(activity);
            ui.electric = new RadioButton(activity);
            ui.fuel = new RadioButton(activity);
            ui.intelligence = new RadioButton(activity);
            ui.save = new RadioButton(activity);
            ui.image = new ImageView(activity);
            root.addView(ui.electric);
            root.addView(ui.fuel);
            root.addView(ui.intelligence);
            root.addView(ui.save);
            activity.setContentView(root);
            Map<String, Object> handles = new LinkedHashMap<>();
            handles.put("electric-callback", callback);
            for (String name : new String[] {"electric", "fuel", "intelligence", "save"})
                handles.put("electric-view-" + name, Binding.class.getField(name));
            handles.put("electric-data", Binding.class.getMethod("data"));
            handles.put("electric-fragment", Binding.class.getMethod("fragment"));
            handles.put("electric-mode", Data.class.getMethod("mode", int.class));
            handles.put("electric-force", Data.class.getMethod("force", boolean.class));
            handles.put("electric-picture", Fragment.class.getMethod("picture", int.class));
            handles.put("electric-show", Fragment.class.getMethod("show", View.class));
            handles.put("electric-image", Binding.class.getField("image"));
            handles.put("electric-tool", Tool.class.getField("instance"));
            handles.put("electric-readback", Tool.class.getMethod("readback", Object.class));
            handles.put("intent-state", VehicleDriveForcedEvSettingsElectricTest.class.getField("STATE"));
            adapter = new VehicleDriveForcedEvSettingsElectric(
                    hooks.context("vehicle-drive-forced-ev"),
                    AgentContractBindingFixtures.binding(handles));
            requests.set(0);
            cancellations.set(0);
            reads.set(0);
            AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
                public void emit(long id, String source, String type, String payload) {
                    if ("cancel".equals(payload)) {
                        if (cancellationResult != null) status = cancellationResult;
                        cancellations.incrementAndGet();
                    } else requests.incrementAndGet();
                }

                public String takeMutationAck(long id) {
                    String value = status;
                    return value == null ? null : "{\"electricClick\":\"" + value + "\"}";
                }
            });
        }
    }

    @Test
    public void acceptedProjectsAndNotSubmittedReplaysOnlyUserCallback() throws Throwable {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout root = new LinearLayout(activity);
        Binding ui = new Binding();
        ui.electric = new RadioButton(activity);
        ui.fuel = new RadioButton(activity);
        ui.intelligence = new RadioButton(activity);
        ui.save = new RadioButton(activity);
        ui.image = new ImageView(activity);
        root.addView(ui.electric);
        root.addView(ui.fuel);
        root.addView(ui.intelligence);
        root.addView(ui.save);
        activity.setContentView(root);
        Map<String, Object> h = new LinkedHashMap<>();
        Method callback = Binding.class.getMethod("callback", int.class, View.class);
        h.put("electric-callback", callback);
        for (String name : new String[] {"electric", "fuel", "intelligence", "save"})
            h.put("electric-view-" + name, Binding.class.getField(name));
        h.put("electric-data", Binding.class.getMethod("data"));
        h.put("electric-fragment", Binding.class.getMethod("fragment"));
        h.put("electric-mode", Data.class.getMethod("mode", int.class));
        h.put("electric-force", Data.class.getMethod("force", boolean.class));
        h.put("electric-picture", Fragment.class.getMethod("picture", int.class));
        h.put("electric-show", Fragment.class.getMethod("show", View.class));
        h.put("electric-image", Binding.class.getField("image"));
        h.put("electric-tool", Tool.class.getField("instance"));
        h.put("electric-readback", Tool.class.getMethod("readback", Object.class));
        h.put("intent-state", getClass().getField("STATE"));
        AgentContractBinding binding = AgentContractBindingFixtures.binding(h);
        AgentInputHookFixture hooks = new AgentInputHookFixture();
        VehicleDriveForcedEvSettingsElectric adapter =
                new VehicleDriveForcedEvSettingsElectric(
                        hooks.context("vehicle-drive-forced-ev"), binding);
        requests.set(0);
        cancellations.set(0);
        reads.set(0);
        status = "accepted";
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    public void emit(long id, String source, String type, String payload) {
                        if ("cancel".equals(payload)) {
                            int count = cancellations.incrementAndGet();
                            status = count == 1 ? "accepted" : "not-submitted";
                        } else requests.incrementAndGet();
                    }

                    public String takeMutationAck(long id) {
                        String s = status;
                        status = null;
                        return s == null ? null : "{\"electricClick\":\"" + s + "\"}";
                    }
                });
        adapter.install();
        ui.data.mode(4);
        hooks.invoke(callback, ui, 17, ui.save);
        assertEquals(1, ui.original);
        ui.original = 0;
        assertEquals(0, requests.get());
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> reads.get() == 1);
        assertEquals(2, ui.data.mode);
        assertTrue(ui.data.force);
        assertEquals(2, ui.fragment.picture);
        assertEquals(1, ui.fragment.shown);
        assertEquals(0, ui.original);
        Method force = Data.class.getMethod("force", boolean.class);
        hooks.invoke(force, ui.data, false);
        assertTrue("stale Electric feedback must preserve pending Forced EV", ui.data.force);
        hooks.invoke(force, ui.data, true);
        hooks.invoke(force, ui.data, false);
        assertFalse("confirmed feedback releases the pending fence", ui.data.force);
        status = "accepted";
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> reads.get() == 2);
        hooks.invoke(force, ui.data, false);
        assertTrue("pending remains until bounded readback", ui.data.force);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3100));
        hooks.invoke(force, ui.data, false);
        assertFalse("readback timeout permits rollback", ui.data.force);
        status = "not-submitted";
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> ui.original == 1);
        assertEquals(17, ui.last);

        ui.data.mode(4);
        ui.data.force(false);
        status = "unknown";
        int priorRequests = requests.get();
        final int firstThreshold = priorRequests;
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> requests.get() > firstThreshold);
        await(() -> reads.get() == 3);
        assertEquals(1, ui.original);
        hooks.invoke(callback, ui, 19, ui.save);
        await(() -> cancellations.get() == 1);
        await(() -> ui.original == 2);
        assertEquals(19, ui.last);
        assertFalse(ui.data.force);
        assertEquals(3, reads.get());

        priorRequests = requests.get();
        final int offThreshold = priorRequests;
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> requests.get() > offThreshold);
        adapter.cancelForOff();
        await(() -> cancellations.get() == 2);
        java.lang.reflect.Field busy =
                VehicleDriveForcedEvSettingsElectric.class.getDeclaredField("busy");
        busy.setAccessible(true);
        await(
                () -> {
                    try {
                        return !busy.getBoolean(adapter);
                    } catch (IllegalAccessException e) {
                        throw new AssertionError(e);
                    }
                });
        assertEquals(2, ui.original);

        priorRequests = requests.get();
        final int detachThreshold = priorRequests;
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> requests.get() > detachThreshold);
        root.removeView(ui.electric);
        await(() -> cancellations.get() == 3);
        await(
                () -> {
                    try {
                        return !busy.getBoolean(adapter);
                    } catch (IllegalAccessException e) {
                        throw new AssertionError(e);
                    }
                });
        assertEquals(2, ui.original);
        root.addView(ui.electric);

        priorRequests = requests.get();
        final int threshold = priorRequests;
        hooks.invoke(callback, ui, 17, ui.electric);
        await(() -> requests.get() > threshold);
        try {
            adapter.close();
            fail("stop must wait for terminal cancel");
        } catch (IllegalStateException expected) {
        }
        hooks.invoke(callback, ui, 19, ui.save);
        assertEquals(2, ui.original);
        await(() -> cancellations.get() == 4);
        await(
                () -> {
                    try {
                        adapter.close();
                        return true;
                    } catch (IllegalStateException pending) {
                        return false;
                    }
                });
        await(() -> ui.original == 3);
        assertEquals(19, ui.last);
        binding.close();
    }

    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 100; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
            if (condition.getAsBoolean()) return;
            Thread.sleep(20);
        }
        fail("timed out waiting for UI effect");
    }
}
