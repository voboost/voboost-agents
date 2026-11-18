package ru.voboost.ui.qinggan;

import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.Xml;
import android.widget.LinearLayout;

import org.xmlpull.v1.XmlPullParser;

/**
 * Runtime resolution of the owning OEM action row and action style (remediation
 * 2026-10-04 R18): the composed uninstall action must take its geometry and
 * styling from the host package's actual capabilities, resolved structurally
 * and symbolically — never from Voboost-owned numeric profiles (AGENTS.md).
 *
 * <p>The owning anchor is the OEM factory-reset action: both actions are the
 * destructive system-software removal of their modules, and the retained
 * Setting APK evidence anchors the owning row there (fragment_system.xml: the
 * factory action sits in a horizontal fixed-height row directly after the
 * module header, its element carries the owning action style). The anchor is
 * looked up by its symbolic view id; the row is the anchor's parent element;
 * the style is the anchor element's own style attribute — all resolved from
 * the host at runtime, so other firmware needs no code change, only its own
 * evidence.
 *
 * <p>Every step refuses the composition on a missing or ambiguous capability
 * (no partial mutation, no Voboost fallback UI): the layout, the anchor row,
 * the row shape, the owning style and the style's layout contract each gate.
 */
final class OemActionStyle {
    /** The host layout that owns the destructive system action module. */
    private static final String OWNING_LAYOUT_NAME = "fragment_system";

    /**
     * The owning action anchor's symbolic view id (the OEM factory-reset
     * action, see the class doc).
     */
    private static final String OWNING_ACTION_ID_NAME = "btn_factory_reset";

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    /** Resolved owning capabilities: the row, the action params and the style. */
    static final class Action {
        /** Layout params of the owning row, as the host layout declares them. */
        final LinearLayout.LayoutParams rowParams;

        /**
         * Layout params of the action inside the row: size contract from the
         * owning style (content-adaptive), placement (start margin, gravity)
         * from the owning row element as the host resolves its style chain.
         */
        final LinearLayout.LayoutParams actionParams;

        /** The owning style resource id, applied as defStyleRes. */
        final int styleId;

        Action(
                LinearLayout.LayoutParams rowParams,
                LinearLayout.LayoutParams actionParams,
                int styleId) {
            this.rowParams = rowParams;
            this.actionParams = actionParams;
            this.styleId = styleId;
        }
    }

    /** One anchor element occurrence inside the owning layout. */
    private static final class Match {
        LinearLayout.LayoutParams rowParams;
        boolean rowQualifies;
        LinearLayout.LayoutParams anchorParams;
        int styleId;
    }

    /** One open element of the XML walk, for parent lookup. */
    private static final class Frame {
        int depth;
        boolean linearLayout;
        int orientation;
        int height;
        LinearLayout.LayoutParams params;
    }

    private OemActionStyle() {}

    /** Resolves the owning action capabilities from the host package. */
    static Action resolve(Context context) {
        return resolve(context, OWNING_LAYOUT_NAME);
    }

    /** Resolves against the named layout (package-private seam for gate tests). */
    static Action resolve(Context context, String layoutName) {
        int layoutId = Resource.id(context, "layout", layoutName);
        if (layoutId == 0) {
            throw new IllegalStateException("oem-action-layout-missing");
        }
        int anchorId = Resource.id(context, "id", OWNING_ACTION_ID_NAME);
        if (anchorId == 0) {
            throw new IllegalStateException("oem-action-row-missing");
        }
        List<Match> matches;
        try {
            matches = scan(context, context.getResources().getLayout(layoutId), anchorId);
        } catch (Throwable unreadable) {
            throw new IllegalStateException("oem-action-layout-unreadable", unreadable);
        }
        if (matches.isEmpty()) {
            throw new IllegalStateException("oem-action-row-missing");
        }
        if (matches.size() > 1) {
            throw new IllegalStateException("oem-action-row-ambiguous");
        }
        Match match = matches.get(0);
        if (!match.rowQualifies) {
            throw new IllegalStateException("oem-action-row-shape");
        }
        if (match.styleId == 0) {
            throw new IllegalStateException("oem-action-style-missing");
        }
        TypedArray spec =
                context.obtainStyledAttributes(
                        match.styleId,
                        new int[] {android.R.attr.layout_width, android.R.attr.layout_height});
        int width = spec.getLayoutDimension(0, Integer.MIN_VALUE);
        int height = spec.getLayoutDimension(1, Integer.MIN_VALUE);
        spec.recycle();
        if (width == Integer.MIN_VALUE || height == Integer.MIN_VALUE) {
            throw new IllegalStateException("oem-action-style-incomplete");
        }
        match.anchorParams.width = width;
        match.anchorParams.height = height;
        return new Action(match.rowParams, match.anchorParams, match.styleId);
    }

    /**
     * Streams the compiled owning layout (no view construction) and records
     * every occurrence of the anchor id with its parent row's declared
     * params, the anchor's resolved params and its style attribute.
     */
    private static List<Match> scan(Context context, XmlPullParser parser, int anchorId)
            throws Exception {
        List<Match> matches = new ArrayList<>();
        List<Frame> stack = new ArrayList<>();
        for (int type = parser.getEventType();
                type != XmlPullParser.END_DOCUMENT;
                type = parser.next()) {
            if (type == XmlPullParser.START_TAG) {
                AttributeSet tag = Xml.asAttributeSet(parser);
                if (tag.getAttributeResourceValue(ANDROID_NS, "id", 0) == anchorId) {
                    Match match = new Match();
                    match.styleId = tag.getStyleAttribute();
                    match.anchorParams = new LinearLayout.LayoutParams(context, tag);
                    Frame parent = stack.isEmpty() ? null : stack.get(stack.size() - 1);
                    if (parent != null
                            && parent.linearLayout
                            && parent.orientation == LinearLayout.HORIZONTAL
                            && parent.height > 0) {
                        match.rowParams = parent.params;
                        match.rowQualifies = true;
                    }
                    matches.add(match);
                }
                Frame frame = new Frame();
                frame.depth = parser.getDepth();
                frame.linearLayout = "LinearLayout".equals(parser.getName());
                if (frame.linearLayout) {
                    AttributeSet attrs = Xml.asAttributeSet(parser);
                    TypedArray probe =
                            context.obtainStyledAttributes(
                                    attrs,
                                    new int[] {
                                        android.R.attr.orientation, android.R.attr.layout_height
                                    });
                    frame.orientation = probe.getInt(0, -1);
                    frame.height = probe.getLayoutDimension(1, -1);
                    probe.recycle();
                    frame.params = new LinearLayout.LayoutParams(context, attrs);
                }
                stack.add(frame);
            } else if (type == XmlPullParser.END_TAG) {
                int depth = parser.getDepth();
                while (!stack.isEmpty() && stack.get(stack.size() - 1).depth >= depth) {
                    stack.remove(stack.size() - 1);
                }
            }
        }
        return matches;
    }
}
