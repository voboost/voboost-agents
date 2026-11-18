package com.qinggan.setting.netlib.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.RelativeLayout;

import com.pateo.material.widgets.QGCheckBox;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 *   public TitleSwitcherView(Context)
 *   public void setTitleTv(String)
 *   public void setDesc(CharSequence)
 *   public void setHasSwitcher(boolean)
 *   public void setSwitcherCheck(boolean)
 *   public boolean isChecked()
 *   public void setOnCheckedChangeListener(OnCheckedChangeListener)
 *   public void setSwitcherClickListener(OnSwitcherClickListener)
 *   public void updateTheme()
 */
public class TitleSwitcherView extends RelativeLayout {
    public TitleSwitcherView(Context context) {
        super(context);
    }

    public TitleSwitcherView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public TitleSwitcherView(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener onCheckedChangeListener) {}

    public void setSwitcherClickListener(OnSwitcherClickListener onSwitcherClickListener) {}

    public boolean isChecked() {
        return false;
    }

    public void setHasSwitcher(boolean z) {}

    public void setSwitcherCheck(boolean z) {}

    public CharSequence getDesc() {
        return null;
    }

    public void setDesc(CharSequence charSequence) {}

    public void setTitleTv(String str) {}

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
