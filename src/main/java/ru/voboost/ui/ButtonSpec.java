package ru.voboost.ui;

import java.util.function.Consumer;

/**
 * A single action button (plain OEM button row, e.g. an anchored action like
 * the Outing "Configure" button).
 */
public final class ButtonSpec implements Field {
    private final String key;
    private Lang label;
    private boolean secondary;
    private boolean busy;
    private boolean busyText;
    private Lang description;
    private Consumer<ButtonSpec> clickListener;

    private ButtonSpec(String key) {
        this.key = key;
    }

    public static ButtonSpec of(String key, Lang label) {
        ButtonSpec button = new ButtonSpec(key);
        button.label = label;
        return button;
    }

    public ButtonSpec secondary(boolean v) {
        this.secondary = v;
        return this;
    }

    /** Replace the action label with the owning OEM progress indicator. */
    public ButtonSpec busy(boolean value) {
        busy = value;
        return this;
    }

    public boolean busy() {
        return busy;
    }

    /** Keep the caption beside the OEM progress indicator while busy. */
    public ButtonSpec busyText(boolean value) {
        busyText = value;
        return this;
    }

    public boolean busyText() {
        return busyText;
    }

    /** Sugar: wired into Events.on(owner, key) at publish time. */
    public ButtonSpec onClick(Consumer<ButtonSpec> listener) {
        this.clickListener = listener;
        return this;
    }

    Consumer<ButtonSpec> clickListener() {
        return clickListener;
    }

    public String key() {
        return key;
    }

    public Lang label() {
        return label;
    }

    public ButtonSpec description(Lang value) {
        description = value;
        return this;
    }

    public Lang description() {
        return description;
    }

    public boolean secondary() {
        return secondary;
    }
}
