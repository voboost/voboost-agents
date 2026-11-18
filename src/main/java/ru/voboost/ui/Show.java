package ru.voboost.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Builder producing a validated Mount and publishing it into State. Created
 * through {@code ctx.ui().show(surface, tab)} so the owner is the publishing
 * agent id. All rules are checked before any mutation: a failed publish
 * throws IllegalStateException and leaves State untouched.
 */
public final class Show {
    static final String SURFACE_SETTINGS = "settings";
    static final String SURFACE_VEHICLESETTING = "vehiclesetting";

    private static final Set<String> SURFACES = new HashSet<>();
    private static final int MIN_OPTIONS = 2;
    private static final int MAX_OPTIONS = 6;

    static {
        SURFACES.add(SURFACE_SETTINGS);
        SURFACES.add(SURFACE_VEHICLESETTING);
    }

    private final String owner;
    private final String surface;
    private final String tab;

    private int position = 50;
    private String anchor;
    private Lang tabTitle;
    private String condition;
    private String payload;
    private Panel panel;
    private Object field;
    private boolean screen;

    Show(String owner, String surface, String tab) {
        this.owner = owner;
        this.surface = surface;
        this.tab = tab;
    }

    public Show position(int v) {
        this.position = v;
        return this;
    }

    /** Tab-page content (tab mode). */
    public Show panel(Panel p) {
        this.panel = p;
        return this;
    }

    /** Sugar: panel(Panel.of().section(s)). */
    public Show section(SectionSpec s) {
        return panel(Panel.of().section(s));
    }

    /** Anchor-mode content: CheckboxSpec|RadioSpec|ButtonSpec|SectionSpec. */
    public Show field(Object f) {
        this.field = f;
        return this;
    }

    /** Sugar: field(b). */
    public Show button(ButtonSpec b) {
        return field(b);
    }

    /**
     * Tab button label (tab mode only). The customer-supplied display name of
     * the tab; resolved against the current language by the host hook, with
     * the raw tab tag as fallback.
     */
    public Show title(Lang label) {
        this.tabTitle = label;
        return this;
    }

    /** Switches to anchor mode: insert into a live node with this symbolic name. */
    public Show anchor(String name) {
        this.anchor = name;
        return this;
    }

    public Show when(String predicate) {
        this.condition = predicate;
        return this;
    }

    public Show payload(String p) {
        this.payload = p;
        return this;
    }

    /**
     * Screen semantics: clicking the anchor payload button opens the panel
     * rendered fullscreen by the OEM editor convention
     * (activity_individal_edit). Requires an anchor payload button plus panel
     * content; the materializer owns the OEM geometry, the agent owns the
     * data and events.
     */
    public Show screen() {
        this.screen = true;
        return this;
    }

    /**
     * Validates, installs the mount and wires its spec listeners as ONE
     * publication: a registration closed after a replacement publish removes
     * nothing (identity-based removal), and a replacement publish retires
     * exactly the previous publication's wiring (review-tail A1).
     */
    public Registration publish() {
        final List<Registration> wiring = new ArrayList<>();
        final Mount mount = build();
        wireSpecListeners(mount, wiring);
        return State.get().upsert(mount, wiring);
    }

    /** Package-private: build-and-validate without touching State (tests). */
    Mount toMount() {
        return build();
    }

    private Mount build() {
        require(isKey(owner), "owner '" + owner + "' is not a valid key");
        require(surface != null && SURFACES.contains(surface), "unknown surface: " + surface);
        if (tabTitle != null && anchor != null) {
            require(false, "title is only valid in tab mode");
        }
        if (anchor == null) {
            require(tab != null, "panel mode requires a tab");
            require(panel != null, "panel mode requires panel content");
            require(field == null, "panel and field are mutually exclusive");
        } else {
            // Anchors are symbolic resource-entry names of the host layout
            // (e.g. drive_mode_tip_container), so underscores are allowed
            // here, unlike agent/tab/field keys.
            require(
                    anchor.matches("^[a-z][a-z0-9_]{0,63}$"),
                    "anchor '" + anchor + "' is not a valid resource name");
            require(field != null, "anchor mode requires field content");
            if (screen) {
                // SCREEN: the anchor button (field) carries the payload and
                // the panel is the fullscreen content it opens.
                require(payload != null, "screen mode requires a payload");
                require(panel != null, "screen mode requires panel content");
            } else {
                require(panel == null, "panel and field are mutually exclusive");
            }
        }
        require(
                payload == null || field instanceof ButtonSpec,
                "payload is only valid with ButtonSpec content");
        if (screen) {
            require(anchor != null, "screen mode requires an anchor");
        }
        validateContent();
        return new Mount(
                owner,
                surface,
                tab,
                tabTitle,
                anchor,
                position,
                condition,
                panel,
                field,
                payload,
                screen ? Mount.Kind.SCREEN : anchor != null ? Mount.Kind.ANCHOR : Mount.Kind.TAB);
    }

