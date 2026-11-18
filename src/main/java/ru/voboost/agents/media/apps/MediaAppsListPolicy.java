package ru.voboost.agents.media.apps;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import ru.voboost.agents.*;

/** Fixed OEM app-source deny policy plus dynamic third-party row projection. */
final class MediaAppsListPolicy {
    interface EnumNameReader {
        String mediaEnumName(Object row) throws Throwable;
    }

    interface RowFactory {
        Object create(MediaAppsAppCatalog.Entry entry) throws Throwable;
    }

    static final class Projection {
        private final List<Object> rows;
        private final IdentityHashMap<Object, MediaAppsAppCatalog.Entry> identities;

        Projection(
                List<Object> rows, IdentityHashMap<Object, MediaAppsAppCatalog.Entry> identities) {
            this.rows = Collections.unmodifiableList(new ArrayList<Object>(rows));
            this.identities = new IdentityHashMap<Object, MediaAppsAppCatalog.Entry>(identities);
        }

        List<Object> rows() {
            return rows;
        }

        IdentityHashMap<Object, MediaAppsAppCatalog.Entry> identities() {
            return new IdentityHashMap<Object, MediaAppsAppCatalog.Entry>(identities);
        }
    }

    private static final Set<String> DENIED_APP_SOURCES =
            Collections.unmodifiableSet(
                    new HashSet<String>(
                            Arrays.asList(
                                    "KW_MUSIC",
                                    "XMLA_MUSIC",
                                    "RADIO_YUNTING",
                                    "WECAR_FLOW",
                                    "WANGYI_CLOUD",
                                    "CLOUD_DESK")));

    private MediaAppsListPolicy() {}

    static Projection project(
            List<?> baseline,
            MediaAppsAppCatalog catalog,
            EnumNameReader enumNameReader,
            RowFactory rowFactory)
            throws Throwable {
        if (baseline == null || catalog == null || enumNameReader == null || rowFactory == null) {
            throw new IllegalArgumentException("media-list-projection-input-required");
        }
        List<Object> rows = new ArrayList<Object>();
        IdentityHashMap<Object, MediaAppsAppCatalog.Entry> identities = new IdentityHashMap<>();
        for (Object row : baseline) {
            if (row == null) continue;
            String enumName = enumNameReader.mediaEnumName(row);
            if (!DENIED_APP_SOURCES.contains(enumName)) rows.add(row);
        }
        for (MediaAppsAppCatalog.Entry entry : catalog.apps()) {
            Object row = rowFactory.create(entry);
            if (row == null) throw new IllegalStateException("media-row-factory-returned-null");
            rows.add(row);
            identities.put(row, entry);
        }
        return new Projection(rows, identities);
    }

    static boolean isDeniedAppSource(String enumName) {
        return DENIED_APP_SOURCES.contains(enumName);
    }
}
