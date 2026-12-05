package ru.voboost.agents.vehicle.restore.drive;

import java.util.LinkedHashMap;
import java.util.Map;

/** Processes the one OEM drive bundle in an observed ACC transition. */
final class VehicleRestoreDriveStartup {
    static final String DRIVE_MODE = "DRIVING_MODE_SET";
    static final String STEERING = "EPS_MODE_SET";
    static final String PROPULSION = "PROP_MODE_SET";
    static final String REGENERATION = "HUM_ENERGY_PTREGEN_LEVL";

    private final VehicleRestoreDrivePreset saved;
    private boolean seen;
    private boolean applied;

    VehicleRestoreDriveStartup(VehicleRestoreDrivePreset saved) {
        this.saved = saved;
    }

    Map<String, Integer> firstBundle(Map<String, Integer> stock) {
        if (seen || !stock.containsKey(DRIVE_MODE)) return stock;
        seen = true;
        if (saved == null
                || !Integer.valueOf(1).equals(stock.get(DRIVE_MODE))
                || !Integer.valueOf(2).equals(stock.get(STEERING))
                || !Integer.valueOf(1).equals(stock.get(PROPULSION))) {
            return stock;
        }

        Map<String, Integer> next = new LinkedHashMap<>(stock);
        next.put(DRIVE_MODE, saved.mode);
        next.put(STEERING, saved.steering);
        next.put(PROPULSION, saved.propulsion);
        if (stock.containsKey(REGENERATION)) next.put(REGENERATION, saved.regeneration);
        applied = true;
        return next;
    }

    int publishedMode(int stock) {
        return applied && stock == VehicleRestoreDrivePreset.ECO.mode ? saved.mode : stock;
    }

    int ambientColor(int stock) {
        return applied && stock == VehicleRestoreDrivePreset.ECO.ambientColor
                ? saved.ambientColor
                : stock;
    }

    boolean applied() {
        return applied;
    }
}
