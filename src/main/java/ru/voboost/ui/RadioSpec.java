package ru.voboost.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Single choice rendered as an OEM segmented control (QGRadioGroup with
 * BoldRadioButton children).
 */
public final class RadioSpec implements Field {
    private final String key;
    private Lang title;
    private Lang descriptionAbove;
    private Lang description;
    private boolean descriptionBeside;
    private final java.util.Map<String, Lang> optionDescriptions = new java.util.LinkedHashMap<>();
    private final Map<String, Lang> options = new LinkedHashMap<>();
    private String selected;
    private boolean enabled = true;
    private BiConsumer<RadioSpec, String> valueChangeListener;

    private RadioSpec(String key) {
        this.key = key;
    }

    public static RadioSpec of(String key) {
        return new RadioSpec(key);
    }

    public RadioSpec title(Lang t) {
        if (descriptionBeside && t != null) {
            throw new IllegalArgumentException("beside radio descriptions cannot have a title");
        }
        this.title = t;
        return this;
    }

    public RadioSpec descriptionAbove(Lang t) {
        if (descriptionBeside && t != null) {
            throw new IllegalArgumentException(
                    "beside radio descriptions cannot have an above hint");
        }
        this.descriptionAbove = t;
        return this;
    }

    public RadioSpec description(Lang t) {
        this.descriptionBeside = false;
        this.description = t;
        return this;
    }

    /** Places a short description beside the control, using the shared row spacing. */
    public RadioSpec descriptionBeside(Lang text) {
        if (title != null || descriptionAbove != null) {
            throw new IllegalArgumentException("beside radio descriptions require a single row");
        }
        this.description = text;
        this.descriptionBeside = true;
        return this;
    }

    public boolean hasDescriptionBeside() {
        return descriptionBeside;
    }

    public RadioSpec option(String value, Lang label) {
        if (options.put(value, label) != null) {
            throw new IllegalArgumentException("Duplicate radio option: " + value);
        }
        return this;
    }

    public RadioSpec optionDescription(String value, Lang text) {
        if (!options.containsKey(value) || text == null) {
            throw new IllegalArgumentException(
                    "radio option description requires a declared option");
        }
        optionDescriptions.put(value, text);
        return this;
    }

    public RadioSpec selected(String value) {
        this.selected = value;
        return this;
    }

    public RadioSpec enabled(boolean value) {
        enabled = value;
        return this;
    }

    public boolean enabled() {
        return enabled;
    }

    /** Sugar: wired into Events.on(owner, key) at publish time. */
    public RadioSpec onValueChange(BiConsumer<RadioSpec, String> listener) {
        this.valueChangeListener = listener;
        return this;
    }

    BiConsumer<RadioSpec, String> valueChangeListener() {
        return valueChangeListener;
    }

    public String key() {
        return key;
    }

    public Lang title() {
        return title;
    }

    public Lang descriptionAbove() {
        return descriptionAbove;
    }

    public Lang description() {
        Lang selectedDescription = optionDescriptions.get(selected);
        return selectedDescription == null ? description : selectedDescription;
    }

    /** Option values in insertion order; labels resolved by label(value). */
    public List<String> options() {
        return new ArrayList<>(options.keySet());
    }

    public Lang label(String value) {
        return options.get(value);
    }

    public String selected() {
        return selected;
    }
}
