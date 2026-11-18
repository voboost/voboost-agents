package ru.voboost.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Container of a tab page: ordered sections. Spacing between modules is the
 * executor's composition concern, not data.
 */
public final class Panel {
    private final List<SectionSpec> sections = new ArrayList<>();

    public static Panel of() {
        return new Panel();
    }

    public Panel section(SectionSpec s) {
        sections.add(s);
        return this;
    }

    public List<SectionSpec> sections() {
        return new ArrayList<>(sections);
    }
}
