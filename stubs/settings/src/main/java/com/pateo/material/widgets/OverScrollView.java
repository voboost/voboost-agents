package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/** Minimal stable-FQCN scroll fixture used by generic host inflation. */
public class OverScrollView extends ScrollView {
    public OverScrollView(Context context) {
        super(context);
    }

    public OverScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }
}
