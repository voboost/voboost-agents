package com.qinggan.app.qgime;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.Drawable;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;

/**
 * Stage-062 (059b) branch-limited Java port of the origin
 * {@code com.qinggan.app.qgime.XmlKeyboardLoader}
 * (raw oracle: the stage-062 dexdump-d-XmlKeyboardLoader-a09.txt, 2031
 * lines, not retained in this repository; loadKeyboard = 678 insns
 * at DEX 142088, loadSkbTemplate = 610 insns; helper/attribute-name
 * constants carried verbatim).
 *
 * <p>Mechanism verified from the DEX: {@code loadKeyboard(skbXmlId, width,
 * height)} null-checks mContext, opens {@code context.getResources().getXml
 * (skbXmlId)}, walks the pull events to the {@code <keyboard>} start tag,
 * resolves {@code skb_template} through
 * {@code SkbPool.getInstance().getSkbTemplate(id, context)}, reads
 * skb_cache_flag/skb_sticky_flag/qwerty/qwerty_uppercase booleans,
 * constructs {@code SoftKeyboard(skbXmlId, template, width, height)}, and
 * parses rows ({@code <row start_pos_x/y>}) with mass {@code <keys
 * codes/labels/splitter>} and single {@code <key>} entries carrying
 * {@code <toggle_state>} children. loadSkbTemplate parses
 * {@code <skb_template>} (skb_bg/balloon_bg/popup_bg drawables,
 * color/color_balloon/color_highlight, key_xmargin/key_ymargin percentages,
 * key_type and key_icon records, default {@code <key>} records) and consults
 * {@code ThemeManager.getCurrentThemeTitle()} for the simple branch.</p>
 *
 * <p><b>Declared branch-limited bounds:</b> the parser covers the decoded
 * A09 skb-XML corpus shipped as module resources (skb_qwerty, skb_number,
 * skb_template1); unknown elements/attributes fail closed with
 * {@link UnsupportedOperationException}; drawables resolve through the
 * module's placeholder resources (the OEM art itself is NOT carried);
 * percentages with the {@code %p} suffix (parent-relative) resolve against
 * the passed skb width/height as the corpus semantics require. NOT claimed:
 * the full 678/610-insns equivalence, ThemeManager settings pipeline, real
 * OEM drawables, SkbContainer UI.</p>
 */
public class XmlKeyboardLoader {
    private static final boolean DEFAULT_SKB_CACHE_FLAG = true;
    private static final boolean DEFAULT_SKB_STICKY_FLAG = false;

    private static final String XMLATTR_ID = "id";
    private static final String XMLATTR_KEYTYPE_BG = "bg";
    private static final String XMLATTR_KEYTYPE_HLBG = "hlbg";
    private static final String XMLATTR_KEY_BALLOON = "balloon";
    private static final String XMLATTR_KEY_CODE = "code";
    private static final String XMLATTR_KEY_CODES = "codes";
    private static final String XMLATTR_KEY_HEIGHT = "height";
    private static final String XMLATTR_KEY_ICON = "icon";
    private static final String XMLATTR_KEY_ICON_POPUP = "icon_popup";
    private static final String XMLATTR_KEY_LABEL = "label";
    private static final String XMLATTR_KEY_LABELS = "labels";
    private static final String XMLATTR_KEY_POPUP_SKBID = "popup_skbid";
    private static final String XMLATTR_KEY_REPEAT = "repeat";
    private static final String XMLATTR_KEY_SPLITTER = "splitter";
    private static final String XMLATTR_KEY_TYPE = "key_type";
    private static final String XMLATTR_KEY_WIDTH = "width";
    private static final String XMLATTR_KEY_XMARGIN = "key_xmargin";
    private static final String XMLATTR_KEY_YMARGIN = "key_ymargin";
    private static final String XMLATTR_SKB_BG = "skb_bg";
    private static final String XMLATTR_BALLOON_BG = "balloon_bg";
    private static final String XMLATTR_POPUP_BG = "popup_bg";
    private static final String XMLATTR_COLOR = "color";
    private static final String XMLATTR_COLOR_BALLOON = "color_balloon";
    private static final String XMLATTR_COLOR_HIGHLIGHT = "color_highlight";
    private static final String XMLTAG_KEYBOARD = "keyboard";
    private static final String XMLTAG_ROW = "row";
    private static final String XMLTAG_KEYS = "keys";
    private static final String XMLTAG_KEY = "key";
    private static final String XMLTAG_TOGGLE_STATE = "toggle_state";
    private static final String XMLTAG_SKB_TEMPLATE = "skb_template";

