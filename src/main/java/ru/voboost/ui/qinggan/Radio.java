package ru.voboost.ui.qinggan;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;

import com.pateo.material.widgets.BoldRadioButton;
import com.pateo.material.widgets.QGRadioGroup;

import ru.voboost.ui.Events;
import ru.voboost.ui.RadioSpec;

/** OEM segmented control with content-sized Settings options and fixed OEM editor rows. */
public final class Radio {
    /** OEM editor item width (activity_individal_edit: slider_width=215dp). */
    private static final int EDITOR_ITEM_WIDTH_DP = 215;

    /** OEM selected-state drawable. */
    static String sliderDrawable(String hostPackage) {
        return "com.qinggan.app.setting".equals(hostPackage)
                ? "radio_button_height_checked"
                : "radio_button_height_70_checked";
    }

    private Radio() {}

    /** Settings option widths follow each caption and component pixel defaults. */
    static View compose(Context context, String language, String owner, RadioSpec spec) {
        QGRadioGroup group = new QGRadioGroup(context);
        RadioGroup.LayoutParams groupParams =
                new RadioGroup.LayoutParams(
                        RadioGroup.LayoutParams.WRAP_CONTENT, ComponentSpacing.RADIO_HEIGHT);
        groupParams.leftMargin = Resource.dp(context, 16);
        group.setLayoutParams(groupParams);
        fillGroup(context, language, owner, spec, group, 0);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(
                spec.hasDescriptionBeside() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (spec.hasDescriptionBeside()) {
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBaselineAligned(false);
        }
        LinearLayout.LayoutParams rowParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = ComponentSpacing.RADIO_TOP;
        rowParams.bottomMargin =
                spec.description() == null || spec.hasDescriptionBeside()
                        ? ComponentSpacing.RADIO_BOTTOM
                        : ComponentSpacing.RADIO_DESCRIBED_BOTTOM;
        row.setLayoutParams(rowParams);
        if (spec.title() != null) {
            android.widget.TextView title = new android.widget.TextView(context);
            title.setTextSize(
                    android.util.TypedValue.COMPLEX_UNIT_PX, ComponentSpacing.RADIO_TITLE_TEXT);
            title.setText(spec.title().resolve(language));
            Theme.skinTextColor(title, "theme_title");
            LinearLayout.LayoutParams titleParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            titleParams.leftMargin = ComponentSpacing.RADIO_TITLE_START;
            row.addView(title, titleParams);
        }
        if (spec.descriptionAbove() != null) {
            android.widget.TextView above = hint(context, language, spec.descriptionAbove());
            LinearLayout.LayoutParams aboveParams =
                    (LinearLayout.LayoutParams) above.getLayoutParams();
            aboveParams.topMargin =
                    spec.title() == null
                            ? ComponentSpacing.RADIO_TITLELESS_DESCRIPTION_TOP
                            : ComponentSpacing.RADIO_TITLE_GAP;
            aboveParams.bottomMargin = ComponentSpacing.RADIO_DESCRIPTION_ABOVE_BOTTOM;
            row.addView(above);
        } else if (spec.title() != null) {
            groupParams.topMargin = ComponentSpacing.RADIO_TITLE_GAP;
        }
        row.addView(group);
        android.widget.TextView descriptionView = null;
        if (spec.description() != null) {
            descriptionView = hint(context, language, spec.description());
            if (spec.hasDescriptionBeside()) {
                LinearLayout.LayoutParams hintParams =
                        new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                hintParams.setMarginStart(ComponentSpacing.BUTTON_DESCRIPTION_GAP);
                hintParams.setMarginEnd(ComponentSpacing.RADIO_TITLE_START);
                descriptionView.setLayoutParams(hintParams);
            }
            row.addView(descriptionView);
        }
        CheckedListener listener = new CheckedListener(spec, owner, language, descriptionView);
        row.setTag(listener);
        group.setOnQGCheckedChangeListener(listener);
        return row;
    }

    /**
     * Editor-row group, the OEM activity_individal_edit convention verbatim:
     * fixed 215dp items (radio_button_height_70_style with the editor's
     * slider_width=215dp), group width 32 + N*215dp (OEM: 2 options=462dp,
     * 3 options=677dp), equal-weight children are equivalent at these
     * numbers but fixed widths keep QGRadioGroup's slider exact.
     */
    public static View composeRowGroup(
            Context context, String language, String owner, RadioSpec spec) {
        QGRadioGroup group = new QGRadioGroup(context);
        int optionCount = Math.max(1, spec.options().size());
        int groupWidth =
                2 * RadioGeometry.GROUP_PADDING_HORIZONTAL_DP + optionCount * EDITOR_ITEM_WIDTH_DP;
        group.setLayoutParams(
                new RadioGroup.LayoutParams(
                        Resource.dp(context, groupWidth), RadioGeometry.groupHeight(context)));
        return fillGroup(
                context, language, owner, spec, group, Resource.dp(context, EDITOR_ITEM_WIDTH_DP));
    }

    static void bindHostGroup(String language, String owner, RadioSpec spec, QGRadioGroup group) {
        if (spec.options().isEmpty() || spec.options().size() > group.getChildCount()) {
            throw new IllegalStateException("oem-editor-radio-capacity");
        }
        group.setOnQGCheckedChangeListener(null);
        group.clearCheck();
        while (group.getChildCount() > spec.options().size())
            group.removeViewAt(group.getChildCount() - 1);
        int selected = 0;
        for (int index = 0; index < spec.options().size(); index++) {
            android.widget.RadioButton button =
                    (android.widget.RadioButton) group.getChildAt(index);
            button.setId(index + 1);
            String option = spec.options().get(index);
            button.setText(spec.label(option).resolve(language));
            if (option.equals(spec.selected())) selected = index + 1;
        }
        if (selected != 0) group.check(selected);
        setEnabled(group, spec.enabled());
        group.setOnQGCheckedChangeListener(new CheckedListener(spec, owner, true));
    }

    /** Shared group content: padding, skin bg, items, slider, listener, initial check. */
    private static QGRadioGroup fillGroup(
            Context context,
            String language,
            String owner,
            RadioSpec spec,
            QGRadioGroup group,
            int fixedItemPx) {
        int optionCount = spec.options().size();
        group.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        int padding = Resource.dp(context, RadioGeometry.GROUP_PADDING_HORIZONTAL_DP);
        group.setPadding(padding, 0, padding, 0);
        Theme.skinBackground(group, "radio_group_height_70_bg");

        String selected = spec.selected();
        int selectedId = 0;
        for (int index = 0; index < optionCount; index++) {
            String value = spec.options().get(index);
            BoldRadioButton option = new BoldRadioButton(context);
            // ids must be positive; index+1 keeps them stable within the group
            option.setId(index + 1);
            option.setText(spec.label(value).resolve(language));
            option.setTextSize(
                    fixedItemPx > 0
                            ? android.util.TypedValue.COMPLEX_UNIT_SP
                            : android.util.TypedValue.COMPLEX_UNIT_PX,
                    ComponentSpacing.RADIO_TEXT);
            Theme.skinTextStates(option, "radio_button_text_color_selector");
            option.setGravity(Gravity.CENTER);
            option.setButtonDrawable(null);
            // OEM radio_button_height_70_style pins android:background to
            // @color/transparent; the bare programmatic constructor keeps the
            // widget's default pressed-state background, which flashes a click
            // accent on every tap in addition to the blue slider. Kill it the
            // same way the OEM style does.
            option.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            option.setMaxLines(1);
            RadioGroup.LayoutParams optionParams =
                    new RadioGroup.LayoutParams(
                            (fixedItemPx > 0 ? fixedItemPx : itemWidthPx(option)),
                            RadioGroup.LayoutParams.MATCH_PARENT);
            option.setLayoutParams(optionParams);
            if (value.equals(selected)) {
                selectedId = index + 1;
            }
            group.addView(option);
        }
        // Slider height for a programmatic HORIZONTAL group: the public
        // setter only writes the field for vertical groups, so seed the
        // private field first, then set width and bind the drawable bounds.
        setSliderSize(
                group,
                group.getChildAt(Math.max(0, selectedId - 1)).getLayoutParams().width,
                group.getLayoutParams().height,
                true);
        group.setOnQGCheckedChangeListener(new CheckedListener(spec, owner));
        // QGRadioGroup only draws the slider after its internal onCheckedChanged
        // has run (lastDistance stays -1 until then), so the initial selection
        // must be applied through RadioGroup.check() — the same call the OEM
        // fragments use — not via RadioButton.setChecked before attach.
        if (selectedId != 0) {
            group.check(selectedId);
        }
        setEnabled(group, spec.enabled());
        return group;
    }

    private static void setEnabled(QGRadioGroup group, boolean enabled) {
        group.setEnabled(enabled);
        for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).setEnabled(enabled);
    }

