package ru.voboost.agents.i18n.ru;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import android.content.Context;
import android.content.res.XmlResourceParser;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.Xml;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/** Owns only an added A9 RU item; the OEM continues to own Chinese and English. */
public final class RussianLanguagePicker implements AutoCloseable {
    /** The caller owns signed resource admission and actual locale delivery/readback. */
    public interface Controller {
        boolean resourcesReady();

        void requestRussian();
    }

    private final RadioGroup group;
    private final RadioButton russian;
    private final Method setListener;
    private final Method setWidth;
    private final Field listenerField;
    private final RadioGroup.OnCheckedChangeListener original;
    private final RadioGroup.OnCheckedChangeListener listener;
    private final int originalWidth;
    private final View.OnLayoutChangeListener layoutListener;
    private boolean closed;
    private boolean rejected;
    private int previousNative;

    private RussianLanguagePicker(
            final RadioGroup group,
            RadioButton russian,
            final Controller controller,
            Method setListener,
            Method setWidth,
            Field listenerField,
            RadioGroup.OnCheckedChangeListener original,
            int originalWidth) {
        this.group = group;
        this.russian = russian;
        this.setListener = setListener;
        this.setWidth = setWidth;
        this.listenerField = listenerField;
        this.original = original;
        this.originalWidth = originalWidth;
        previousNative = group.getCheckedRadioButtonId();
        listener =
                new RadioGroup.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(RadioGroup sender, int id) {
                        if (closed || rejected) return;
                        if (id != RussianLanguagePicker.this.russian.getId()) {
                            previousNative = id;
                            RussianLanguagePicker.this.original.onCheckedChanged(sender, id);
                            return;
                        }
                        if (controller.resourcesReady()) {
                            controller.requestRussian();
                        } else {
                            rejected = true;
                            try {
                                sender.check(previousNative);
                            } finally {
                                rejected = false;
                            }
                        }
                    }
                };
        layoutListener =
                new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(
                            View view,
                            int l,
                            int t,
                            int r,
                            int b,
                            int oldL,
                            int oldT,
                            int oldR,
                            int oldB) {
                        if (closed) return;
                        int available =
                                group.getWidth() - group.getPaddingLeft() - group.getPaddingRight();
                        int width = sliderWidth(available, group.getChildCount());
                        if (width > 0) {
                            try {
                                RussianLanguagePicker.this.setWidth.invoke(group, width);
                            } catch (ReflectiveOperationException failure) {
                                throw new IllegalStateException(
                                        "language-slider-update-failed", failure);
                            }
                        }
                    }
                };
    }

    /** Requires exact-profile admission by the caller and runs on the OEM UI thread. */
    public static RussianLanguagePicker attach(View root, Controller controller)
            throws ReflectiveOperationException {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("language-picker-main-thread-required");
        if (root == null || controller == null || !controller.resourcesReady())
            throw new IllegalStateException("language-resources-not-ready");
        Context context = root.getContext();
        String owner = context.getPackageName();
        View candidate = find(root, owner, "display_language_radio_group");
        if (!(candidate instanceof RadioGroup)
                || !"com.pateo.material.widgets.QGRadioGroup"
                        .equals(candidate.getClass().getName()))
            throw new IllegalStateException("language-group-unsupported");
        RadioGroup group = (RadioGroup) candidate;
        if (find(root, owner, "display_language_radio_russian") != null)
            throw new IllegalStateException("native-russian-picker-already-present");
        View english = find(root, owner, "display_language_radio_english");
        View chinese = find(root, owner, "display_language_radio_chinese");
        if (!(english instanceof RadioButton)
                || !(chinese instanceof RadioButton)
                || english.getParent() != group
                || chinese.getParent() != group
                || group.getChildCount() != 2
                || !(english.getLayoutParams() instanceof RadioGroup.LayoutParams))
            throw new IllegalStateException("language-items-unsupported");
        int checked = group.getCheckedRadioButtonId();
        if (checked != english.getId() && checked != chinese.getId())
            throw new IllegalStateException("native-language-selection-required");
        Class<?> type = group.getClass();
        Method setListener =
                type.getMethod(
                        "setOnQGCheckedChangeListener", RadioGroup.OnCheckedChangeListener.class);
        Method setWidth = type.getMethod("setSliderWidth", Integer.TYPE);
        Field listenerField = type.getDeclaredField("onCheckedChangeListener");
        Field widthField = type.getDeclaredField("sliderWidth");
        listenerField.setAccessible(true);
        widthField.setAccessible(true);
        Object original = listenerField.get(group);
        if (!(original instanceof RadioGroup.OnCheckedChangeListener)
                || widthField.getType() != Integer.TYPE)
            throw new IllegalStateException("language-controller-unsupported");
        RadioButton russian = createFromNativeAttributes(context, root, english, owner);
        russian.setId(View.generateViewId());
        russian.setText("Русский");
        russian.setLayoutParams(
                new RadioGroup.LayoutParams((RadioGroup.LayoutParams) english.getLayoutParams()));
        RussianLanguagePicker picker =
                new RussianLanguagePicker(
                        group,
                        russian,
                        controller,
                        setListener,
                        setWidth,
                        listenerField,
                        (RadioGroup.OnCheckedChangeListener) original,
                        widthField.getInt(group));
        try {
            group.addView(russian);
            setListener.invoke(group, picker.listener);
            int width =
                    sliderWidth(
                            group.getWidth() - group.getPaddingLeft() - group.getPaddingRight(),
                            group.getChildCount());
            if (width > 0) setWidth.invoke(group, width);
            group.addOnLayoutChangeListener(picker.layoutListener);
            group.requestLayout();
            return picker;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            try {
                picker.close();
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }

    private static RadioButton createFromNativeAttributes(
            Context context, View root, View english, String owner)
            throws ReflectiveOperationException {
        int layout = root.getResources().getIdentifier("fragment_display", "layout", owner);
        if (layout == 0) throw new IllegalStateException("native-language-layout-missing");
        Constructor<?> constructor =
                english.getClass().getConstructor(Context.class, AttributeSet.class);
        try (XmlResourceParser parser = root.getResources().getLayout(layout)) {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.getEventType() != XmlPullParser.START_TAG
                        || parser.getAttributeResourceValue(
                                        "http://schemas.android.com/apk/res/android", "id", 0)
                                != english.getId()) continue;
                Object created = constructor.newInstance(context, Xml.asAttributeSet(parser));
                if (created instanceof RadioButton) return (RadioButton) created;
                throw new IllegalStateException("language-item-type-invalid");
            }
        } catch (IOException | XmlPullParserException failure) {
            throw new IllegalStateException("native-language-layout-invalid", failure);
        }
        throw new IllegalStateException("native-language-attributes-missing");
    }

    private static View find(View root, String owner, String name) {
        int id = root.getResources().getIdentifier(name, "id", owner);
        return id == 0 ? null : root.findViewById(id);
    }

    static int sliderWidth(int available, int children) {
        return available <= 0 || children <= 0 ? 0 : available / children;
    }

    @Override
    public void close() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("language-picker-main-thread-required");
        if (closed) return;
        if (group.getCheckedRadioButtonId() == russian.getId())
            throw new IllegalStateException("switch-to-native-language-before-detach");
        try {
            if (listenerField.get(group) == listener) setListener.invoke(group, original);
            group.removeOnLayoutChangeListener(layoutListener);
            if (russian.getParent() == group) group.removeView(russian);
            setWidth.invoke(group, originalWidth);
            closed = true;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("language-picker-detach-failed", failure);
        }
    }
}
