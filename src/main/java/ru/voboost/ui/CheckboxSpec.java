package ru.voboost.ui;

import java.util.function.BiConsumer;

/**
 * Independent toggle: a row with a switch (OEM ItemSwitcherView semantics).
 * The checked value in the spec is the displayed state; the truth lives in the
 * customer's desired config, written by the listener.
 */
public final class CheckboxSpec implements Field {
    private final String key;
    private Lang label;
    private Lang description;
    private boolean checked;
    private boolean enabled = true;
    private BiConsumer<CheckboxSpec, Boolean> checkListener;
    private boolean expanded;
    private BiConsumer<CheckboxSpec, Boolean> expandListener;

    private CheckboxSpec(String key) {
        this.key = key;
    }

    public static CheckboxSpec of(String key, Lang label) {
        CheckboxSpec checkbox = new CheckboxSpec(key);
        checkbox.label = label;
        return checkbox;
    }

    public CheckboxSpec description(Lang d) {
        this.description = d;
        return this;
    }

    public CheckboxSpec checked(boolean v) {
        this.checked = v;
        return this;
    }

    public CheckboxSpec enabled(boolean value) {
        enabled = value;
        return this;
    }

    public boolean enabled() {
        return enabled;
    }

    /** Sugar: wired into Events.on(owner, key) at publish time. */
    public CheckboxSpec onCheck(BiConsumer<CheckboxSpec, Boolean> listener) {
        this.checkListener = listener;
        return this;
    }

    /**
     * Marks the row as a disclosure (expandable) row and wires the expand
     * listener. Wired into Events.on(owner, key) with the "expand:" payload
     * prefix at publish time (see Show routing).
     */
    public CheckboxSpec onExpand(BiConsumer<CheckboxSpec, Boolean> listener) {
        this.expandListener = listener;
        return this;
    }

    /** Displayed expansion state of the disclosure row. */
    public CheckboxSpec expanded(boolean v) {
        this.expanded = v;
        return this;
    }

    BiConsumer<CheckboxSpec, Boolean> checkListener() {
        return checkListener;
    }

    BiConsumer<CheckboxSpec, Boolean> expandListener() {
        return expandListener;
    }

    /** True when an expand listener is present (disclosure row). */
    public boolean hasDisclosure() {
        return expandListener != null;
    }

    public boolean expanded() {
        return expanded;
    }

    public String key() {
        return key;
    }

    public Lang label() {
        return label;
    }

    public Lang description() {
        return description;
    }

    public boolean checked() {
        return checked;
    }
}