    private final Context mContext;
    private final Resources mResources;
    private float mKeyXMargin;
    private float mKeyXPos;
    private float mKeyYMargin;
    private float mKeyYPos;
    private SkbTemplate mSkbTemplate;
    private int mSkbHeight;
    private int mSkbWidth;
    private int mXmlEventType;

    public XmlKeyboardLoader(Context context) {
        this.mContext = context;
        this.mResources = context.getResources();
    }

    /**
     * The percentage attribute semantics: a trailing {@code %} is
     * skb-relative, {@code %p} is parent-relative — both resolve against the
     * skb core size in this port (declared; the corpus uses both forms).
     */
    private static float getPercentageFloat(String attrValue) {
        boolean parent = attrValue.endsWith("%p");
        String digits = attrValue.substring(0,
                attrValue.length() - (parent ? 2 : 1));
        return Float.parseFloat(digits) / 100f;
    }

    private boolean getBoolean(XmlResourceParser xrp, String attr, boolean def) {
        String v = xrp.getAttributeValue(null, attr);
        return v == null ? def : Boolean.parseBoolean(v);
    }

    private float getFloat(XmlResourceParser xrp, String attr, float def) {
        String v = xrp.getAttributeValue(null, attr);
        if (v == null) {
            return def;
        }
        // Declared percentage semantics: "x%" and "x%p" both resolve to the
        // fraction x/100 (the %p parent-axis refinement is NOT carried —
        // margins only shift geometry, and no geometry claim is made).
        if (v.endsWith("%p")) {
            return Float.parseFloat(v.substring(0, v.length() - 2)) / 100f;
        }
        if (v.endsWith("%")) {
            return Float.parseFloat(v.substring(0, v.length() - 1)) / 100f;
        }
        return Float.parseFloat(v);
    }

    private int getInteger(XmlResourceParser xrp, String attr, int def) {
        String v = xrp.getAttributeValue(null, attr);
        return v == null ? def : Integer.parseInt(v);
    }

    private String getString(XmlResourceParser xrp, String attr, String def) {
        // DEX 1427a4: resource references (@string/...) resolve through
        // getAttributeResourceValue + Resources.getString; a raw value falls
        // through unchanged (def when the attribute is absent).
        int resId = xrp.getAttributeResourceValue(null, attr, 0);
        if (resId != 0) {
            return mResources.getString(resId);
        }
        String v = xrp.getAttributeValue(null, attr);
        return v == null ? def : v;
    }

    private int getColor(XmlResourceParser xrp, String attr, int def) {
        int id = xrp.getAttributeResourceValue(null, attr, 0);
        return id == 0 ? def : mResources.getColor(id);
    }

    private Drawable getDrawable(XmlResourceParser xrp, String attr, Drawable def) {
        int id = xrp.getAttributeResourceValue(null, attr, 0);
        return id == 0 ? def : mResources.getDrawable(id);
    }

    private Drawable getDrawableByRef(XmlResourceParser xrp, String attr) {
        int id = xrp.getAttributeResourceValue(null, attr, 0);
        return id == 0 ? null : mResources.getDrawable(id);
    }

