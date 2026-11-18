package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RadioGroup;

/**
 * Runtime-test double with the OEM FQCN and listener surface
 * (setOnQGCheckedChangeListener). Delegates to the platform RadioGroup.
 * Test-only: never packaged into production DEX (fixture FIX04 guard).
 */
public class QGRadioGroup extends RadioGroup {

    public QGRadioGroup(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
    }

    public QGRadioGroup(Context context) {
        super(context);
        setOrientation(VERTICAL);
    }

    public void setOnQGCheckedChangeListener(OnCheckedChangeListener listener) {
        setOnCheckedChangeListener(listener);
    }
}
