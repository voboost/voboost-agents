package ru.voboost.ui.qinggan;

import android.content.Context;
import android.content.res.TypedArray;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.qinggan.setting.netlib.widget.TitleSwitcherView;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Field;
import ru.voboost.ui.SectionSpec;

/** Setting module card with OEM TitleSwitcherView header and owned action rows. */
final class Section {
    private Section() {}

    /** Setting variant (kept for existing callers). */
    static View compose(Context context, String language, String owner, SectionSpec spec) {
        return compose(context, language, owner, spec, "settings");
    }

    static View compose(
            Context context, String language, String owner, SectionSpec spec, String surface) {
        LinearLayout module = new LinearLayout(context);
        module.setOrientation(LinearLayout.VERTICAL);
        module.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        Theme.skinBackground(module, "fragment_setting_module_bg");
        android.animation.LayoutTransition transition = new android.animation.LayoutTransition();
        transition.enableTransitionType(android.animation.LayoutTransition.CHANGING);
        module.setLayoutTransition(transition);
        if (spec.title() != null) {
            // OEM sections always carry a TitleSwitcherView header, but the
            // widget renders an empty bar when both title and switcher are
            // absent. Skip it entirely then: the OEM radio-group-only blocks
            // (e.g. drive-mode style screens) stand alone without a header.
            module.addView(settingHeader(context, language, owner, spec));
        }

        // One section-owned content inset; child rows never repeat it.
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        content.setPadding(0, ComponentSpacing.SECTION_TOP, 0, ComponentSpacing.SECTION_BOTTOM);
        module.addView(content);
        content.setLayoutTransition(new android.animation.LayoutTransition());
        populate(content, context, language, owner, spec, surface);
        content.setVisibility(collapsed(spec) ? View.GONE : View.VISIBLE);
        if (spec.headerCheckbox() != null) {
            SectionMotion motion = SectionMotion.create(module, content, !collapsed(spec));
            if (motion != null) {
                module.setLayoutTransition(null);
                module.setTag(motion);
            }
        }
        content.setTag(spec);
        return module;
    }

    static void refresh(View view, String language, String owner, SectionSpec spec) {
        refresh(view, language, language, owner, spec);
    }

    static void refresh(
            View view, String previousLanguage, String language, String owner, SectionSpec spec) {
        LinearLayout module = (LinearLayout) view;
        int index = spec.title() == null ? 0 : 1;
        LinearLayout content = (LinearLayout) module.getChildAt(index);
        SectionSpec previous = (SectionSpec) content.getTag();
        if (spec.title() != null) {
            TitleSwitcherView header = (TitleSwitcherView) module.getChildAt(0);
            String title = spec.title().resolve(language);
            if (!title.equals(previous.title().resolve(previousLanguage))) header.setTitleTv(title);
            refreshHeaderSwitcher(header, owner, previous, spec);
        }
        if (!sameFields(previous, spec))
            reconcile(content, view.getContext(), language, owner, previous, spec);
        index = spec.description() == null ? 0 : 1;
        if (spec.description() != null)
            ((android.widget.TextView) content.getChildAt(0))
                    .setText(spec.description().resolve(language));
        java.util.List<Field> fields = spec.fields();
        for (int fieldIndex = 0; fieldIndex < fields.size(); fieldIndex++) {
            Field field = fields.get(fieldIndex);
            View row = content.getChildAt(index++);
            if (field instanceof ru.voboost.ui.RadioSpec) {
                Radio.refresh(row, language, (ru.voboost.ui.RadioSpec) field);
            } else if (field instanceof ru.voboost.ui.CheckboxSpec) {
                Checkbox.refresh(row, language, owner, (ru.voboost.ui.CheckboxSpec) field);
            } else if (field instanceof ButtonSpec) {
                LinearLayout action = (LinearLayout) row;
                int child = 0;
                do {
                    Button.refresh(
                            (Button.ActionButton) action.getChildAt(child++),
                            language,
                            (ButtonSpec) fields.get(fieldIndex));
                    fieldIndex++;
                } while (fieldIndex < fields.size()
                        && fields.get(fieldIndex) instanceof ButtonSpec);
                ButtonSpec last = (ButtonSpec) fields.get(--fieldIndex);
                if (last.description() != null)
                    ((android.widget.TextView) action.getChildAt(child))
                            .setText(last.description().resolve(language));
            }
        }
        content.setTag(spec);
        if (module.getTag() instanceof SectionMotion)
            ((SectionMotion) module.getTag()).update(!collapsed(spec));
        else content.setVisibility(collapsed(spec) ? View.GONE : View.VISIBLE);
    }

