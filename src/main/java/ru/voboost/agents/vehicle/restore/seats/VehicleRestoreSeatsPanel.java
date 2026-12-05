package ru.voboost.agents.vehicle.restore.seats;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;

import android.view.View;

/** Projects the first OEM memory row into the existing panel for a guest. Main-thread only. */
final class VehicleRestoreSeatsPanel {
    private final Field memory;
    private final Field login;
    private final Field driving;
    private final Field second;
    private final Field third;
    private final Map<Object, Visibility> changes = new WeakHashMap<>();

    VehicleRestoreSeatsPanel(Class<?> type) throws ReflectiveOperationException {
        memory = viewField(type, "main_seat_mirror_rl");
        login = viewField(type, "login_seat_mirror_rl");
        driving = viewField(type, "location_view1");
        second = viewField(type, "location_view2");
        third = viewField(type, "location_view3");
    }

    void showDriving(Object panel) throws IllegalAccessException {
        View memoryView = (View) memory.get(panel);
        View loginView = (View) login.get(panel);
        View drivingView = (View) driving.get(panel);
        View secondView = (View) second.get(panel);
        View thirdView = (View) third.get(panel);
        if (memoryView == null
                || loginView == null
                || drivingView == null
                || secondView == null
                || thirdView == null
                || memoryView.getVisibility() != View.GONE
                || loginView.getVisibility() != View.VISIBLE
                || drivingView.getVisibility() != View.VISIBLE) return;

        Visibility visibility =
                new Visibility(secondView.getVisibility(), thirdView.getVisibility());
        changes.put(panel, visibility);
        secondView.setVisibility(View.GONE);
        thirdView.setVisibility(View.GONE);
        loginView.setVisibility(View.GONE);
        memoryView.setVisibility(View.VISIBLE);
    }

    void restore(Object panel) throws IllegalAccessException {
        Visibility visibility = changes.get(panel);
        if (visibility == null) return;
        restoreView((View) second.get(panel), View.GONE, visibility.second);
        restoreView((View) third.get(panel), View.GONE, visibility.third);
        restoreView((View) memory.get(panel), View.VISIBLE, View.GONE);
        restoreView((View) login.get(panel), View.GONE, View.VISIBLE);
        changes.remove(panel);
    }

    void restoreAll() {
        for (Object panel : changes.keySet().toArray()) {
            try {
                restore(panel);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Seat memory panel cleanup failed", e);
            }
        }
    }

    private static Field viewField(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        if (!View.class.isAssignableFrom(field.getType())) throw new NoSuchFieldException(name);
        field.setAccessible(true);
        return field;
    }

    private static void restoreView(View view, int applied, int original) {
        if (view != null && view.getVisibility() == applied) view.setVisibility(original);
    }

    private static final class Visibility {
        final int second;
        final int third;

        Visibility(int second, int third) {
            this.second = second;
            this.third = third;
        }
    }
}
