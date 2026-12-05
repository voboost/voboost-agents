package ru.voboost.ui.qinggan;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;

/**
 * Materializer: Panel/Field specs to OEM-identical views by direct calls into
 * the host process widget classes. Source-derived section and trailing panel
 * gaps belong to this composition layer. Theme pass runs over the composed tree
 * (skin backgrounds and updateTheme), matching how OEM fragments skin
 * themselves.
 *
 */
public final class Composer {

    private static final class Composed {
        final String owner;
        final Panel panel;
        final String language;
        long refreshGeneration;

        Composed(String owner, Panel panel, String language) {
            this.owner = owner;
            this.panel = panel;
            this.language = language;
        }
    }

    private Composer() {}

    /** Composes a full tab-page panel (case 1/3 content root); Setting variant. */
    public static View compose(Context context, String language, String owner, Panel panel) {
        return compose(context, language, owner, panel, "settings");
    }

    /** Composes a full tab-page panel for the given surface. */
    public static View compose(
            Context context, String language, String owner, Panel panel, String surface) {
        long started = System.nanoTime();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT));
        boolean first = true;
        for (SectionSpec section : panel.sections()) {
            if (!first) {
                root.addView(spacer(context));
            }
            first = false;
            root.addView(Section.compose(context, language, owner, section, surface));
        }
        // OEM pages close with a trailing 25dp spacer after the last module
        // (fragment_display.xml scroll content ends with <View height=25dp>).
        if (!first) {
            root.addView(spacer(context, ComponentSpacing.PANEL_BOTTOM));
        }
        root.setTag(new Composed(owner, panel, language));
        Theme.apply(root);
        SettingsLayoutEvidence.observe(root, owner, language, panel);
        observeRender(root, language, started, "ui.compose");
        return root;
    }

    /** Reuses compatible section/control topology for confirmed and terminal publications. */
    static boolean refresh(View view, String language, String owner, Panel panel) {
        if (!(view instanceof LinearLayout) || !(view.getTag() instanceof Composed)) return false;
        Composed previous = (Composed) view.getTag();
        if (!owner.equals(previous.owner) || !compatible(previous.panel, panel)) return false;
        final long generation = ++previous.refreshGeneration;
        final android.animation.ValueAnimator animator = activeAnimator(view);
        if (!language.equals(previous.language) && view.isAttachedToWindow() && animator != null) {
            final View pendingView = view;
            final String pendingLanguage = language;
            final String pendingOwner = owner;
            final Panel pendingPanel = panel;
            final Composed pendingPrevious = previous;
            animator.addListener(
                    new android.animation.AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(android.animation.Animator animation) {
                            animation.removeListener(this);
                            pendingView.post(
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            if (pendingView.getTag() != pendingPrevious
                                                    || pendingPrevious.refreshGeneration
                                                            != generation
                                                    || !pendingView.isAttachedToWindow()
                                                    || !published(pendingOwner, pendingPanel))
                                                return;
                                            refresh(
                                                    pendingView,
                                                    pendingLanguage,
                                                    pendingOwner,
                                                    pendingPanel);
                                        }
                                    });
                        }
                    });
            return true;
        }
        long started = System.nanoTime();
        LinearLayout root = (LinearLayout) view;
        for (int index = 0; index < panel.sections().size(); index++) {
            Section.refresh(
                    root.getChildAt(index * 2),
                    previous.language,
                    language,
                    owner,
                    panel.sections().get(index));
        }
        root.setTag(new Composed(owner, panel, language));
        // Updating OEM drawables during a state receipt resets the animated switch position.
        if (!language.equals(previous.language)) Theme.apply(root);
        SettingsLayoutEvidence.observe(root, owner, language, panel);
        observeRender(root, language, started, "ui.render");
        return true;
    }

    private static android.animation.ValueAnimator activeAnimator(View view) {
        if (view instanceof com.pateo.material.widgets.QGRadioGroup) {
            return Radio.activeAnimator((com.pateo.material.widgets.QGRadioGroup) view);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                android.animation.ValueAnimator animator = activeAnimator(group.getChildAt(index));
                if (animator != null) return animator;
            }
        }
        return null;
    }

    private static boolean published(String owner, Panel panel) {
        for (ru.voboost.ui.Mount mount : ru.voboost.ui.State.get().latest()) {
            if (owner.equals(mount.owner()) && mount.panel() == panel) return true;
        }
        return false;
    }

    static void captureAction(View action) {
        View current = action;
        for (int depth = 0; depth < 16; depth++) {
            if (current instanceof android.view.ViewGroup && current.getTag() instanceof Composed) {
                Composed composed = (Composed) current.getTag();
                SettingsLayoutEvidence.captureAction(
                        (android.view.ViewGroup) current,
                        composed.owner,
                        QingganExecutor.effectiveLanguage(),
                        composed.panel);
                return;
            }
            if (!(current.getParent() instanceof View)) return;
            current = (View) current.getParent();
        }
    }

    private static boolean compatible(Panel before, Panel after) {
        if (before.sections().size() != after.sections().size()) return false;
        for (int index = 0; index < before.sections().size(); index++) {
            SectionSpec left = before.sections().get(index), right = after.sections().get(index);
            if (!left.key().equals(right.key())
                    || present(left.title()) != present(right.title())
                    || present(left.headerCheckbox()) != present(right.headerCheckbox()))
                return false;
            for (ru.voboost.ui.Field old : left.fields()) {
                if (!(old instanceof RadioSpec)) continue;
                for (ru.voboost.ui.Field next : right.fields()) {
                    if (next instanceof RadioSpec
                            && ((RadioSpec) old).key().equals(((RadioSpec) next).key())
                            && !((RadioSpec) old).options().equals(((RadioSpec) next).options()))
                        return false;
                }
            }
        }

        return true;
    }

    private static boolean present(Object value) {
        return value != null;
    }

    private static void observeRender(View root, String language, long started, String event) {
        android.os.LocaleList locales =
                root.getContext().getResources().getConfiguration().getLocales();
        ru.voboost.agents.AgentDiagnostics.info(
                "ui-qinggan",
                event,
                "complete",
                "effectiveLanguage",
                language,
                "defaultLocale",
                java.util.Locale.getDefault().toLanguageTag(),
                "resourceLocale",
                locales.isEmpty() ? "unknown" : locales.get(0).toLanguageTag(),
                "elapsed_ms",
                (System.nanoTime() - started) / 1_000_000L);
    }

    /**
     * Public re-entry for the executor hook: re-runs the theme pass over an
     * already composed tree (host theme-change seam).
     */
    public static void retheme(View root) {
        Theme.apply(root);
    }

    /** Composes a single field or section (anchor mode); Setting variant. */
    public static View composeField(
            Context context, String language, String owner, Object content) {
        return composeField(context, language, owner, content, "settings");
    }

    /** Composes a single field or section (anchor mode) for the given surface. */
    public static View composeField(
            Context context, String language, String owner, Object content, String surface) {
        if (content instanceof SectionSpec) {
            return Section.compose(context, language, owner, (SectionSpec) content, surface);
        }
        if (content instanceof CheckboxSpec) {
            return Checkbox.compose(context, language, owner, (CheckboxSpec) content, surface);
        }
        if (content instanceof RadioSpec) {
            return Radio.compose(context, language, owner, (RadioSpec) content);
        }
        if (content instanceof ButtonSpec) {
            return Button.compose(context, language, owner, (ButtonSpec) content);
        }
        return null;
    }

    private static View spacer(Context context) {
        return spacer(context, ComponentSpacing.SECTION_GAP);
    }

    private static View spacer(Context context, int height) {
        View gap = new View(context);
        gap.setLayoutParams(
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height));
        return gap;
    }
}
