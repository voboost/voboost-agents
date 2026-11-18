package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RadioButton;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3): public BoldRadioButton(Context).
 */
public class BoldRadioButton extends RadioButton {
    public BoldRadioButton(Context context) {
        super(context);
    }

    public BoldRadioButton(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public BoldRadioButton(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }
}
