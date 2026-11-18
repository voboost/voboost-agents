package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;

/**
 * Runtime-test double with the OEM FQCN and ABI (host VehicleSetting process at
 * runtime (activity_individal_edit.xml save/cancel buttons). The real class
 * extends the framework Button; only the constructor descriptors matter for
 * DEX linkage, so this stub mirrors them exactly.
 */
public class BoldButton extends android.widget.Button {
    public BoldButton(Context context) {
        super(context);
    }

    public BoldButton(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public BoldButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }
}
