package ru.voboost.ui.qinggan;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.qinggan.app.setting.widget.rc4.ItemSwitchListener;
import com.qinggan.app.setting.widget.rc4.ItemSwitcherView;

import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Events;

/** Native checkbox rows with an independent OEM disclosure arrow after the title. */
final class Checkbox {
    private Checkbox() {}

    static void setEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                setEnabled(group.getChildAt(i), enabled);
        }
    }

    /** Composes the row widget of the given surface (see Composer.SURFACE_*). */
    static View compose(
            Context context, String language, String owner, CheckboxSpec spec, String surface) {
        View row =
                spec.hasDisclosure()
                        ? disclosureRow(context, language, owner, spec)
                        : settingRow(context, language, owner, spec);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = ComponentSpacing.CHECKBOX_TOP;
        params.bottomMargin = ComponentSpacing.checkboxBottom(spec.description() != null);
        row.setLayoutParams(params);
        return row;
    }

    static void refresh(View view, String language, String owner, CheckboxSpec spec) {
        if (!spec.hasDisclosure()) {
            refreshSettingRow((ItemSwitcherView) view, language, owner, spec);
        } else {
            refreshDisclosureRow(view, language, owner, spec);
        }
    }

    // ------------------------------------------------------------------
    // Plain row (existing path, unchanged behavior)
    // ------------------------------------------------------------------

    private static View settingRow(
            Context context, String language, String owner, CheckboxSpec spec) {
        ItemSwitcherView row = new ItemSwitcherView(context);
        normalizeOwnedSpacing(context, row);
        row.setTitleStr(spec.label().resolve(language));
        if (spec.description() != null) {
            row.setDesc(spec.description().resolve(language));
        }
        row.setChecked(spec.checked());
        setEnabled(row, spec.enabled());
        row.setItemSwitchListener(new SettingListener(spec, owner));
        row.updateTheme();
        return row;
    }

    private static void refreshSettingRow(
            ItemSwitcherView row, String language, String owner, CheckboxSpec spec) {
        row.setItemSwitchListener(null);
        row.setTitleStr(spec.label().resolve(language));
        if (spec.description() != null) row.setDesc(spec.description().resolve(language));
        row.setChecked(spec.checked());
        setEnabled(row, spec.enabled());
        row.setItemSwitchListener(new SettingListener(spec, owner));
    }

    private static void normalizeOwnedSpacing(Context context, ItemSwitcherView row) {
        int switchId = Resource.id(context, "id", "hint_switch_button");
        int descriptionId = Resource.id(context, "id", "hint_content_bottom");
        View toggle = switchId == 0 ? null : row.findViewById(switchId);
        View description = descriptionId == 0 ? null : row.findViewById(descriptionId);
        if (!(toggle instanceof CompoundButton)
                || description == null
                || description.getParent() != toggle.getParent()
                || !(toggle.getParent() instanceof ViewGroup)
                || !(toggle.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)
                || !(description.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            throw new IllegalStateException("oem-checkbox-spacing-capability-missing");
        }
        ViewGroup inner = (ViewGroup) toggle.getParent();
        inner.setPadding(
                inner.getPaddingLeft(),
                ComponentSpacing.CHECKBOX_CONTENT_TOP,
                inner.getPaddingRight(),
                0);
        ViewGroup.MarginLayoutParams toggleParams =
                (ViewGroup.MarginLayoutParams) toggle.getLayoutParams();
        toggleParams.topMargin = ComponentSpacing.CHECKBOX_CONTENT_TOP;
        toggleParams.height = ComponentSpacing.CHECKBOX_HEIGHT;
        toggle.setLayoutParams(toggleParams);
        ViewGroup.MarginLayoutParams descriptionParams =
                (ViewGroup.MarginLayoutParams) description.getLayoutParams();
        descriptionParams.topMargin = ComponentSpacing.CHECKBOX_DESCRIPTION_GAP;
        description.setLayoutParams(descriptionParams);
    }

    private static final class SettingListener implements ItemSwitchListener {
        private final CheckboxSpec spec;
        private final String owner;

        SettingListener(CheckboxSpec spec, String owner) {
            this.spec = spec;
            this.owner = owner;
        }

        @Override
        public void onCommonSwitchClick(ItemSwitcherView view, CompoundButton button, boolean z) {
            if (!spec.enabled()) return;
            spec.checked(z);
            Events.get().emit(owner, spec.key(), Boolean.toString(z));
        }
    }

    // ------------------------------------------------------------------
    // Disclosure row: actual OEM layout_item_view, no fallback
    // ------------------------------------------------------------------

    private static View disclosureRow(
            Context context, String language, String owner, CheckboxSpec spec) {
        ItemSwitcherView row = (ItemSwitcherView) settingRow(context, language, owner, spec);
        int layoutId = Resource.id(context, "layout", "layout_item_view");
        if (layoutId == 0) throw new IllegalStateException("oem-disclosure-layout-missing");
        View template = android.view.LayoutInflater.from(context).inflate(layoutId, null, false);
        View arrow = findOwned(template, context, "header_arrow", View.class);
        ViewGroup.MarginLayoutParams nativeParams =
                (ViewGroup.MarginLayoutParams) arrow.getLayoutParams();
        ((ViewGroup) arrow.getParent()).removeView(arrow);
        View title = findOwned(row, context, "hint_switch_title", TextView.class);
        if (!(title.getParent() instanceof android.widget.RelativeLayout))
            throw new IllegalStateException("oem-checkbox-disclosure-parent-missing");
        android.widget.RelativeLayout.LayoutParams params =
                new android.widget.RelativeLayout.LayoutParams(
                        nativeParams.width, nativeParams.height);
        params.setMarginStart(nativeParams.leftMargin);
        params.addRule(android.widget.RelativeLayout.END_OF, title.getId());
        params.addRule(android.widget.RelativeLayout.ALIGN_TOP, title.getId());
        params.addRule(android.widget.RelativeLayout.ALIGN_BOTTOM, title.getId());
        ((ViewGroup) title.getParent()).addView(arrow, params);
        applyArrow(arrow, spec, owner);
        return row;
    }

    private static void refreshDisclosureRow(
            View view, String language, String owner, CheckboxSpec spec) {
        refreshSettingRow((ItemSwitcherView) view, language, owner, spec);
        applyArrow(findOwned(view, view.getContext(), "header_arrow", View.class), spec, owner);
    }

    private static void applyArrow(View arrow, final CheckboxSpec spec, final String owner) {
        // The native artwork points down. A collapsed disclosure points right.
        arrow.setRotation(spec.expanded() ? 0f : -90f);
        arrow.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Events.get().emit(owner, spec.key(), "expand:" + !spec.expanded());
                    }
                });
    }

    private static <T extends View> T findOwned(
            View row, Context context, String idName, Class<T> type) {
        int id = Resource.id(context, "id", idName);
        if (id == 0) {
            throw new IllegalStateException("oem-disclosure-id-missing: " + idName);
        }
        View child = row.findViewById(id);
        if (child == null || !type.isInstance(child)) {
            throw new IllegalStateException("oem-disclosure-view-missing: " + idName);
        }
        return type.cast(child);
    }
}