    /**
     * Individual content width in source-owned pixels, independent of density
     * and fontScale; no label stretches another option.
     */
    private static int itemWidthPx(BoldRadioButton option) {
        int text = (int) Math.ceil(option.getPaint().measureText(option.getText().toString()));
        return Math.max(
                ComponentSpacing.RADIO_ITEM_MIN_WIDTH,
                text + 2 * ComponentSpacing.RADIO_ITEM_PADDING);
    }

    /** Description spacing comes from the verified component source, not an OEM row preset. */
    private static android.widget.TextView hint(
            Context context, String language, ru.voboost.ui.Lang text) {
        android.widget.TextView hint = new android.widget.TextView(context);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = ComponentSpacing.RADIO_DESCRIPTION_TOP;
        params.leftMargin = ComponentSpacing.RADIO_TITLE_START;
        params.bottomMargin = ComponentSpacing.RADIO_DESCRIPTION_BOTTOM;
        hint.setLayoutParams(params);
        hint.setTextSize(
                android.util.TypedValue.COMPLEX_UNIT_PX, ComponentSpacing.RADIO_DESCRIPTION_TEXT);
        Theme.skinTextColor(hint, "theme_80_title");
        hint.setText(text.resolve(language));
        return hint;
    }

    /**
     * Verified Free A9 QGRadioGroup ABI: the public width setter recomputes
     * lastDistance and startDistance before the OEM callback starts its animator.
     * Updating only width/height and drawable bounds preserves that prior position.
     * Missing or differently typed fields reject the capability before mutation.
     */
    private static void setSliderSize(
            QGRadioGroup group, int widthPx, int heightPx, boolean initial) {
        try {
            java.lang.reflect.Field width = QGRadioGroup.class.getDeclaredField("sliderWidth");
            java.lang.reflect.Field height = QGRadioGroup.class.getDeclaredField("sliderHeight");
            if (width.getType() != int.class || height.getType() != int.class) {
                throw new IllegalStateException("oem-radio-slider-capability-missing");
            }
            width.setAccessible(true);
            height.setAccessible(true);
            if (!initial && width.getInt(group) == widthPx && height.getInt(group) == heightPx) {
                return;
            }
            width.setInt(group, widthPx);
            height.setInt(group, heightPx);
            Theme.skinSlider(group, sliderDrawable(group.getContext().getPackageName()));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("oem-radio-slider-capability-missing", failure);
        }
    }