    private static boolean collapsed(SectionSpec spec) {
        return spec.headerCheckbox() != null && !spec.headerCheckbox().checked();
    }

    private static boolean sameFields(SectionSpec before, SectionSpec after) {
        if ((before.description() == null) != (after.description() == null)
                || before.fields().size() != after.fields().size()) return false;
        for (int i = 0; i < before.fields().size(); i++) {
            Field left = before.fields().get(i), right = after.fields().get(i);
            if (!sameField(left, right)) return false;
        }

        return true;
    }

    private static boolean sameField(Field left, Field right) {
        if (left.getClass() != right.getClass() || !fieldKey(left).equals(fieldKey(right)))
            return false;
        if (left instanceof ru.voboost.ui.RadioSpec) {
            ru.voboost.ui.RadioSpec a = (ru.voboost.ui.RadioSpec) left,
                    b = (ru.voboost.ui.RadioSpec) right;
            if (!a.options().equals(b.options())
                    || a.hasDescriptionBeside() != b.hasDescriptionBeside()
                    || (a.title() == null) != (b.title() == null)
                    || (a.descriptionAbove() == null) != (b.descriptionAbove() == null)
                    || (a.description() == null) != (b.description() == null)) return false;
        } else if (left instanceof ru.voboost.ui.CheckboxSpec) {
            ru.voboost.ui.CheckboxSpec a = (ru.voboost.ui.CheckboxSpec) left,
                    b = (ru.voboost.ui.CheckboxSpec) right;
            if (a.hasDisclosure() != b.hasDisclosure()
                    || (a.description() == null) != (b.description() == null)) return false;
        } else if ((((ButtonSpec) left).description() == null)
                != (((ButtonSpec) right).description() == null)) return false;
        return true;
    }

    private static String fieldKey(Field field) {
        if (field instanceof ru.voboost.ui.CheckboxSpec)
            return ((ru.voboost.ui.CheckboxSpec) field).key();
        if (field instanceof ru.voboost.ui.RadioSpec)
            return ((ru.voboost.ui.RadioSpec) field).key();
        return ((ButtonSpec) field).key();
    }

    private static void reconcile(
            LinearLayout content,
            Context context,
            String language,
            String owner,
            SectionSpec before,
            SectionSpec after) {
        java.util.Map<String, View> existing = new java.util.HashMap<>();
        int oldIndex = before.description() == null ? 0 : 1;
        java.util.List<Field> oldFields = before.fields();
        for (int i = 0; i < oldFields.size(); i++) {
            Field field = oldFields.get(i);
            existing.put(fieldKey(field), content.getChildAt(oldIndex++));
            if (field instanceof ButtonSpec)
                while (i + 1 < oldFields.size() && oldFields.get(i + 1) instanceof ButtonSpec) i++;
        }
        java.util.List<View> desired = new java.util.ArrayList<>();
        if (after.description() != null) {
            View description =
                    before.description() == null
                            ? descriptionHint(context, language, after)
                            : content.getChildAt(0);
            desired.add(description);
        }
        java.util.List<Field> fields = after.fields();
        for (int i = 0; i < fields.size(); i++) {
            Field field = fields.get(i);
            View row = existing.get(fieldKey(field));
            if (row != null) {
                Field prior = null;
                for (Field candidate : oldFields)
                    if (fieldKey(candidate).equals(fieldKey(field))) prior = candidate;
                if (prior == null || !sameField(prior, field)) row = null;
            }
            if (field instanceof ButtonSpec) {
                java.util.List<ButtonSpec> actions = new java.util.ArrayList<>();
                do {
                    actions.add((ButtonSpec) fields.get(i++));
                } while (i < fields.size() && fields.get(i) instanceof ButtonSpec);
                i--;
                // Action groups are tiny and their count/description determines their shape.
                if (row == null
                        || !sameActionGroup(oldFields, actions)
                        || ((ViewGroup) row).getChildCount()
                                != actions.size()
                                        + (actions.get(actions.size() - 1).description() == null
                                                ? 0
                                                : 1))
                    row = actionRow(context, language, owner, actions);
            } else if (row == null)
                row = Composer.composeField(context, language, owner, field, "settings");
            desired.add(row);
        }
        for (int i = content.getChildCount() - 1; i >= 0; i--)
            if (!desired.contains(content.getChildAt(i))) content.removeViewAt(i);
        for (int i = 0; i < desired.size(); i++) {
            View child = desired.get(i);
            if (content.getChildAt(i) == child) continue;
            if (child.getParent() == content) content.removeView(child);
            content.addView(child, i);
        }
    }

