package ru.voboost.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * WHAT/WHERE/WHEN to show. The mounting mode is derived from fields, not an
 * enum: tab without anchor owns a tab; anchor inserts into a live node.
 * Popups are content, not mounts.
 */
public final class Mount {
    private final String owner;
    private final String surface;
    private final String tab;
    private final Lang tabTitle;
    private final String anchor;
    private final int position;
    private final String condition;
    private final Panel panel;
    private final Object field;
    private final String payload;

    /** Mounting mode; SCREEN additionally carries the panel opened by the payload click. */
    private final Kind kind;

    /** TAB owns a tab page; ANCHOR inserts into a live host node; SCREEN is an anchor whose payload click opens the panel fullscreen. */
    public enum Kind {
        TAB,
        ANCHOR,
        SCREEN
    }

    Mount(
            String owner,
            String surface,
            String tab,
            Lang tabTitle,
            String anchor,
            int position,
            String condition,
            Panel panel,
            Object field,
            String payload,
            Kind kind) {
        this.owner = owner;
        this.surface = surface;
        this.tab = tab;
        this.tabTitle = tabTitle;
        this.anchor = anchor;
        this.position = position;
        this.condition = condition;
        this.panel = panel;
        this.field = field;
        this.payload = payload;
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public String owner() {
        return owner;
    }

    /** "settings" | "vehiclesetting". */
    public String surface() {
        return surface;
    }

    public String tab() {
        return tab;
    }

    /** Customer-supplied tab button label; null falls back to the raw tag. */
    public Lang tabTitle() {
        return tabTitle;
    }

    public String anchor() {
        return anchor;
    }

    public int position() {
        return position;
    }

    /** Display predicate like "drive-mode==outing"; null means always. */
    public String condition() {
        return condition;
    }

    /** Tab-page content; set only in tab mode. */
    public Panel panel() {
        return panel;
    }

    /** CheckboxSpec|RadioSpec|ButtonSpec|SectionSpec; set only in anchor mode. */
    public Object field() {
        return field;
    }

    /** Action identifier for button content; null otherwise. */
    public String payload() {
        return payload;
    }

    public boolean ownsTab() {
        return tab != null && anchor == null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Mount)) {
            return false;
        }
        Mount other = (Mount) o;
        return position == other.position
                && Objects.equals(owner, other.owner)
                && Objects.equals(surface, other.surface)
                && Objects.equals(tab, other.tab)
                && Objects.equals(tabTitle, other.tabTitle)
                && Objects.equals(anchor, other.anchor)
                && Objects.equals(condition, other.condition)
                && Objects.equals(panel, other.panel)
                && Objects.equals(field, other.field)
                && Objects.equals(payload, other.payload);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                owner, surface, tab, tabTitle, anchor, position, condition, panel, field, payload,
                kind);
    }

    @Override
    public String toString() {
        return "Mount{owner="
                + owner
                + ", surface="
                + surface
                + ", tab="
                + tab
                + ", anchor="
                + anchor
                + ", position="
                + position
                + ", condition="
                + condition
                + ", payload="
                + payload
                + '}';
    }

    /** Field keys of the mount content in order (validation and diff helper). */
    List<String> fieldKeys() {
        List<String> keys = new ArrayList<>();
        if (panel != null) {
            for (SectionSpec section : panel.sections()) {
                keys.add(section.key());
                if (section.headerCheckbox() != null) {
                    keys.add(section.headerCheckbox().key());
                }
                for (Field field : section.fields()) {
                    keys.add(fieldKey(field));
                }
            }
        } else if (field instanceof SectionSpec) {
            SectionSpec section = (SectionSpec) field;
            keys.add(section.key());
            if (section.headerCheckbox() != null) {
                keys.add(section.headerCheckbox().key());
            }
            for (Field f : section.fields()) {
                keys.add(fieldKey(f));
            }
        } else if (field != null) {
            keys.add(fieldKey((Field) field));
        }
        return keys;
    }

    private static String fieldKey(Field field) {
        if (field instanceof CheckboxSpec) {
            return ((CheckboxSpec) field).key();
        }
        if (field instanceof RadioSpec) {
            return ((RadioSpec) field).key();
        }
        return ((ButtonSpec) field).key();
    }
}