    /** Rebinds a compatible published row without replacing its OEM group. */
    static void refresh(View view, String language, RadioSpec spec) {
        final LinearLayout row = (LinearLayout) view;
        final CheckedListener listener = (CheckedListener) row.getTag();
        int index = 0;
        if (spec.title() != null) {
            refreshText(
                    (android.widget.TextView) row.getChildAt(index++),
                    spec.title().resolve(language));
        }
        if (spec.descriptionAbove() != null) {
            refreshText(
                    (android.widget.TextView) row.getChildAt(index++),
                    spec.descriptionAbove().resolve(language));
        }
        final QGRadioGroup group = (QGRadioGroup) row.getChildAt(index);
        setEnabled(group, spec.enabled());
        listener.spec = spec;
        listener.language = language;
        listener.refreshGeneration++;
        RadioTransition.requested(listener.transition, language, spec.selected());
        if (listener.descriptionView != null && spec.description() != null) {
            refreshText(listener.descriptionView, spec.description().resolve(language));
        }
        int selectedId = spec.options().indexOf(spec.selected()) + 1;
        // A confirmation of the clicked option must not restart its animation.
        if (group.getCheckedRadioButtonId() != selectedId) {
            group.setOnQGCheckedChangeListener(null);
            group.check(selectedId);
            group.setOnQGCheckedChangeListener(listener);
        }
        if (!row.isAttachedToWindow()) {
            refreshCaptions(group, language, spec);
            RadioTransition.applied(listener.transition);
            return;
        }
        refreshAfterAnimation(row, group, listener, listener.refreshGeneration);
    }