    private void validateContent() {
        if (panel != null) {
            Set<String> sectionKeys = new HashSet<>();
            for (SectionSpec section : panel.sections()) {
                require(isKey(section.key()), "section key '" + section.key() + "' is invalid");
                require(sectionKeys.add(section.key()), "duplicate section key: " + section.key());
                Set<String> fieldKeys = new HashSet<>();
                if (section.headerCheckbox() != null) {
                    require(section.title() != null, "header checkbox requires a section title");
                    validateField(section.headerCheckbox(), fieldKeys);
                }
                for (Field f : section.fields()) {
                    validateField(f, fieldKeys);
                }
            }
        } else if (field instanceof SectionSpec) {
            SectionSpec section = (SectionSpec) field;
            require(isKey(section.key()), "section key '" + section.key() + "' is invalid");
            Set<String> fieldKeys = new HashSet<>();
            if (section.headerCheckbox() != null) {
                require(section.title() != null, "header checkbox requires a section title");
                validateField(section.headerCheckbox(), fieldKeys);
            }
            for (Field f : section.fields()) {
                validateField(f, fieldKeys);
            }
        } else if (field != null) {
            validateField((Field) field, new HashSet<>());
        }
    }

    private void validateField(Field f, Set<String> fieldKeys) {
        if (f instanceof CheckboxSpec) {
            CheckboxSpec c = (CheckboxSpec) f;
            require(isKey(c.key()), "checkbox key '" + c.key() + "' is invalid");
            require(c.label() != null, "checkbox '" + c.key() + "' has no label");
            require(fieldKeys.add(c.key()), "duplicate field key: " + c.key());
        } else if (f instanceof RadioSpec) {
            RadioSpec r = (RadioSpec) f;
            require(isKey(r.key()), "radio key '" + r.key() + "' is invalid");
            require(fieldKeys.add(r.key()), "duplicate field key: " + r.key());
            require(
                    r.options().size() >= MIN_OPTIONS && r.options().size() <= MAX_OPTIONS,
                    "radio '"
                            + r.key()
                            + "' needs "
                            + MIN_OPTIONS
                            + ".."
                            + MAX_OPTIONS
                            + " options");
            if (r.selected() != null) {
                require(
                        r.options().contains(r.selected()),
                        "radio '" + r.key() + "' selected not among options");
            }
        } else if (f instanceof ButtonSpec) {
            ButtonSpec b = (ButtonSpec) f;
            require(isKey(b.key()), "button key '" + b.key() + "' is invalid");
            require(b.label() != null, "button '" + b.key() + "' has no label");
            require(fieldKeys.add(b.key()), "duplicate field key: " + b.key());
        } else {
            throw new IllegalStateException("unknown field type: " + f);
        }
    }

    private void wireSpecListeners(Mount mount, List<Registration> wiring) {
        Events events = Events.get();
        List<SectionSpec> containers = new ArrayList<>();
        if (mount.panel() != null) {
            containers.addAll(mount.panel().sections());
        }
        if (mount.field() instanceof SectionSpec) {
            containers.add((SectionSpec) mount.field());
        }
        for (final SectionSpec section : containers) {
            if (section.headerCheckbox() != null) {
                wireField(section.headerCheckbox(), wiring);
            }
            for (Field f : section.fields()) {
                wireField(f, wiring);
            }
        }
        if (mount.field() instanceof Field) {
            wireField((Field) mount.field(), wiring);
        }
    }

    private void wireField(Field f, List<Registration> wiring) {
        Events events = Events.get();
        if (f instanceof CheckboxSpec) {
            final CheckboxSpec c = (CheckboxSpec) f;
            final BiConsumer<CheckboxSpec, Boolean> listener = c.expandListener();
            if (listener != null) {
                // EXPAND lane: only strict "expand:true"/"expand:false"
                // payloads; anything else is ignored without mutation.
                wiring.add(
                        events.on(
                                owner,
                                c.key(),
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        if (value == null) return;
                                        if ("expand:true".equals(value)) {
                                            listener.accept(c, Boolean.TRUE);
                                        } else if ("expand:false".equals(value)) {
                                            listener.accept(c, Boolean.FALSE);
                                        } // invalid payloads: no mutation, no callback
                                    }
                                }));
            }
            final BiConsumer<CheckboxSpec, Boolean> checkListener = c.checkListener();
            if (checkListener != null) {
                // CHECK lane: only strict "true"/"false" payloads.
                wiring.add(
                        events.on(
                                owner,
                                c.key(),
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        if (value == null || !c.enabled()) return;
                                        if ("true".equals(value)) {
                                            checkListener.accept(c, Boolean.TRUE);
                                        } else if ("false".equals(value)) {
                                            checkListener.accept(c, Boolean.FALSE);
                                        } // invalid payloads: no mutation, no callback
                                    }
                                }));
            }
        } else if (f instanceof RadioSpec) {
            final RadioSpec r = (RadioSpec) f;
            final BiConsumer<RadioSpec, String> listener = r.valueChangeListener();
            if (listener != null) {
                wiring.add(
                        events.on(
                                owner,
                                r.key(),
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        if (!r.enabled() || !r.options().contains(value)) return;
                                        r.selected(value);
                                        listener.accept(r, value);
                                    }
                                }));
            }
        } else if (f instanceof ButtonSpec) {
            final ButtonSpec b = (ButtonSpec) f;
            final Consumer<ButtonSpec> listener = b.clickListener();
            if (listener != null) {
                wiring.add(
                        events.on(
                                owner,
                                b.key(),
                                new Consumer<String>() {
                                    @Override
                                    public void accept(String value) {
                                        listener.accept(b);
                                    }
                                }));
            }
        }
    }

    private static boolean isKey(String key) {
        return key != null && key.matches("^[a-z][a-z0-9-]{0,31}$");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
