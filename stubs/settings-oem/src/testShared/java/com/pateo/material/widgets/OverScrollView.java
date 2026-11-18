package com.pateo.material.widgets;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/**
 * Runtime-test double with the OEM FQCN and ABI (host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3): the only public constructor is
 * OverScrollView(Context, AttributeSet); instantiate with new OverScrollView(ctx, null).
 */
public class OverScrollView extends ScrollView {
    public OverScrollView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }
}
