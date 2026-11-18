package com.pateo.material.widgets;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.qinggan.app.setting.R;

/**
 * Test-only Free A9 Settings control-flow extract. Source: Settings APK
 * 93ecb87389b62d8cdeb38c3ee19d41902addcbc36b79845c69981de26f6f30d3,
 * QGRadioGroup setSliderWidth/onCheckedChanged/onLayout/startValueAnimation.
 * The retained original DEX verifies listener-before-animation and setter
 * teleport/cancellation. Skin/font services are outside this fixture;
 * Qualcomm animation admission is fixed to the target platform.
 */
public class QGRadioGroup extends RadioGroup implements RadioGroup.OnCheckedChangeListener {
    private boolean sliderBold;
    private int sliderWidth;
    private int sliderHeight;
    private Drawable drawable;
    private float startDistance;
    private int lastDistance = -1;
    private ValueAnimator valueAnimator;
    private RadioGroup.OnCheckedChangeListener onCheckedChangeListener;

    public QGRadioGroup(Context context) { this(context, null); }

    public QGRadioGroup(Context context, AttributeSet attrs) {
        super(context, attrs);
        TypedArray values = context.obtainStyledAttributes(attrs,
                new int[] {R.attr.slider_bold, R.attr.slider_height, R.attr.slider_width});
        sliderBold = values.getBoolean(0, false);
        sliderHeight = values.getDimensionPixelSize(1, 0);
        sliderWidth = values.getDimensionPixelSize(2, 0);
        values.recycle();
        setWillNotDraw(false);
        setOnCheckedChangeListener(this);
    }

    public void setSliderWidth(int width) {
        if (getOrientation() != HORIZONTAL) return;
        sliderWidth = width;
        View selected = findViewById(getCheckedRadioButtonId());
        if (!(selected instanceof RadioButton)) return;
        int distance = computeDistance((RadioButton) selected);
        if (lastDistance == distance) return;
        cancelAnimator();
        startDistance = distance;
        lastDistance = distance;
        setSliderDrawable(drawable);
    }

    public void setSliderHeight(int height) {
        if (getOrientation() != VERTICAL) return;
        sliderHeight = height;
        View selected = findViewById(getCheckedRadioButtonId());
        if (!(selected instanceof RadioButton)) return;
        int distance = computeDistance((RadioButton) selected);
        if (lastDistance == distance) return;
        cancelAnimator();
        startDistance = distance;
        lastDistance = distance;
        setSliderDrawable(drawable);
    }

    public void setSliderDrawable(Drawable selectedDrawable) {
        if (selectedDrawable == null) return;
        drawable = selectedDrawable;
        drawable.setBounds(0, 0, sliderWidth, sliderHeight);
        postInvalidate();
    }

    public int sliderWidth() { return sliderWidth; }
    public int sliderHeight() { return sliderHeight; }
    public Drawable sliderDrawable() { return drawable; }

    public void setOnQGCheckedChangeListener(OnCheckedChangeListener listener) {
        onCheckedChangeListener = listener;
    }

    @Override public void onCheckedChanged(RadioGroup group, int id) {
        if (onCheckedChangeListener != null) onCheckedChangeListener.onCheckedChanged(group, id);
        int selectedIndex = group.indexOfChild(group.findViewById(id));
        int distance = -1;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child instanceof RadioButton && selectedIndex == index)
                distance = computeDistance((RadioButton) child);
        }
        startValueAnimation(lastDistance, distance);
        lastDistance = distance;
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        setSliderWidth(sliderWidth);
        setSliderHeight(sliderHeight);
    }

    private int computeDistance(RadioButton button) {
        Drawable[] compounds = button.getCompoundDrawables();
        if (getOrientation() == HORIZONTAL) {
            int width = button.getMeasuredWidth()
                    - (compounds[0] == null ? 0 : compounds[0].getBounds().width() + button.getCompoundDrawablePadding())
                    - (compounds[2] == null ? 0 : compounds[2].getBounds().width() + button.getCompoundDrawablePadding());
            return (int) (button.getX() + (width - sliderWidth) / 2);
        }
        int height = button.getMeasuredHeight()
                - (compounds[1] == null ? 0 : compounds[1].getBounds().height() + button.getCompoundDrawablePadding())
                - (compounds[3] == null ? 0 : compounds[3].getBounds().height() + button.getCompoundDrawablePadding());
        return (int) (button.getY() + (height - sliderHeight) / 2);
    }

    private void startValueAnimation(int from, int to) {
        cancelAnimator();
        if (from == -1) { startDistance = to; postInvalidate(); return; }
        valueAnimator = ValueAnimator.ofFloat(from, to);
        valueAnimator.setInterpolator(new OvershootInterpolator(1f));
        valueAnimator.addUpdateListener(animation -> {
            startDistance = (Float) animation.getAnimatedValue();
            postInvalidate();
        });
        valueAnimator.setDuration(400L);
        valueAnimator.start();
    }

    private void cancelAnimator() {
        if (valueAnimator != null && valueAnimator.isRunning()) valueAnimator.cancel();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (lastDistance == -1) return;
        canvas.save();
        if (getOrientation() == HORIZONTAL) canvas.translate(startDistance, 0f);
        else canvas.translate(0f, startDistance);
        if (drawable != null) drawable.draw(canvas);
        canvas.restore();
    }
}
