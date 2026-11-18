package ru.voboost.agents.media.apps;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import ru.voboost.agents.*;

/** Immutable deterministic snapshot of user media applications. */
public final class MediaAppsAppCatalog {
    private final long generation;
    private final Map<String, Entry> byPackage;
    private final List<Entry> apps;

    private MediaAppsAppCatalog(long generation, Map<String, Entry> byPackage, List<Entry> apps) {
        this.generation = generation;
        this.byPackage = Collections.unmodifiableMap(byPackage);
        this.apps = Collections.unmodifiableList(apps);
    }

    public static MediaAppsAppCatalog create(
            long generation, Collection<Entry> entries, Locale locale) {
        if (generation < 0) throw new IllegalArgumentException("invalid-generation");
        if (entries == null) throw new IllegalArgumentException("entries-required");
        final Collator collator = Collator.getInstance(locale == null ? Locale.ROOT : locale);
        List<Entry> sorted = new ArrayList<Entry>(entries);
        Collections.sort(
                sorted,
                new Comparator<Entry>() {
                    @Override
                    public int compare(Entry left, Entry right) {
                        int label = collator.compare(left.label(), right.label());
                        if (label != 0) return label;
                        return left.packageName().compareTo(right.packageName());
                    }
                });

        Map<String, Entry> unique = new LinkedHashMap<String, Entry>();
        for (Entry entry : sorted) {
            if (entry == null) throw new IllegalArgumentException("null-entry");
            if (unique.put(entry.packageName(), entry) != null) {
                throw new IllegalArgumentException("duplicate-package");
            }
        }
        return new MediaAppsAppCatalog(
                generation,
                new LinkedHashMap<String, Entry>(unique),
                new ArrayList<Entry>(unique.values()));
    }

    public long generation() {
        return generation;
    }

    public List<Entry> apps() {
        return apps;
    }

    public Entry find(String packageName) {
        return byPackage.get(packageName);
    }

    /** Returns the deterministic successor, wrapping to the first entry. */
    public Entry pickAfter(String packageName) {
        if (apps.isEmpty()) return null;
        if (packageName == null) return apps.get(0);
        for (int i = 0; i < apps.size(); i++) {
            if (packageName.equals(apps.get(i).packageName())) {
                return apps.get((i + 1) % apps.size());
            }
        }
        return apps.get(0);
    }

    /** Package metadata shared by media-apps, media-apps and steering. */
    public static final class Entry {
        private final String packageName;
        private final String serviceComponent;
        private final String launchComponent;
        private final String label;
        private final long lastUpdateTime;

        public Entry(
                String packageName,
                String serviceComponent,
                String launchComponent,
                String label,
                long lastUpdateTime) {
            this.packageName = requireText(packageName, "package-name");
            this.serviceComponent = requireText(serviceComponent, "service-component");
            this.launchComponent = requireText(launchComponent, "launch-component");
            this.label = requireText(label, "label");
            if (lastUpdateTime < 0) {
                throw new IllegalArgumentException("invalid-last-update-time");
            }
            this.lastUpdateTime = lastUpdateTime;
        }

        public String packageName() {
            return packageName;
        }

        public String serviceComponent() {
            return serviceComponent;
        }

        public String launchComponent() {
            return launchComponent;
        }

        public String label() {
            return label;
        }

        public long lastUpdateTime() {
            return lastUpdateTime;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Entry)) return false;
            Entry that = (Entry) other;
            return lastUpdateTime == that.lastUpdateTime
                    && packageName.equals(that.packageName)
                    && serviceComponent.equals(that.serviceComponent)
                    && launchComponent.equals(that.launchComponent)
                    && label.equals(that.label);
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                    packageName, serviceComponent, launchComponent, label, lastUpdateTime);
        }

        private static String requireText(String value, String field) {
            if (value == null || value.isEmpty()) {
                throw new IllegalArgumentException(field + "-required");
            }
            return value;
        }
    }
}
