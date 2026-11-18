package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.CompoundButton;
import android.widget.RadioButton;

/**
 * Runtime-test double with the OEM FQCN and shape (pateo BoldRadioButton).
 * The OEM class applies the bold typeface through the pateo theme; this
 * runtime double is the minimal resolvable view for the OEM slice layouts.
 * Test-only: never packaged into production DEX (fixture FIX04 guard).
 */
public class BoldRadioButton extends RadioButton {

    public BoldRadioButton(Context context) {
        super(context);
    }

    public BoldRadioButton(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @SuppressWarnings("unused")
    private void toggleImpl(CompoundButton button) {
        button.toggle();
    }
}
