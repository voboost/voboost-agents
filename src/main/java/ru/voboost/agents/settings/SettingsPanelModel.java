package ru.voboost.agents.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfile.Entry;
import ru.voboost.agents.AgentProfileState;

/**
 * Immutable model built from the confirmed settings projection.
 * Rows, order, category, and options are derived from projection.entries,
 * not from compiled checkbox counts or hardcoded slot indices.
 *
 * <p>Sections: English localization, Russian localization, vehicle, interface, unstable, media, system; catalog categories remain unchanged.
 * Empty categories are not rendered. When no projection is available,
 * the model reports unavailable — no false defaults are shown.
 */
final class SettingsPanelModel {

    /** A single displayable row in the Voboost panel. */
    static final class Row {
        final String id;
        final String category;
        final String status;
        final String title;
        final String description;
        final boolean enabled;
        final boolean applicabilityConfirmed;
        final List<String> conflictingAgents;
        final AgentProfile.Entry entry;

        Row(
                String id,
                String category,
                String status,
                String title,
                String description,
                boolean enabled,
                boolean applicabilityConfirmed,
                List<String> conflictingAgents) {
            this(
                    id,
                    category,
                    status,
                    title,
                    description,
                    enabled,
                    applicabilityConfirmed,
                    conflictingAgents,
                    null);
        }

        Row(
                String id,
                String category,
                String status,
                String title,
                String description,
                boolean enabled,
                boolean applicabilityConfirmed,
                List<String> conflictingAgents,
                AgentProfile.Entry entry) {
            this.id = id;
            this.category = category;
            this.status = status;
            this.title = title;
            this.description = description;
            this.enabled = enabled;
            this.entry = entry;
            this.applicabilityConfirmed = applicabilityConfirmed;
            this.conflictingAgents =
                    conflictingAgents != null
                            ? Collections.unmodifiableList(new ArrayList<>(conflictingAgents))
                            : Collections.emptyList();
        }
    }

    private final boolean available;
    private final long desiredRevision;
    private final String snapshotIdentity;
    private final String startup;
    private final List<Row> englishRows;
    private final List<Row> russianRows;
    private final List<Row> interfaceRows;
    private final List<Row> vehicleRows;
    private final List<Row> mediaRows;
    private final List<Row> systemRows;
    private final List<Row> unstableRows;

    private SettingsPanelModel(
            boolean available,
            long desiredRevision,
            String snapshotIdentity,
            String startup,
            List<Row> englishRows,
            List<Row> russianRows,
            List<Row> interfaceRows,
            List<Row> vehicleRows,
            List<Row> mediaRows,
            List<Row> systemRows,
            List<Row> unstableRows) {
        this.available = available;
        this.desiredRevision = desiredRevision;
        this.snapshotIdentity = snapshotIdentity;
        this.startup = startup;
        this.englishRows = Collections.unmodifiableList(englishRows);
        this.russianRows = Collections.unmodifiableList(russianRows);
        this.interfaceRows = Collections.unmodifiableList(interfaceRows);
        this.vehicleRows = Collections.unmodifiableList(vehicleRows);
        this.mediaRows = Collections.unmodifiableList(mediaRows);
        this.systemRows = Collections.unmodifiableList(systemRows);
        this.unstableRows = Collections.unmodifiableList(unstableRows);
    }

    /**
     * Build a model from the latest confirmed projection.
     * Returns an unavailable model if no projection exists.
     */
    static SettingsPanelModel fromLatest() {
        AgentProfile projection = AgentProfileState.latest();
        if (projection == null) {
            return unavailable();
        }
        return fromProjection(projection);
    }

    static SettingsPanelModel fromProjection(AgentProfile projection) {
        List<Row> englishRows = new ArrayList<>();
        List<Row> russianRows = new ArrayList<>();
        List<Row> interfaceRows = new ArrayList<>();
        List<Row> vehicleRows = new ArrayList<>();
        List<Row> mediaRows = new ArrayList<>();
        List<Row> systemRows = new ArrayList<>();
        List<Row> unstableRows = new ArrayList<>();

        for (Entry entry : projection.entries()) {
            Row row =
                    new Row(
                            entry.id(),
                            entry.category(),
                            entry.status(),
                            entry.title(ru.voboost.ui.SystemLanguage.current()),
                            entry.description(ru.voboost.ui.SystemLanguage.current()),
                            entry.enabled(),
                            !entry.applicabilityUnknown(),
                            null,
                            entry);
            // Presentation sections leave catalog categories unchanged.
            if ("i18n-en".equals(entry.id()) || "keyboard-en".equals(entry.id())) {
                englishRows.add(row);
            } else if ("i18n-ru".equals(entry.id())
                    || "keyboard-ru".equals(entry.id())
                    || "font-cyrillic".equals(entry.id())) {
                russianRows.add(row);
            } else if ("settings-engineering-menu".equals(entry.id())
                    || "login-activation-skip".equals(entry.id())) {
                systemRows.add(row);
            } else if ("media-apps".equals(entry.id())
                    || "media-popup-external-apps".equals(entry.id())
                    || "steering-media-app-switcher".equals(entry.id())
                    || "steering-media-session".equals(entry.id())
                    || "vehicle-lighting-rhythm-external-media".equals(entry.id())) {
                mediaRows.add(row);
            } else if ("interface".equals(entry.category())) {
                interfaceRows.add(row);
            } else if ("vehicle".equals(entry.category())) {
                vehicleRows.add(row);
            } else {
                unstableRows.add(row);
            }
        }

        return new SettingsPanelModel(
                true,
                projection.desiredRevision(),
                projection.snapshotIdentity(),
                projection.configuredStartup(),
                englishRows,
                russianRows,
                interfaceRows,
                vehicleRows,
                mediaRows,
                systemRows,
                unstableRows);
    }

    static SettingsPanelModel unavailable() {
        return new SettingsPanelModel(
                false,
                0,
                null,
                null,
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList());
    }

    boolean isAvailable() {
        return available;
    }

    long desiredRevision() {
        return desiredRevision;
    }

    String snapshotIdentity() {
        return snapshotIdentity;
    }

    String startup() {
        return startup;
    }

    List<Row> englishRows() {
        return englishRows;
    }

    List<Row> russianRows() {
        return russianRows;
    }

    List<Row> interfaceRows() {
        return interfaceRows;
    }

    List<Row> vehicleRows() {
        return vehicleRows;
    }

    List<Row> mediaRows() {
        return mediaRows;
    }

    List<Row> systemRows() {
        return systemRows;
    }

    List<Row> unstableRows() {
        return unstableRows;
    }

    int totalRows() {
        return englishRows.size()
                + russianRows.size()
                + interfaceRows.size()
                + vehicleRows.size()
                + mediaRows.size()
                + systemRows.size()
                + unstableRows.size();
    }
}