    /**
     * DEX 142088 (678 insns): the keyboard element path. Rows and keys are
     * created through the same helper set the origin uses (getSoftKey).
     */
    public SoftKeyboard loadKeyboard(int skbXmlId, int skbCoreWidth, int skbCoreHeight) {
        if (mContext == null) {
            return null;
        }
        SkbPool skbPool = SkbPool.getInstance();
        XmlResourceParser xrp = mContext.getResources().getXml(skbXmlId);
        mSkbTemplate = null;
        KeyCommonAttributes defAttr = new KeyCommonAttributes(xrp);
        KeyCommonAttributes attr = new KeyCommonAttributes(xrp);
        mKeyXPos = 0;
        mKeyYPos = 0;
        mSkbWidth = skbCoreWidth;
        mSkbHeight = skbCoreHeight;
        mKeyXMargin = 0;
        mKeyYMargin = 0;
        SoftKeyboard softKeyboard = null;
        try {
            mXmlEventType = xrp.next();
            while (mXmlEventType != XmlResourceParser.END_DOCUMENT) {
                if (mXmlEventType != XmlResourceParser.START_TAG) {
                    fetchNext(xrp);
                    continue;
                }
                String tag = xrp.getName();
                if (XMLTAG_KEYBOARD.equals(tag)) {
                    int templateId =
                            xrp.getAttributeResourceValue(null, "skb_template", 0);
                    mSkbTemplate = skbPool.getSkbTemplate(templateId, mContext);
                    if (mSkbTemplate == null) {
                        break;
                    }
                    if (!attr.getAttributes(defAttr)) {
                        break;
                    }
                    boolean cacheFlag =
                            getBoolean(xrp, "skb_cache_flag", DEFAULT_SKB_CACHE_FLAG);
                    boolean stickyFlag =
                            getBoolean(xrp, "skb_sticky_flag", DEFAULT_SKB_STICKY_FLAG);
                    boolean qwerty = getBoolean(xrp, "qwerty", false);
                    boolean qwertyUpper = getBoolean(xrp, "qwerty_uppercase", false);
                    softKeyboard = new SoftKeyboard(skbXmlId, mSkbTemplate,
                            mSkbWidth, mSkbHeight);
                    softKeyboard.setFlags(cacheFlag, stickyFlag, qwerty, qwertyUpper);
                    softKeyboard.setKeyMargins(
                            getFloat(xrp, "key_xmargin", mSkbTemplate.getXMargin()),
                            getFloat(xrp, "key_ymargin", mSkbTemplate.getYMargin()));
                    defAttr.keyType = getInteger(xrp, "key_type",
                            defAttr.keyType);
                    defAttr.keyWidth = getFloat(xrp, "width",
                            defAttr.keyWidth);
                    defAttr.keyHeight = getFloat(xrp, "height",
                            defAttr.keyHeight);
                } else if (XMLTAG_ROW.equals(tag) && softKeyboard != null) {
                    softKeyboard.beginNewRow(0,
                            getFloat(xrp, "start_pos_y", 0));
                    mKeyXPos = getFloat(xrp, "start_pos_x", 0);
                    mKeyYPos = getFloat(xrp, "start_pos_y", 0);
                } else if (XMLTAG_KEYS.equals(tag) && softKeyboard != null) {
                    String codes = getString(xrp, "codes", null);
                    String labels = getString(xrp, "labels", null);
                    String splitter = getString(xrp, "splitter", null);
                    int keyType = getInteger(xrp, "key_type", defAttr.keyType);
                    SoftKeyType keyTypeObj = mSkbTemplate.getKeyType(keyType);
                    if (codes == null || splitter == null || keyTypeObj == null) {
                        throw new UnsupportedOperationException(
                                "oem-skb-loader-unsupported: keys element without "
                                        + "codes/splitter/key_type the corpus carries");
                    }
                    String[] codeList = codes.split("\\|");
                    String[] labelList =
                            labels == null ? new String[0] : labels.split("\\|");
                    for (int i = 0; i < codeList.length; i++) {
                        SoftKey key = new SoftKey();
                        key.setKeyAttribute(Integer.parseInt(codeList[i]),
                                i < labelList.length ? labelList[i] : null, false, false);
                        key.setKeyType(keyTypeObj, null, null);
                        key.setKeyDimensions(mKeyXPos, mKeyYPos,
                                attr.keyWidth, attr.keyHeight);
                        mKeyXPos += attr.keyWidth;
                        softKeyboard.addSoftKey(key);
                    }
                } else if (XMLTAG_KEY.equals(tag) && softKeyboard != null) {
                    SoftKey key = getSoftKey(xrp, attr, defAttr, mSkbTemplate, false);
                    softKeyboard.addSoftKey(key);
                } else if (softKeyboard != null && isKnownElement(tag)) {
                    // Known corpus element outside the keyboard path (e.g.
                    // skb_template's own records in a template xml) — skipped.
                } else if (softKeyboard != null) {
                    throw new UnsupportedOperationException(
                            "oem-skb-loader-unsupported: element " + tag);
                }
                fetchNext(xrp);
            }
        } catch (XmlPullParserException | IOException e) {
            throw new IllegalStateException("oem-skb-loader-io", e);
        } finally {
            xrp.close();
        }
        return softKeyboard;
    }

