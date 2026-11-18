package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

/**
 * Compile-only API surface resolved from the host VehicleSetting process at runtime.
 *
 * Confirmed OEM ABI (VehicleSetting-61ad44db4672, 6.0.3): public BoldTextView(Context).
 * Used as the section header in VehicleSetting (geometry applied manually).
 */
public class BoldTextView extends TextView {
    public BoldTextView(Context context) {
        super(context);
    }

    public BoldTextView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public BoldTextView(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }
}