    private static boolean sameActionGroup(
            java.util.List<Field> oldFields, java.util.List<ButtonSpec> actions) {
        int start = -1;
        for (int i = 0; i < oldFields.size(); i++)
            if (fieldKey(oldFields.get(i)).equals(actions.get(0).key())) start = i;
        if (start < 0) return false;
        for (int i = 0; i < actions.size(); i++) {
            if (start + i >= oldFields.size()
                    || !(oldFields.get(start + i) instanceof ButtonSpec)
                    || !sameField(oldFields.get(start + i), actions.get(i))) return false;
        }
        return start + actions.size() == oldFields.size()
                || !(oldFields.get(start + actions.size()) instanceof ButtonSpec);
    }

    private static void populate(
            LinearLayout content,
            Context context,
            String language,
            String owner,
            SectionSpec spec,
            String surface) {
        View description = descriptionHint(context, language, spec);
        if (description != null) content.addView(description);
        java.util.List<Field> fields = spec.fields();
        for (int i = 0; i < fields.size(); i++) {
            Field field = fields.get(i);
            if (field instanceof ButtonSpec) {
                java.util.List<ButtonSpec> actions = new java.util.ArrayList<>();
                do {
                    actions.add((ButtonSpec) fields.get(i++));
                } while (i < fields.size() && fields.get(i) instanceof ButtonSpec);
                i--;
                content.addView(actionRow(context, language, owner, actions));
            } else {
                View row = Composer.composeField(context, language, owner, field, surface);
                if (row != null) content.addView(row);
            }
        }
    }

    /** Status text uses the owning OEM style and component description-above spacing. */
    static View descriptionHint(Context context, String language, SectionSpec spec) {
        if (spec.description() == null) {
            return null;
        }
        int styleId = Resource.id(context, "style", "text_half_alpha");
        if (styleId == 0) {
            return null;
        }
        android.widget.TextView hint = new android.widget.TextView(context, null, 0, styleId);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        TypedArray placement =
                context.obtainStyledAttributes(
                        styleId, new int[] {android.R.attr.layout_marginStart});
        params.setMarginStart(placement.getDimensionPixelSize(0, 0));
        params.topMargin = ComponentSpacing.BUTTON_DESCRIPTION_TOP;
        params.bottomMargin = ComponentSpacing.BUTTON_DESCRIPTION_BOTTOM;
        placement.recycle();
        hint.setLayoutParams(params);
        hint.setText(spec.description().resolve(language));
        Theme.skinTextColor(hint, "theme_80_title");
        return hint;
    }