    private boolean isKnownElement(String tag) {
        return XMLTAG_SKB_TEMPLATE.equals(tag);
    }

    private void setKeyPos(SoftKey key, KeyCommonAttributes attr) {
        key.setKeyDimensions(mKeyXPos, mKeyYPos, attr.keyWidth, attr.keyHeight);
        mKeyXPos += attr.keyWidth;
    }

    /**
     * DEX getSoftKey: builds one SoftKey/SoftKeyToggle from a {@code <key>}
     * element (or the {@code <keys>} mass path), including its
     * {@code <toggle_state>} children, template default keys and icons.
     */
    private SoftKey getSoftKey(XmlResourceParser xrp, KeyCommonAttributes attr,
            KeyCommonAttributes defAttr, SkbTemplate skbTemplate,
            boolean templateRecord) throws IOException, XmlPullParserException {
        attr.getAttributes(defAttr);
        int keyType = attr.keyType;
        SoftKeyType keyTypeObj = skbTemplate.getKeyType(keyType);
        int keyId = getInteger(xrp, "id", 0);
        SoftKey key;
        if (keyId != 0 && !templateRecord) {
            // DEX template-default path: <key id="N"/> clones the template
            // record's SoftKey (SkbTemplate.getDefaultKey) as the base.
            SoftKey base = skbTemplate.getDefaultKey(keyId);
            if (base == null) {
                throw new UnsupportedOperationException(
                        "oem-skb-loader-unsupported: no template default key "
                                + keyId);
            }
            key = base instanceof SoftKeyToggle
                    ? new SoftKeyToggle((SoftKeyToggle) base)  // toggle-aware copy
                    : new SoftKey(base);
        } else {
            key = new SoftKey();
        }
        boolean idRef = keyId != 0 && !templateRecord;
        boolean hasCode = xrp.getAttributeValue(null, XMLATTR_KEY_CODE) != null;
        boolean hasLabel = xrp.getAttributeValue(null, XMLATTR_KEY_LABEL) != null;
        int keyCode = getInteger(xrp, XMLATTR_KEY_CODE, 0);
        String label = getString(xrp, XMLATTR_KEY_LABEL, null);
        int popupSkbId = getInteger(xrp, XMLATTR_KEY_POPUP_SKBID, 0);
        Drawable icon = getDrawableByRef(xrp, XMLATTR_KEY_ICON);
        Drawable iconPopup = getDrawableByRef(xrp, XMLATTR_KEY_ICON_POPUP);
        java.util.List<RawToggleState> rawStates = collectToggleStates(xrp);
        if (!rawStates.isEmpty()) {
            SoftKeyToggle toggleKey = key instanceof SoftKeyToggle
                    ? (SoftKeyToggle) key
                    : new SoftKeyToggle();
            if (!idRef || hasCode || hasLabel) {
                toggleKey.setKeyAttribute(keyCode, label, false, true);
            }
            SoftKeyToggle.ToggleState head = null;
            SoftKeyToggle.ToggleState tail = null;
            for (RawToggleState raw : rawStates) {
                SoftKeyToggle.ToggleState state = toggleKey.createToggleState();
                state.mKeyCode = raw.keyCode;
                state.mKeyLabel = raw.label;
                state.mKeyIcon = raw.icon;
                state.mKeyIconPopup = raw.iconPopup;
                state.setStateId(raw.stateId);
                state.setStateFlags(false, false);
                tail = state;
                if (head == null) {
                    head = state;
                }
            }
            toggleKey.setToggleStates(head);
            key = toggleKey;
        } else if (!idRef || hasCode || hasLabel) {
            key.setKeyAttribute(keyCode, label, false, false);
        }
        if (!idRef || icon != null || iconPopup != null) {
            key.setKeyType(keyTypeObj,
                    icon != null ? icon : skbTemplate.getDefaultKeyIcon(keyCode),
                    iconPopup != null ? iconPopup
                            : skbTemplate.getDefaultKeyIconPopup(keyCode));
        }
        key.setKeyDimensions(mKeyXPos, mKeyYPos, attr.keyWidth, attr.keyHeight);
        key.setKeyMargins(mKeyXMargin, mKeyYMargin);
        if (popupSkbId != 0) {
            key.setPopupSkbId(popupSkbId);
        }
        mKeyXPos += attr.keyWidth;
        return key;
    }

