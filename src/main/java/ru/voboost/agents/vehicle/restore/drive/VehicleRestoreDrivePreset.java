package ru.voboost.agents.vehicle.restore.drive;

/** The ordinary presets shared by the Free drive-preferences implementations. */
enum VehicleRestoreDrivePreset {
    ECO(1, 2, 1, 4, 19),
    COMFORT(2, 2, 2, 3, 5),
    SPORT(3, 3, 3, 2, 64);

    final int mode;
    final int steering;
    final int propulsion;
    final int regeneration;
    final int ambientColor;

    VehicleRestoreDrivePreset(
            int mode, int steering, int propulsion, int regeneration, int ambientColor) {
        this.mode = mode;
        this.steering = steering;
        this.propulsion = propulsion;
        this.regeneration = regeneration;
        this.ambientColor = ambientColor;
    }

    static VehicleRestoreDrivePreset fromMode(int mode) {
        for (VehicleRestoreDrivePreset preset : values()) {
            if (preset.mode == mode) return preset;
        }
        return null;
    }

    static VehicleRestoreDrivePreset fromState(String state) {
        for (VehicleRestoreDrivePreset preset : values()) {
            if (Integer.toString(preset.mode).equals(state)) return preset;
        }
        return null;
    }
}