    /**
     * The owning OEM action row, resolved structurally and symbolically from
     * the host package by {@link OemActionStyle} (remediation 2026-10-04
     * R18): row geometry is the owning layout's own declaration, the action
     * takes the owning style's size contract with the row's start inset.
     * Baseline alignment stays off so the owning style's center_vertical
     * gravity positions the action, not the text baseline.
     */
    private static View actionRow(
            Context context, String language, String owner, java.util.List<ButtonSpec> buttons) {
        ButtonSpec spec = buttons.get(buttons.size() - 1);
        OemActionStyle.Action action = OemActionStyle.resolve(context);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(action.rowParams);
        params.height = LinearLayout.LayoutParams.WRAP_CONTENT;
        params.topMargin = ComponentSpacing.BUTTON_TOP;
        params.bottomMargin = ComponentSpacing.BUTTON_BOTTOM;
        row.setLayoutParams(params);
        for (ButtonSpec button : buttons) {
            View control = Button.compose(context, language, owner, button, action);
            if (row.getChildCount() > 0) {
                LinearLayout.LayoutParams buttonParams =
                        (LinearLayout.LayoutParams) control.getLayoutParams();
                buttonParams.setMarginStart(ComponentSpacing.BUTTON_DESCRIPTION_GAP);
            }
            row.addView(control);
        }
        if (spec.description() != null) {
            android.widget.TextView description = new android.widget.TextView(context);
            description.setTextSize(
                    android.util.TypedValue.COMPLEX_UNIT_PX,
                    ComponentSpacing.BUTTON_DESCRIPTION_TEXT);
            description.setText(spec.description().resolve(language));
            Theme.skinTextColor(description, "theme_80_title");
            LinearLayout.LayoutParams descriptionParams =
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            descriptionParams.setMarginStart(ComponentSpacing.BUTTON_DESCRIPTION_GAP);
            descriptionParams.setMarginEnd(ComponentSpacing.RADIO_TITLE_START);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.addView(description, descriptionParams);
        }

        return row;
    }

    private static View settingHeader(
            Context context, String language, String owner, SectionSpec spec) {
        TitleSwitcherView header = new TitleSwitcherView(context);
        header.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, ComponentSpacing.SECTION_HEADER));
        boolean hasSwitcher = spec.headerCheckbox() != null;
        header.setHasSwitcher(hasSwitcher);
        if (spec.title() != null) {
            header.setTitleTv(spec.title().resolve(language));
        }
        if (hasSwitcher) {
            header.setSwitcherCheck(spec.headerCheckbox().checked());
            Checkbox.setEnabled(header, spec.headerCheckbox().enabled());
            header.setOnCheckedChangeListener(new HeaderListener(spec.headerCheckbox(), owner));
        }
        header.updateTheme();
        return header;
    }

    private static void refreshHeaderSwitcher(
            TitleSwitcherView header, String owner, SectionSpec previous, SectionSpec spec) {
        boolean hadSwitcher = previous != null && previous.headerCheckbox() != null;
        if (spec.headerCheckbox() == null) {
            if (hadSwitcher) {
                header.setHasSwitcher(false);
                header.setOnCheckedChangeListener(null);
            }
            return;
        }
        if (!hadSwitcher) header.setHasSwitcher(true);
        if (header.isChecked() != spec.headerCheckbox().checked()) {
            header.setOnCheckedChangeListener(null);
            header.setSwitcherCheck(spec.headerCheckbox().checked());
        }
        if (header.isEnabled() != spec.headerCheckbox().enabled())
            Checkbox.setEnabled(header, spec.headerCheckbox().enabled());
        header.setOnCheckedChangeListener(new HeaderListener(spec.headerCheckbox(), owner));
    }

    /** Emits exactly like {@link Checkbox}'s row listener: user toggles only. */
    private static final class HeaderListener implements TitleSwitcherView.OnCheckedChangeListener {
        private final ru.voboost.ui.CheckboxSpec spec;
        private final String owner;

        HeaderListener(ru.voboost.ui.CheckboxSpec spec, String owner) {
            this.spec = spec;
            this.owner = owner;
        }

        @Override
        public void onCheckedChanged(
                View view, com.pateo.material.widgets.QGCheckBox checkBox, boolean checked) {
            if (!spec.enabled()) return;
            spec.checked(checked);
            ru.voboost.ui.Events.get().emit(owner, spec.key(), Boolean.toString(checked));
        }
    }
}