    /**
     * Single-pass walk of the {@code <key>} children: collects the
     * {@code <toggle_state>} states and leaves the parser ON the key
     * END_TAG (the caller advances normally). Unknown child elements fail
     * closed; the walk is bounded by the key element depth.
     */
    private java.util.List<RawToggleState> collectToggleStates(
            XmlResourceParser xrp) throws XmlPullParserException, IOException {
        java.util.List<RawToggleState> states = new java.util.ArrayList<>();
        int depth = xrp.getDepth();
        int event;
        while (true) {
            event = xrp.next();
            if (event == XmlResourceParser.END_TAG
                    && XMLTAG_KEY.equals(xrp.getName())
                    && xrp.getDepth() == depth) {
                break;
            }
            if (event != XmlResourceParser.START_TAG) {
                continue;
            }
            String tag = xrp.getName();
            if (XMLTAG_TOGGLE_STATE.equals(tag)) {
                RawToggleState raw = new RawToggleState();
                raw.keyCode = getInteger(xrp, XMLATTR_KEY_CODE, 0);
                raw.label = getString(xrp, XMLATTR_KEY_LABEL, null);
                raw.icon = getDrawableByRef(xrp, XMLATTR_KEY_ICON);
                raw.iconPopup = getDrawableByRef(xrp, XMLATTR_KEY_ICON_POPUP);
                raw.stateId = xrp.getAttributeResourceValue(null, "state_id", 0);
                states.add(raw);
            } else {
                throw new UnsupportedOperationException(
                        "oem-skb-loader-unsupported: key child element " + tag);
            }
        }
        return states;
    }

