package ru.voboost.ui.qinggan;

import android.content.Context;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.util.AttributeSet;
import android.util.Xml;
import android.view.View;

/** The host Wi-Fi RESCAN indicator, including its XML size and native animation lifecycle. */
final class OemActionProgress {
    private static final String CLASS = "com.qinggan.setting.netlib.widget.LoadingView";
    final View view;
    final int width;
    final int height;

    private OemActionProgress(View view, int width, int height) {
        this.view = view;
        this.width = width;
        this.height = height;
    }

    static OemActionProgress resolve(Context context) {
        int layout = Resource.id(context, "layout", "fragment_network");
        int indicator = Resource.id(context, "id", "network_wifi_rescan_loading_icon");
        if (layout == 0 || indicator == 0) throw unavailable(null);
        XmlResourceParser parser = context.getResources().getLayout(layout);
        try {
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.getEventType() != org.xmlpull.v1.XmlPullParser.START_TAG) continue;
                AttributeSet attributes = Xml.asAttributeSet(parser);
                if (attributes.getAttributeResourceValue(
                                "http://schemas.android.com/apk/res/android", "id", 0)
                        != indicator) continue;
                if (!CLASS.equals(parser.getName())) throw unavailable(null);
                TypedArray dimensions =
                        context.obtainStyledAttributes(
                                attributes,
                                new int[] {
                                    android.R.attr.layout_width, android.R.attr.layout_height
                                });
                int width;
                int height;
                try {
                    width = dimensions.getLayoutDimension(0, 0);
                    height = dimensions.getLayoutDimension(1, 0);
                } finally {
                    dimensions.recycle();
                }
                if (width <= 0 || height <= 0) throw unavailable(null);
                Class<?> type = Class.forName(CLASS, true, context.getClassLoader());
                View view =
                        (View)
                                type.getConstructor(Context.class, AttributeSet.class)
                                        .newInstance(context, attributes);
                // Match NetworkFragment's Wi-Fi search configuration; the OEM owns all drawing.
                type.getMethod("setRadiusSize", int.class, int.class).invoke(view, 6, 2);
                OemActionProgress progress = new OemActionProgress(view, width, height);
                progress.stop();
                return progress;
            }
            throw unavailable(null);
        } catch (ReflectiveOperationException
                | org.xmlpull.v1.XmlPullParserException
                | java.io.IOException
                | LinkageError failure) {
            throw unavailable(failure);
        } finally {
            parser.close();
        }
    }

    void start() {
        invoke("start");
    }

    /** The host's icon slot start and caption end inset for its labelled search action. */
    static int[] textInsets(Context context) {
        int layout = Resource.id(context, "layout", "fragment_network");
        int indicator = Resource.id(context, "id", "network_wifi_rescan_loading_icon");
        int caption = Resource.id(context, "id", "network_wifi_rescan_text");
        if (layout == 0 || indicator == 0 || caption == 0) throw unavailable(null);
        int start = -1;
        int end = -1;
        XmlResourceParser parser = context.getResources().getLayout(layout);
        try {
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.getEventType() != org.xmlpull.v1.XmlPullParser.START_TAG) continue;
                AttributeSet attributes = Xml.asAttributeSet(parser);
                int id =
                        attributes.getAttributeResourceValue(
                                "http://schemas.android.com/apk/res/android", "id", 0);
                if (id != indicator && id != caption) continue;
                TypedArray margins =
                        context.obtainStyledAttributes(
                                attributes,
                                new int[] {
                                    android.R.attr.layout_marginStart,
                                    android.R.attr.layout_marginEnd
                                });
                try {
                    if (id == indicator) start = margins.getDimensionPixelSize(0, -1);
                    else end = margins.getDimensionPixelSize(1, -1);
                } finally {
                    margins.recycle();
                }
            }
            if (start < 0 || end < 0) throw unavailable(null);
            return new int[] {start, end};
        } catch (org.xmlpull.v1.XmlPullParserException | java.io.IOException failure) {
            throw unavailable(failure);
        } finally {
            parser.close();
        }
    }

    void stop() {
        invoke("stop");
    }

    void updateTheme() {
        int color = Resource.id(view.getContext(), "color", "color_loading");
        if (color == 0) throw unavailable(null);
        try {
            view.getClass().getMethod("updateTheme", int.class).invoke(view, color);
        } catch (ReflectiveOperationException | LinkageError failure) {
            throw unavailable(failure);
        }
    }

    private void invoke(String method) {
        try {
            view.getClass().getMethod(method).invoke(view);
        } catch (ReflectiveOperationException | LinkageError failure) {
            throw unavailable(failure);
        }
    }

    private static IllegalStateException unavailable(Throwable cause) {
        return new IllegalStateException("oem-action-progress-capability-missing", cause);
    }
}
