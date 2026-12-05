package ru.voboost.agents.vehicle.restore.seats;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;

import android.content.Context;
import android.view.View;
import android.widget.RelativeLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public final class VehicleRestoreSeatsPanelTest {
    @Test
    public void firstRowUsesExistingSaveActionAndTurnsOffCleanly() throws Exception {
        verifyPanel(new NxpPanel());
        verifyPanel(new QualcommPanel());
        verifyPanel(new H97Panel());
    }

    @Test
    public void ignoresPanelWhenOemAlreadyShowsTheSignedInControls() throws Exception {
        NxpPanel panel = new NxpPanel();
        panel.main_seat_mirror_rl.setVisibility(View.VISIBLE);
        panel.login_seat_mirror_rl.setVisibility(View.GONE);
        VehicleRestoreSeatsPanel adapter = new VehicleRestoreSeatsPanel(NxpPanel.class);

        adapter.showDriving(panel);

        assertEquals(View.VISIBLE, panel.main_seat_mirror_rl.getVisibility());
        assertEquals(View.VISIBLE, panel.location_view2.getVisibility());
        assertEquals(View.VISIBLE, panel.location_view3.getVisibility());
    }

    @Test
    public void ignoresIncompletePanelAndRejectsMissingFields() throws Exception {
        NxpPanel panel = new NxpPanel();
        panel.location_view3 = null;
        VehicleRestoreSeatsPanel adapter = new VehicleRestoreSeatsPanel(NxpPanel.class);

        adapter.showDriving(panel);

        assertEquals(View.GONE, panel.main_seat_mirror_rl.getVisibility());
        assertEquals(View.VISIBLE, panel.login_seat_mirror_rl.getVisibility());
        assertThrows(NoSuchFieldException.class, () -> new VehicleRestoreSeatsPanel(Object.class));
    }

    @Test
    public void cleanupPreservesVisibilityTheOemAlreadyChanged() throws Exception {
        NxpPanel panel = new NxpPanel();
        VehicleRestoreSeatsPanel adapter = new VehicleRestoreSeatsPanel(NxpPanel.class);

        adapter.showDriving(panel);
        panel.location_view2.setVisibility(View.INVISIBLE);
        adapter.restoreAll();

        assertEquals(View.INVISIBLE, panel.location_view2.getVisibility());
        assertEquals(View.VISIBLE, panel.location_view3.getVisibility());
    }

    private static void verifyPanel(Object panel) throws Exception {
        Class<?> shape = panel.getClass();
        View memory = (View) shape.getDeclaredField("main_seat_mirror_rl").get(panel);
        View login = (View) shape.getDeclaredField("login_seat_mirror_rl").get(panel);
        View first = (View) shape.getDeclaredField("location_view1").get(panel);
        View second = (View) shape.getDeclaredField("location_view2").get(panel);
        View third = (View) shape.getDeclaredField("location_view3").get(panel);
        AtomicInteger saves = new AtomicInteger();
        first.setOnClickListener(view -> saves.incrementAndGet());
        VehicleRestoreSeatsPanel adapter = new VehicleRestoreSeatsPanel(shape);

        adapter.showDriving(panel);
        adapter.showDriving(panel);

        assertEquals(View.GONE, login.getVisibility());
        assertEquals(View.VISIBLE, memory.getVisibility());
        assertEquals(View.VISIBLE, first.getVisibility());
        assertEquals(View.GONE, second.getVisibility());
        assertEquals(View.GONE, third.getVisibility());
        first.performClick();
        assertEquals(1, saves.get());

        adapter.restoreAll();
        adapter.restoreAll();
        assertEquals(View.VISIBLE, login.getVisibility());
        assertEquals(View.GONE, memory.getVisibility());
        assertEquals(View.VISIBLE, second.getVisibility());
        assertEquals(View.VISIBLE, third.getVisibility());
    }

    private static RelativeLayout memory() {
        RelativeLayout view = new RelativeLayout(context());
        view.setVisibility(View.GONE);
        return view;
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    private static final class PositionRow extends RelativeLayout {
        PositionRow() {
            super(context());
        }
    }

    // The stock field names remain the same across the three independent APK shapes.
    static final class NxpPanel {
        final RelativeLayout main_seat_mirror_rl = memory();
        final RelativeLayout login_seat_mirror_rl = new RelativeLayout(context());
        final PositionRow location_view1 = new PositionRow();
        final PositionRow location_view2 = new PositionRow();
        PositionRow location_view3 = new PositionRow();
    }

    static final class QualcommPanel {
        final RelativeLayout main_seat_mirror_rl = memory();
        final RelativeLayout login_seat_mirror_rl = new RelativeLayout(context());
        final PositionRow location_view1 = new PositionRow();
        final PositionRow location_view2 = new PositionRow();
        final PositionRow location_view3 = new PositionRow();
    }

    static final class H97Panel {
        final RelativeLayout main_seat_mirror_rl = memory();
        final RelativeLayout login_seat_mirror_rl = new RelativeLayout(context());
        final PositionRow location_view1 = new PositionRow();
        final PositionRow location_view2 = new PositionRow();
        final PositionRow location_view3 = new PositionRow();
    }
}
