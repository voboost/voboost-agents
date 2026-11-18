package ru.voboost.agents.media.apps;

import java.util.IdentityHashMap;
import java.util.Map;

import ru.voboost.agents.*;

/** Exact click identity, partitioned by OEM adapter surface. */
final class MediaAppsRowRegistry {
    private final IdentityHashMap<Object, IdentityHashMap<Object, MediaAppsAppCatalog.Entry>>
            surfaces = new IdentityHashMap<>();

    synchronized void replace(
            Object surface, IdentityHashMap<Object, MediaAppsAppCatalog.Entry> identities) {
        if (surface == null || identities == null) {
            throw new IllegalArgumentException("media-row-surface-required");
        }
        surfaces.put(surface, new IdentityHashMap<Object, MediaAppsAppCatalog.Entry>(identities));
    }

    synchronized MediaAppsAppCatalog.Entry find(Object row) {
        if (row == null) return null;
        for (Map<Object, MediaAppsAppCatalog.Entry> identities : surfaces.values()) {
            MediaAppsAppCatalog.Entry entry = identities.get(row);
            if (entry != null) return entry;
        }
        return null;
    }

    synchronized void remove(Object surface) {
        surfaces.remove(surface);
    }

    synchronized void clear() {
        surfaces.clear();
    }
}
