package com.qinggan.setting.netlib.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.RelativeLayout;

import com.pateo.material.widgets.QGCheckBox;

/**
 * Runtime-test double with the OEM FQCN and ABI (host Settings process at
 * runtime). Matches stubs/qinggan-widgets-api compile-only surface so
 * Section.compose/settingHeader runs unchanged in the slice/tests that
 * compose a titled section.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 * same members as the compile-only api stub.
 */
public class TitleSwitcherView extends RelativeLayout {
    private String title;
    private boolean switcher;
    private boolean checked;
    private OnCheckedChangeListener listener;

    public TitleSwitcherView(Context context) {
        super(context);
    }

    public TitleSwitcherView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public TitleSwitcherView(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }

    public void setTitleTv(String str) {
        title = str;
    }

    public String getTitleTv() {
        return title;
    }

    public void setDesc(CharSequence charSequence) {}

    public CharSequence getDesc() {
        return null;
    }

    public void setHasSwitcher(boolean z) {
        switcher = z;
    }

    public void setSwitcherCheck(boolean z) {
        checked = z;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener onCheckedChangeListener) {
        listener = onCheckedChangeListener;
    }

    public void setSwitcherClickListener(OnSwitcherClickListener onSwitcherClickListener) {}

    public void updateTheme() {}

    /** OEM nested listener: void onCheckedChanged(View, QGCheckBox, boolean). */
    public interface OnCheckedChangeListener {
        void onCheckedChanged(View view, QGCheckBox qGCheckBox, boolean z);
    }

    /** OEM nested listener: void onSwitcherClick(View). */
    public interface OnSwitcherClickListener {
        void onSwitcherClick(View view);
    }
}
