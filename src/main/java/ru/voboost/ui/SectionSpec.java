package ru.voboost.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * A titled group of fields with an OEM category header.
 * Mirrors the OEM setting section container (rounded module background).
 */
public final class SectionSpec {
    private final String key;
    private Lang title;
    private Lang description;
    private CheckboxSpec headerCheckbox;
    private final List<Field> fields = new ArrayList<>();

    private SectionSpec(String key) {
        this.key = key;
    }

    public static SectionSpec of(String key) {
        return new SectionSpec(key);
    }

    public SectionSpec title(Lang t) {
        this.title = t;
        return this;
    }

    public SectionSpec description(Lang text) {
        this.description = text;
        return this;
    }

    /**
     * Optional whole-section toggle rendered into the OEM header switcher
     * (TitleSwitcherView). Independent of row fields; events dispatch under
     * its own key like any checkbox.
     */
    public SectionSpec headerCheckbox(CheckboxSpec c) {
        this.headerCheckbox = c;
        return this;
    }

    public SectionSpec checkbox(CheckboxSpec c) {
        fields.add(c);
        return this;
    }

    public SectionSpec radio(RadioSpec r) {
        fields.add(r);
        return this;
    }

    public SectionSpec button(ButtonSpec b) {
        fields.add(b);
        return this;
    }

    public String key() {
        return key;
    }

    public Lang title() {
        return title;
    }

    public Lang description() {
        return description;
    }

    public CheckboxSpec headerCheckbox() {
        return headerCheckbox;
    }

    public List<Field> fields() {
        return new ArrayList<>(fields);
    }
}