    private static void refreshAfterAnimation(
            final LinearLayout row,
            final QGRadioGroup group,
            final CheckedListener listener,
            final long generation) {
        if (generation != listener.refreshGeneration
                || !row.isAttachedToWindow()
                || !published(listener.owner, listener.spec)) return;
        android.animation.ValueAnimator animator = activeAnimator(group);
        if (animator == null) {
            refreshCaptions(group, listener.language, listener.spec);
            RadioTransition.applied(listener.transition);
            return;
        }
        // Finish the OEM transition before changing caption geometry. A cancel
        // may start another OEM transition in the same callback, so recheck on
        // the main queue rather than making assumptions about its duration.
        animator.addListener(
                new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator animation) {
                        animation.removeListener(this);
                        group.post(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshAfterAnimation(row, group, listener, generation);
                                    }
                                });
                    }
                });
    }

    private static void refreshCaptions(QGRadioGroup group, String language, RadioSpec spec) {
        for (int index = 0; index < spec.options().size(); index++) {
            BoldRadioButton option = (BoldRadioButton) group.getChildAt(index);
            refreshText(option, spec.label(spec.options().get(index)).resolve(language));
            RadioGroup.LayoutParams params = (RadioGroup.LayoutParams) option.getLayoutParams();
            int width = itemWidthPx(option);
            if (params.width != width) {
                params.width = width;
                option.setLayoutParams(params);
            }
        }
        int selected = spec.options().indexOf(spec.selected());
        if (selected >= 0) {
            setSliderSize(
                    group,
                    group.getChildAt(selected).getLayoutParams().width,
                    group.getLayoutParams().height,
                    false);
        }
    }

    private static void refreshText(android.widget.TextView view, String text) {
        if (!android.text.TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    /** Reads the verified OEM animator; its state and duration remain OEM-owned. */
    static android.animation.ValueAnimator activeAnimator(QGRadioGroup group) {
        try {
            java.lang.reflect.Field field = QGRadioGroup.class.getDeclaredField("valueAnimator");
            if (field.getType() != android.animation.ValueAnimator.class) {
                throw new IllegalStateException("oem-radio-animation-capability-missing");
            }
            field.setAccessible(true);
            android.animation.ValueAnimator animator =
                    (android.animation.ValueAnimator) field.get(group);
            return animator != null && animator.isRunning() ? animator : null;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("oem-radio-animation-capability-missing", failure);
        }
    }

    private static boolean published(String owner, RadioSpec spec) {
        for (ru.voboost.ui.Mount mount : ru.voboost.ui.State.get().latest()) {
            if (!owner.equals(mount.owner())) continue;
            if (mount.field() == spec) return true;
            if (mount.panel() != null) {
                for (ru.voboost.ui.SectionSpec section : mount.panel().sections()) {
                    if (section.fields().contains(spec)) return true;
                }
            }
        }
        return false;
    }

    /** Emits Events{owner, key, value} from the real OEM checked-change callback. */
    private static final class CheckedListener implements RadioGroup.OnCheckedChangeListener {
        private RadioSpec spec;
        private final String owner;
        private boolean nativeGeometry;
        private String language;
        private long refreshGeneration;
        private RadioTransition transition;
        private final android.widget.TextView descriptionView;

        CheckedListener(RadioSpec spec, String owner) {
            this(spec, owner, null, null);
        }

        CheckedListener(RadioSpec spec, String owner, boolean nativeGeometry) {
            this(spec, owner);
            this.nativeGeometry = nativeGeometry;
        }

        CheckedListener(
                RadioSpec spec,
                String owner,
                String language,
                android.widget.TextView descriptionView) {
            this.spec = spec;
            this.owner = owner;
            this.language = language;
            this.descriptionView = descriptionView;
        }

        @Override
        public void onCheckedChanged(RadioGroup radioGroup, int checkedId) {
            if (!spec.enabled()) return;
            View selected = radioGroup.findViewById(checkedId);
            if (!nativeGeometry && radioGroup instanceof QGRadioGroup && selected != null) {
                setSliderSize(
                        (QGRadioGroup) radioGroup,
                        selected.getLayoutParams().width,
                        radioGroup.getLayoutParams().height,
                        false);
            }
            int index = checkedId - 1;
            java.util.List<String> options = spec.options();
            if (index >= 0 && index < options.size()) {
                String value = options.get(index);
                if (value.equals(spec.selected())) {
                    return; // initial check() pass — no spurious event
                }
                transition = RadioTransition.begin(radioGroup, spec.key(), value);
                spec.selected(value);
                if (descriptionView != null && spec.description() != null) {
                    descriptionView.setText(spec.description().resolve(language));
                }
                Events.get().emit(owner, spec.key(), value);
            }
        }
    }
}