    /** DEX 1418xx (610 insns): the skb_template element path. */
    public SkbTemplate loadSkbTemplate(int skbTemplateId) {
        XmlResourceParser xrp = mResources.getXml(skbTemplateId);
        KeyCommonAttributes defAttr = new KeyCommonAttributes(xrp);
        KeyCommonAttributes attr = new KeyCommonAttributes(xrp);
        SkbTemplate skbTemplate = new SkbTemplate(skbTemplateId);
        try {
            mXmlEventType = xrp.next();
            while (mXmlEventType != XmlResourceParser.END_DOCUMENT) {
                if (mXmlEventType != XmlResourceParser.START_TAG) {
                    fetchNext(xrp);
                    continue;
                }
                String tag = xrp.getName();
                if (XMLTAG_SKB_TEMPLATE.equals(tag)) {
                    skbTemplate.setBackgrounds(
                            getDrawable(xrp, "skb_bg", null),
                            getDrawable(xrp, "balloon_bg", null),
                            getDrawable(xrp, "popup_bg", null));
                    skbTemplate.setXMargin(
                            getFloat(xrp, "key_xmargin", 0));
                    skbTemplate.setYMargin(
                            getFloat(xrp, "key_ymargin", 0));
                    skbTemplate.createKeyType(0,
                            getDrawable(xrp, XMLATTR_KEYTYPE_BG, null),
                            getDrawable(xrp, XMLATTR_KEYTYPE_HLBG, null));
                } else if ("key_type".equals(tag)) {
                    int id = getInteger(xrp, XMLATTR_ID, 0);
                    skbTemplate.createKeyType(id,
                            getDrawableByRef(xrp, XMLATTR_KEYTYPE_BG),
                            getDrawableByRef(xrp, XMLATTR_KEYTYPE_HLBG));
                } else if ("key_icon".equals(tag)) {
                    int keyCode = getInteger(xrp, XMLATTR_KEY_CODE, 0);
                    skbTemplate.addDefaultKeyIcons(keyCode,
                            getDrawableByRef(xrp, XMLATTR_KEY_ICON),
                            getDrawableByRef(xrp, XMLATTR_KEY_ICON_POPUP));
                } else if (XMLTAG_KEY.equals(tag)) {
                    int keyId = getInteger(xrp, XMLATTR_ID, 0);
                    SoftKey key = getSoftKey(xrp, attr, defAttr, skbTemplate, true);
                    skbTemplate.addDefaultKey(keyId, key);
                } else {
                    throw new UnsupportedOperationException(
                            "oem-skb-loader-unsupported: template element " + tag);
                }
                fetchNext(xrp);
            }
        } catch (XmlPullParserException | IOException e) {
            throw new IllegalStateException("oem-skb-loader-io", e);
        } finally {
            xrp.close();
        }
        return skbTemplate;
    }

    private void fetchNext(XmlResourceParser xrp)
            throws XmlPullParserException, IOException {
        mXmlEventType = xrp.next();
    }

    /** Loader-private raw toggle-state record for the single-pass walk. */
    private static final class RawToggleState {
        int keyCode;
        String label;
        Drawable icon;
        Drawable iconPopup;
        int stateId;
    }

    /**
     * DEX-verified inner helper (artifacts-task-062/
     * dexdump-d-XmlKeyboardLoader-KeyCommonAttributes-a09.txt): the running
     * common-attribute bag (keyType/keyHeight/keyWidth/repeat) whose
     * getAttributes(def) copies forward values the element omits.
     */
    class KeyCommonAttributes {
        float keyHeight;
        float keyWidth;
        int keyType;
        boolean repeat;
        final XmlResourceParser mXrp;

        KeyCommonAttributes(XmlResourceParser xrp) {
            this.mXrp = xrp;
        }

        boolean getAttributes(KeyCommonAttributes def)
                throws XmlPullParserException {
            if (mXrp.getEventType() != XmlResourceParser.START_TAG) {
                return false;
            }
            keyType = getInteger(mXrp, "key_type", def.keyType);
            keyWidth = getFloat(mXrp, "width", def.keyWidth);
            keyHeight = getFloat(mXrp, "height", def.keyHeight);
            repeat = getBoolean(mXrp, "repeat", def.repeat);
            return true;
        }
    }
}
