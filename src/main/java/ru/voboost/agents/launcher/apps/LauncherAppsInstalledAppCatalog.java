package ru.voboost.agents.launcher.apps;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ru.voboost.agents.*;

/** Immutable deterministic snapshot of enabled launchable installed packages. */
public final class LauncherAppsInstalledAppCatalog {
    private final long generation;
    private final Map<String, LauncherAppsInstalledAppDescriptor> byPackage;
    private final List<LauncherAppsInstalledAppDescriptor> ordered;

    private LauncherAppsInstalledAppCatalog(
            long generation,
            Map<String, LauncherAppsInstalledAppDescriptor> byPackage,
            List<LauncherAppsInstalledAppDescriptor> ordered) {
        this.generation = generation;
        this.byPackage = Collections.unmodifiableMap(byPackage);
        this.ordered = Collections.unmodifiableList(ordered);
    }

    public static LauncherAppsInstalledAppCatalog create(
            long generation,
            Collection<LauncherAppsInstalledAppDescriptor> descriptors,
            Locale locale) {
        if (generation < 0) throw new IllegalArgumentException("invalid-generation");
        if (descriptors == null) throw new IllegalArgumentException("descriptors-required");
        final Collator collator = Collator.getInstance(locale == null ? Locale.ROOT : locale);
        List<LauncherAppsInstalledAppDescriptor> sorted = new ArrayList<>(descriptors);
        Collections.sort(
                sorted,
                new Comparator<LauncherAppsInstalledAppDescriptor>() {
                    @Override
                    public int compare(
                            LauncherAppsInstalledAppDescriptor left,
                            LauncherAppsInstalledAppDescriptor right) {
                        int label = collator.compare(left.label(), right.label());
                        if (label != 0) return label;
                        return left.packageName().compareTo(right.packageName());
                    }
                });

        Map<String, LauncherAppsInstalledAppDescriptor> unique = new LinkedHashMap<>();
        for (LauncherAppsInstalledAppDescriptor descriptor : sorted) {
            if (descriptor == null) throw new IllegalArgumentException("null-descriptor");
            LauncherAppsInstalledAppDescriptor previous =
                    unique.put(descriptor.packageName(), descriptor);
            if (previous != null) throw new IllegalArgumentException("duplicate-package");
        }
        return new LauncherAppsInstalledAppCatalog(
                generation,
                new LinkedHashMap<String, LauncherAppsInstalledAppDescriptor>(unique),
                new ArrayList<LauncherAppsInstalledAppDescriptor>(unique.values()));
    }

    public long generation() {
        return generation;
    }

    public LauncherAppsInstalledAppDescriptor get(String packageName) {
        return byPackage.get(packageName);
    }

    public boolean contains(String packageName) {
        return byPackage.containsKey(packageName);
    }

    public List<LauncherAppsInstalledAppDescriptor> ordered() {
        return ordered;
    }

    public Map<String, LauncherAppsInstalledAppDescriptor> byPackage() {
        return byPackage;
    }
}
