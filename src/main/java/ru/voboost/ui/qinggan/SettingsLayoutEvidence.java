package ru.voboost.ui.qinggan;

import java.util.ArrayList;
import java.util.List;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.pateo.material.widgets.QGRadioGroup;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;
import ru.voboost.ui.State;

/** Bounded read-only measurements of the current Settings publication and owned dialog. */
final class SettingsLayoutEvidence
        implements View.OnLayoutChangeListener,
                View.OnAttachStateChangeListener,
                android.view.ViewTreeObserver.OnPreDrawListener {
    private static final class Target {
        final String role, value;
        final TextView view;

        Target(String role, String value, TextView view) {
            this.role = role;
            this.value = value;
            this.view = view;
        }
    }

    private static final class Body {
        final String key;
        final int index;
        final ViewGroup view;

        Body(String key, int index, ViewGroup view) {
            this.key = key;
            this.index = index;
            this.view = view;
        }
    }

    private static final class Switch {
        final String key, section;
        final android.widget.CompoundButton view;
        final ViewGroup row;

        Switch(String key, String section, android.widget.CompoundButton view, ViewGroup row) {
            this.key = key;
            this.section = section;
            this.view = view;
            this.row = row;
        }
    }

    private final ViewGroup root;
    private final Panel panel;
    private final String owner, language, captureId, snapshotSha256, generationId, catalogSha256;
    private final long revision;
    private final List<Target> targets;
    private final List<Body> bodies = new ArrayList<>();
    private final List<Switch> switches = new ArrayList<>();
    private boolean closed;
    private String surface = "panel";
    private String phase = "after-layout";
    private android.app.Dialog dialog;
    private final long epoch = QingganExecutor.lifecycleEpoch();
    private final AgentProfile profile = AgentProfileState.latest();

    private SettingsLayoutEvidence(
            ViewGroup root, String owner, String language, Panel panel, List<Target> targets) {
        this.root = root;
        this.owner = owner;
        this.language = language;
        this.panel = panel;
        this.targets = targets;
        captureId = Long.toString(System.nanoTime());
        AgentProfile profile = AgentProfileState.latest();
        String identity = profile == null ? null : profile.snapshotIdentity();
        snapshotSha256 = identity == null ? "unavailable" : sha256(identity);
        generationId = identityField(identity, "generationId");
        catalogSha256 = identityField(identity, "catalogSha256");
        revision = profile == null ? -1L : profile.desiredRevision();
    }

    static void observe(ViewGroup root, String owner, String language, Panel panel) {
        observe(root, owner, language, panel, false);
    }

    static void captureAction(ViewGroup root, String owner, String language, Panel panel) {
        observe(root, owner, language, panel, true);
    }

    private static void observe(
            ViewGroup root, String owner, String language, Panel panel, boolean action) {
        if (!"settings".equals(owner)) return;
        List<Target> targets = new ArrayList<>();
        List<Body> bodies = new ArrayList<>();
        List<Switch> switches = new ArrayList<>();
        List<SectionSpec> sections = panel.sections();
        for (int index = 0; index < sections.size(); index++) {
            SectionSpec section = sections.get(index);

            View moduleView = root.getChildAt(index * 2);
            if (!(moduleView instanceof ViewGroup)) continue;
            ViewGroup module = (ViewGroup) moduleView;
            if (section.title() != null) {
                addSymbolic(
                        targets,
                        "section." + section.key() + ".title",
                        section.key(),
                        module.getChildAt(0),
                        "tv_header_title");
            }
            View contentView = module.getChildAt(section.title() == null ? 0 : 1);
            if (!(contentView instanceof ViewGroup)) continue;
            ViewGroup content = (ViewGroup) contentView;
            bodies.add(new Body(section.key(), index, content));
            if (section.description() != null)
                add(
                        targets,
                        "section." + section.key() + ".description",
                        section.key(),
                        content.getChildAt(0));
            int rowIndex = section.description() == null ? 0 : 1;
            int actionIndex = 0;
            for (int fieldIndex = 0; fieldIndex < section.fields().size(); fieldIndex++) {
                Field field = section.fields().get(fieldIndex);
                View rowView = content.getChildAt(rowIndex);
                boolean nextAction =
                        field instanceof ButtonSpec
                                && fieldIndex + 1 < section.fields().size()
                                && section.fields().get(fieldIndex + 1) instanceof ButtonSpec;
                if (!nextAction) rowIndex++;
                if (!(rowView instanceof ViewGroup)) continue;
                ViewGroup row = (ViewGroup) rowView;
                if (field instanceof RadioSpec) {
                    RadioSpec radio = (RadioSpec) field;
                    int child = 0;
                    if (radio.title() != null)
                        add(targets, radio.key() + ".title", radio.key(), row.getChildAt(child++));
                    if (radio.descriptionAbove() != null)
                        add(
                                targets,
                                radio.key() + ".descriptionAbove",
                                radio.key(),
                                row.getChildAt(child++));
                    View groupView =
                            row.getChildAt(
                                    radio.title() == null
                                            ? 0
                                            : radio.descriptionAbove() == null ? 1 : 2);
                    if (!(groupView instanceof QGRadioGroup)) continue;
                    QGRadioGroup group = (QGRadioGroup) groupView;
                    for (int option = 0; option < radio.options().size(); option++) {
                        View view = group.getChildAt(option);
                        if (view instanceof TextView)
                            targets.add(
                                    new Target(
                                            radio.key(),
                                            radio.options().get(option),
                                            (TextView) view));
                    }
                    if (radio.description() != null)
                        add(
                                targets,
                                radio.key() + ".description",
                                radio.key(),
                                row.getChildAt(child + 1));
                } else if (field instanceof CheckboxSpec) {
                    CheckboxSpec checkbox = (CheckboxSpec) field;
                    int switchId = Resource.id(row.getContext(), "id", "hint_switch_button");
                    View toggle = switchId == 0 ? null : row.findViewById(switchId);
                    if (toggle instanceof android.widget.CompoundButton
                            && toggle.getParent() instanceof ViewGroup)
                        switches.add(
                                new Switch(
                                        checkbox.key(),
                                        section.key(),
                                        (android.widget.CompoundButton) toggle,
                                        row));
                    addSymbolic(
                            targets,
                            "checkbox." + checkbox.key() + ".title",
                            checkbox.key(),
                            row,
                            "hint_switch_title");
                    if (checkbox.description() != null)
                        addSymbolic(
                                targets,
                                "checkbox." + checkbox.key() + ".description",
                                checkbox.key(),
                                row,
                                "hint_content_bottom");
                } else if (field instanceof ButtonSpec) {
                    ButtonSpec button = (ButtonSpec) field;
                    if (row.getChildAt(actionIndex) instanceof TextView)
                        targets.add(
                                new Target(
                                        button.key() + ".action",
                                        button.key(),
                                        (TextView) row.getChildAt(actionIndex)));
                    actionIndex++;
                    if (!nextAction
                            && button.description() != null
                            && row.getChildAt(actionIndex) instanceof TextView)
                        targets.add(
                                new Target(
                                        button.key() + ".status",
                                        "status",
                                        (TextView) row.getChildAt(actionIndex)));
                    if (!nextAction) actionIndex = 0;
                }
            }
        }
        if (targets.isEmpty() || targets.size() > 96) return;
        SettingsLayoutEvidence receipt =
                new SettingsLayoutEvidence(root, owner, language, panel, targets);
        receipt.bodies.addAll(bodies);
        receipt.switches.addAll(switches);
        if (action) receipt.phase = "pre-click";
        root.addOnLayoutChangeListener(receipt);
        root.addOnAttachStateChangeListener(receipt);
        root.getViewTreeObserver().addOnPreDrawListener(receipt);
        if (action) {
            receipt.onPreDraw();
            receipt.close();
        }
    }

    private static void add(List<Target> targets, String role, String value, View view) {
        if (view instanceof TextView) targets.add(new Target(role, value, (TextView) view));
    }

    private static void addSymbolic(
            List<Target> targets, String role, String value, View scope, String symbol) {
        int id = Resource.id(scope.getContext(), "id", symbol);
        if (id != 0) add(targets, role, value, scope.findViewById(id));
    }

    static void observeDialog(android.app.Dialog dialog) {
        AgentProfile profile = AgentProfileState.latest();
        if (profile == null || dialog.getWindow() == null) return;
        View decor = dialog.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return;
        for (Mount mount : State.get().latest()) {
            if (!"settings".equals(mount.owner()) || mount.panel() == null) continue;
            List<Target> targets = new ArrayList<>();
            addSymbolic(targets, "dialog.confirm", "confirm", decor, "button1");
            addSymbolic(targets, "dialog.cancel", "cancel", decor, "button2");
            if (targets.size() != 2 || targets.get(0).view == targets.get(1).view) return;
            SettingsLayoutEvidence receipt =
                    new SettingsLayoutEvidence(
                            (ViewGroup) decor,
                            "settings",
                            QingganExecutor.effectiveLanguage(),
                            mount.panel(),
                            targets);
            receipt.surface = "dialog";
            receipt.phase = "pre-click";
            receipt.dialog = dialog;
            decor.addOnLayoutChangeListener(receipt);
            decor.addOnAttachStateChangeListener(receipt);
            decor.getViewTreeObserver().addOnPreDrawListener(receipt);
            return;
        }
    }

    @Override
    public void onLayoutChange(
            View view,
            int left,
            int top,
            int right,
            int bottom,
            int oldLeft,
            int oldTop,
            int oldRight,
            int oldBottom) {
        if (closed) return;
        if (!QingganExecutor.active()
                || QingganExecutor.lifecycleEpoch() != epoch
                || AgentProfileState.latest() != profile
                || !published()
                || (dialog != null && !dialog.isShowing())) {
            close();
            return;
        }
        if (root.getWidth() <= 0) return;
        for (Target target : targets)
            if (target.view.getWidth() <= 0 || target.view.getLayout() == null) return;
        for (Body body : bodies)
            if (body.view.getWidth() <= 0 || body.view.getHeight() <= 0) return;
        for (Switch toggle : switches)
            if (toggle.view.getWidth() <= 0 || toggle.view.getHeight() <= 0) return;
        close();
        AgentDiagnostics.info(
                "ui-qinggan",
                "ui.layout.capture",
                "measured",
                "captureId",
                captureId,
                "desiredRevision",
                Long.toString(revision),
                "snapshotSha256",
                snapshotSha256,
                "generationId",
                generationId,
                "catalogSha256",
                catalogSha256,
                "effectiveLanguage",
                language,
                "count",
                targets.size(),
                "rootWidth",
                root.getWidth(),
                "surface",
                surface,
                "phase",
                phase,
                "sections",
                "panel".equals(surface) ? panel.sections().size() : 0);
        if ("panel".equals(surface)) {
            for (int index = 0; index < panel.sections().size(); index++) {
                View section = root.getChildAt(index * 2);
                AgentDiagnostics.info(
                        "ui-qinggan",
                        "ui.layout.section",
                        "measured",
                        "captureId",
                        captureId,
                        "key",
                        panel.sections().get(index).key(),
                        "index",
                        index,
                        "top",
                        section.getTop(),
                        "bottom",
                        section.getBottom(),
                        "width",
                        section.getWidth(),
                        "height",
                        section.getHeight(),
                        "gapBefore",
                        index == 0
                                ? section.getTop()
                                : section.getTop() - root.getChildAt((index - 1) * 2).getBottom(),
                        "rootHeight",
                        root.getHeight());
            }
        }
        int[] rootLocation = new int[2];
        root.getLocationOnScreen(rootLocation);
        AgentDiagnostics.info(
                "ui-qinggan",
                "ui.layout.root",
                "measured",
                "captureId",
                captureId,
                "rootIdentity",
                dumpIdentity(root),
                "screenX",
                rootLocation[0],
                "screenY",
                rootLocation[1]);
        for (Body body : bodies) {
            captureIdentity("section." + body.key + ".body", body.key, body.view);
            ViewGroup viewBody = body.view;
            int measuredTop = topInRoot(viewBody);
            int children = viewBody.getChildCount();
            AgentDiagnostics.info(
                    "ui-qinggan",
                    "ui.layout.section.body",
                    "measured",
                    "captureId",
                    captureId,
                    "key",
                    body.key,
                    "index",
                    body.index,
                    "top",
                    measuredTop,
                    "bottom",
                    measuredTop + viewBody.getHeight(),
                    "width",
                    viewBody.getWidth(),
                    "height",
                    viewBody.getHeight(),
                    "paddingTop",
                    viewBody.getPaddingTop(),
                    "paddingBottom",
                    viewBody.getPaddingBottom(),
                    "firstChildTop",
                    children == 0 ? -1 : viewBody.getChildAt(0).getTop(),
                    "lastChildBottom",
                    children == 0 ? -1 : viewBody.getChildAt(children - 1).getBottom(),
                    "class",
                    viewBody.getClass().getName());
        }
        for (Switch toggle : switches) {
            captureIdentity("checkbox." + toggle.key + ".control", toggle.key, toggle.view);
            ViewGroup parent = (ViewGroup) toggle.view.getParent();
            int measuredTop = topInRoot(toggle.view),
                    parentTop = topInRoot(parent),
                    rowTop = topInRoot(toggle.row);
            AgentDiagnostics.info(
                    "ui-qinggan",
                    "ui.layout.checkbox",
                    "measured",
                    "captureId",
                    captureId,
                    "key",
                    toggle.key,
                    "section",
                    toggle.section,
                    "width",
                    toggle.view.getWidth(),
                    "height",
                    toggle.view.getHeight(),
                    "top",
                    measuredTop,
                    "bottom",
                    measuredTop + toggle.view.getHeight(),
                    "parentTop",
                    parentTop,
                    "parentBottom",
                    parentTop + parent.getHeight(),
                    "parentPaddingTop",
                    parent.getPaddingTop(),
                    "rowTop",
                    rowTop,
                    "rowBottom",
                    rowTop + toggle.row.getHeight());
        }
        for (Target target : targets) {
            captureIdentity(target.role, target.value, target.view);
            TextView text = target.view;
            android.text.Layout layout = text.getLayout();
            int ellipsis = 0;
            for (int line = 0; line < layout.getLineCount(); line++)
                ellipsis += layout.getEllipsisCount(line);
            int targetTop = topInRoot(text);
            AgentDiagnostics.info(
                    "ui-qinggan",
                    "ui.layout",
                    "measured",
                    "captureId",
                    captureId,
                    "role",
                    target.role,
                    "value",
                    target.value,
                    "width",
                    text.getWidth(),
                    "min_width",
                    text.getMinWidth(),
                    "padding_left",
                    text.getCompoundPaddingLeft(),
                    "padding_right",
                    text.getCompoundPaddingRight(),
                    "caption_px",
                    Math.ceil(text.getPaint().measureText(text.getText().toString())),
                    "top",
                    targetTop,
                    "bottom",
                    targetTop + text.getHeight(),
                    "lines",
                    layout.getLineCount(),
                    "ellipsis",
                    ellipsis);
            AgentDiagnostics.info(
                    "ui-qinggan",
                    "ui.layout.geometry",
                    "measured",
                    "captureId",
                    captureId,
                    "role",
                    target.role,
                    "value",
                    target.value,
                    "height",
                    text.getHeight(),
                    "left",
                    leftInRoot(text),
                    "right",
                    leftInRoot(text) + text.getWidth(),
                    "parentWidth",
                    text.getParent() instanceof View ? ((View) text.getParent()).getWidth() : -1,
                    "class",
                    text.getClass().getName(),
                    "textSize",
                    text.getTextSize(),
                    "paddingTop",
                    text.getCompoundPaddingTop(),
                    "paddingBottom",
                    text.getCompoundPaddingBottom(),
                    "layoutWidth",
                    layout.getWidth());
        }
    }

    // ViewDebug API28/API30 uses getClass().getName() + '@' + toHexString(view.hashCode()).
    private static String dumpIdentity(View view) {
        return view.getClass().getName() + "@" + Integer.toHexString(view.hashCode());
    }

    private void captureIdentity(String role, String value, View view) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        AgentDiagnostics.info(
                "ui-qinggan",
                "ui.layout.identity",
                "measured",
                "captureId",
                captureId,
                "role",
                role,
                "value",
                value,
                "viewIdentity",
                dumpIdentity(view),
                "rootIdentity",
                dumpIdentity(root),
                "screenX",
                location[0],
                "screenY",
                location[1]);
    }

    @Override
    public boolean onPreDraw() {
        onLayoutChange(root, 0, 0, root.getWidth(), root.getHeight(), 0, 0, 0, 0);
        return true;
    }

    private static String identityField(String identity, String key) {
        if (identity == null) return "unavailable";
        try {
            Object field = new org.json.JSONObject(identity).opt(key);
            return field instanceof String && ((String) field).matches("[0-9a-f]{64}")
                    ? (String) field
                    : "unavailable";
        } catch (org.json.JSONException malformed) {
            return "unavailable";
        }
    }

    private static String sha256(String identity) {
        try {
            byte[] digest =
                    java.security.MessageDigest.getInstance("SHA-256")
                            .digest(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte value : digest) {
                hex.append(Character.forDigit((value >>> 4) & 15, 16));
                hex.append(Character.forDigit(value & 15, 16));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("layout-snapshot-sha256-unavailable", impossible);
        }
    }

    private boolean published() {
        for (Mount mount : State.get().latest()) {
            if (owner.equals(mount.owner()) && mount.panel() == panel) return true;
        }
        return false;
    }

    private int leftInRoot(View target) {
        int left = 0;
        View current = target;
        for (int count = 0; count < 16 && current != root; count++) {
            left += current.getLeft();
            if (!(current.getParent() instanceof View)) return -1;
            current = (View) current.getParent();
        }
        return current == root ? left : -1;
    }

    private int topInRoot(View target) {
        int top = 0;
        View current = target;
        for (int count = 0; count < 16 && current != root; count++) {
            top += current.getTop();
            if (!(current.getParent() instanceof View)) return -1;
            current = (View) current.getParent();
        }
        return current == root ? top : -1;
    }

    private void close() {
        closed = true;
        root.removeOnLayoutChangeListener(this);
        root.removeOnAttachStateChangeListener(this);
        if (root.getViewTreeObserver().isAlive())
            root.getViewTreeObserver().removeOnPreDrawListener(this);
    }

    @Override
    public void onViewAttachedToWindow(View view) {}

    @Override
    public void onViewDetachedFromWindow(View view) {
        close();
    }
}
