package ru.voboost.ui.qinggan;

import android.content.Context;
import android.content.res.XmlResourceParser;
import android.util.AttributeSet;
import android.util.Xml;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import org.xmlpull.v1.XmlPullParser;

/** Uses the Individual action element in the host's own drive-preference layout. */
final class OutingAction {
    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    private OutingAction() {}

    static View compose(Context context, final Runnable click) {
        int layout = Resource.id(context, "layout", "fragment_drive_preference");
        int action = Resource.id(context, "id", "drive_mode_individual_setting");
        int anchor = Resource.id(context, "id", "drive_mode_tip_container");
        int caption = Resource.id(context, "string", "drive_mode_personal_setting");
        if (layout == 0 || action == 0 || anchor == 0 || caption == 0) return null;
        try (XmlResourceParser parser = context.getResources().getLayout(layout)) {
            Button result = null;
            int anchorDepth = -1;
            for (int event = parser.getEventType();
                    event != XmlPullParser.END_DOCUMENT;
                    event = parser.next()) {
                if (event == XmlPullParser.END_TAG && parser.getDepth() == anchorDepth) {
                    anchorDepth = -1;
                }
                if (event != XmlPullParser.START_TAG) continue;
                AttributeSet attrs = Xml.asAttributeSet(parser);
                int id = attrs.getAttributeResourceValue(ANDROID_NS, "id", 0);
                if (id == anchor) {
                    if (!"LinearLayout".equals(parser.getName())) return null;
                    anchorDepth = parser.getDepth();
                }
                if (id != action) continue;
                if (result != null
                        || anchorDepth < 0
                        || parser.getDepth() != anchorDepth + 1
                        || !"Button".equals(parser.getName())
                        || attrs.getStyleAttribute() == 0) {
                    return null;
                }
                result = new Button(context, attrs);
                result.setLayoutParams(new LinearLayout.LayoutParams(context, attrs));
            }
            if (result == null) return null;
            result.setId(View.NO_ID);
            result.setTag(null);
            result.setText(context.getText(caption));
            result.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            click.run();
                        }
                    });
            Theme.apply(result);
            return result;
        } catch (Exception unavailable) {
            return null;
        }
    }
}
