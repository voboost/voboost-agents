package com.pateo.material.widgets;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.widget.RadioGroup;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3, and the whole 2022-2026 corpus):
 *   public QGRadioGroup(Context)
 *   public QGRadioGroup(Context, AttributeSet)
 *   public void setSliderWidth(int)
 *   public void setSliderHeight(int)
 *   public void setSliderDrawable(Drawable)
 *   public void setOnQGCheckedChangeListener(RadioGroup.OnCheckedChangeListener)
 *
 * Note: QGRadioGroup implements RadioGroup.OnCheckedChangeListener itself and
 * exposes a dedicated set-on-QG-checked listener; the plain
 * setOnCheckedChangeListener must NOT be used for our listeners because the
 * widget re-dispatches through its own callback.
 */
public class QGRadioGroup extends RadioGroup {
    public QGRadioGroup(Context context) {
        super(context);
    }

    public QGRadioGroup(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public void setSliderWidth(int i) {}

    public void setSliderHeight(int i) {}

    public void setSliderDrawable(Drawable drawable) {}

    public void setOnQGCheckedChangeListener(OnCheckedChangeListener onCheckedChangeListener) {}
}
