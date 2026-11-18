package com.pateo.material.widgets;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.widget.CheckBox;
import android.widget.CompoundButton;

/**
 * Runtime-test double with the OEM FQCN and ABI (host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 *   public QGCheckBox(Context), (Context, AttributeSet), (Context, AttributeSet, int)
 *   public void setOnQGCheckedChangeListener(CompoundButton.OnCheckedChangeListener)
 *   public void setOnPreClickCheckCallback(OnPreClickCheckCallback)
 */
public class QGCheckBox extends CheckBox {
    public QGCheckBox(Context context) {
        super(context);
    }

    public QGCheckBox(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public QGCheckBox(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }

    public void setKnobDrawable(Drawable drawable) {}

    public void setMaskGradientColor(int i, int i2) {}

    public void setOnQGCheckedChangeListener(CompoundButton.OnCheckedChangeListener listener) {}

    public void setOnPreClickCheckCallback(OnPreClickCheckCallback callback) {}

    /** OEM nested callback: boolean canSwitchChecked(boolean). */
    public interface OnPreClickCheckCallback {
        boolean canSwitchChecked(boolean z);
    }
}
