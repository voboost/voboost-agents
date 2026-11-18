package ru.voboost.agents.launcher.apps;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Canonical launcher slice; missing identities remain visible and defaulted. */
public final class LauncherAppsConfig {
    /** Allowed density values; INHERIT (0) is only meaningful per identity. */
    public enum Density {
        INHERIT(0),
        DPI_160(160),
        DPI_210(210),
        DPI_240(240),
        DPI_300(300);

        private final int dpi;

        Density(int dpi) {
            this.dpi = dpi;
        }

        public int dpi() {
            return dpi;
        }

        public static Density fromDpi(int dpi) {
            for (Density density : values()) {
                if (density.dpi == dpi) return density;
            }
            throw new IllegalArgumentException("invalid-launcher-density");
        }
    }

    /** Per identity display mode. */
    public enum DisplayMode {
        FIT("fit"),
        LEFT_INSET("left-inset"),
        FULLSCREEN("fullscreen");

        private final String wire;

        DisplayMode(String wire) {
            this.wire = wire;
        }

        public String wireName() {
            return wire;
        }

        public static DisplayMode fromWire(String wire) {
            for (DisplayMode mode : values()) {
                if (mode.wire.equals(wire)) return mode;
            }
            throw new IllegalArgumentException("invalid-launcher-display-mode");
        }
    }

    /** Immutable per-identity preference; density defaulting to INHERIT. */
    public static final class AppPreference {
        private final Density density;
        private final DisplayMode displayMode;

        AppPreference(Density density, DisplayMode displayMode) {
            this.density = Objects.requireNonNull(density, "density-required");
            this.displayMode = Objects.requireNonNull(displayMode, "display-mode-required");
        }

        public Density density() {
            return density;
        }

        public int densityDpi() {
            return density.dpi();
        }

        public boolean inherits() {
            return density == Density.INHERIT;
        }

        public DisplayMode displayMode() {
            return displayMode;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof AppPreference
                    && density == ((AppPreference) other).density
                    && displayMode == ((AppPreference) other).displayMode;
        }

        @Override
        public int hashCode() {
            return density.hashCode() * 31 + displayMode.hashCode();
        }
    }

    static final Density DEFAULT_DENSITY = Density.DPI_160;
    private static final AppPreference DEFAULT_PREFERENCE =
            new AppPreference(Density.INHERIT, DisplayMode.FIT);

    private final Map<String, Boolean> itemVisibility;
    private final Density globalDensity;
    private final Map<String, AppPreference> appPreferences;
    private final Map<String, String> originalBindings;

    public String originalIdentity(int userId, String packageName) {
        return originalBindings.get(userId + ":" + packageName);
    }

    public LauncherAppsConfig() {
        this(
                Collections.<String, Boolean>emptyMap(),
                DEFAULT_DENSITY,
                Collections.<String, AppPreference>emptyMap());
    }

    public LauncherAppsConfig(Map<String, Boolean> itemVisibility) {
        this(itemVisibility, DEFAULT_DENSITY, Collections.<String, AppPreference>emptyMap());
    }

    public LauncherAppsConfig(
            Map<String, Boolean> itemVisibility,
            Density globalDensity,
            Map<String, AppPreference> appPreferences) {
        this(itemVisibility, globalDensity, appPreferences, Collections.<String, String>emptyMap());
    }

    public LauncherAppsConfig(
            Map<String, Boolean> itemVisibility,
            Density globalDensity,
            Map<String, AppPreference> appPreferences,
            Map<String, String> originalBindings) {
        this.originalBindings = Collections.unmodifiableMap(new LinkedHashMap<>(originalBindings));
        if (itemVisibility == null) throw new IllegalArgumentException("visibility-required");
        Map<String, Boolean> visibilityCopy = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> entry : itemVisibility.entrySet()) {
            LauncherAppsIdentity.validate(entry.getKey());
            if (entry.getValue() == null) throw new IllegalArgumentException("visibility-required");
            visibilityCopy.put(entry.getKey(), entry.getValue());
        }
        this.itemVisibility = Collections.unmodifiableMap(visibilityCopy);
        this.globalDensity = Objects.requireNonNull(globalDensity, "global-density-required");
        if (globalDensity == Density.INHERIT) {
            throw new IllegalArgumentException("invalid-launcher-global-density");
        }
        Map<String, AppPreference> prefsCopy = new LinkedHashMap<>();
        if (appPreferences != null) {
            for (Map.Entry<String, AppPreference> entry : appPreferences.entrySet()) {
                LauncherAppsIdentity.validate(entry.getKey());
                AppPreference preference = entry.getValue();
                if (preference == null) {
                    throw new IllegalArgumentException("preference-required");
                }
                prefsCopy.put(entry.getKey(), preference);
            }
        }
        this.appPreferences = Collections.unmodifiableMap(prefsCopy);
    }

    public Map<String, Boolean> itemVisibility() {
        return itemVisibility;
    }

    public boolean visible(String identity) {
        return !Boolean.FALSE.equals(itemVisibility.get(identity));
    }

    public Density globalDensity() {
        return globalDensity;
    }

    public int densityDpi() {
        return globalDensity.dpi();
    }

    public int effectiveDensityDpi(String identity) {
        AppPreference preference = appPreference(identity);
        return preference.inherits() ? densityDpi() : preference.densityDpi();
    }

    public Map<String, AppPreference> appPreferences() {
        return appPreferences;
    }

    /** Per identity preference, or the INHERIT/FIT default when absent. */
    public AppPreference appPreference(String identity) {
        AppPreference explicit = appPreferences.get(identity);
        return explicit == null ? DEFAULT_PREFERENCE : explicit;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof LauncherAppsConfig)) return false;
        LauncherAppsConfig that = (LauncherAppsConfig) other;
        return itemVisibility.equals(that.itemVisibility)
                && globalDensity == that.globalDensity
                && appPreferences.equals(that.appPreferences)
                && originalBindings.equals(that.originalBindings);
    }

    @Override
    public int hashCode() {
        return ((itemVisibility.hashCode() * 31 + globalDensity.hashCode()) * 31
                                + appPreferences.hashCode())
                        * 31
                + originalBindings.hashCode();
    }

    @Override
    public String toString() {
        return "LauncherAppsConfig{visibility="
                + itemVisibility
                + ", density="
                + globalDensity.dpi()
                + ", preferences="
                + appPreferences
                + "}";
    }
}
