package com.qinggan.app.qgime;

import android.graphics.drawable.Drawable;

import java.util.Vector;

/**
 * Stage-062 (059b) DEX-verified {@code com.qinggan.app.qgime.SkbTemplate}
 * (artifacts-task-062/dexdump-d-SkbTemplate-a09.txt): the exact origin field
 * surface (mBalloonBg/mPopupBg/mSkbBg Drawables, mKeyIconRecords/
 * mKeyRecords/mKeyTypeList Vectors, mSkbTemplateId I, mXMargin/mYMargin F)
 * and the member surface the loader, SkbPool and the contracts bind.
 *
 * <p>Record semantics (addDefaultKey/getDefaultKey bytecode): mKeyRecords is
 * scanned linearly; the FIRST record whose keyId is &gt;= the requested id is
 * the candidate, and only an exact keyId match returns its SoftKey. Branch-
 * limited: rendering-adjacent members beyond this surface fail closed or are
 * not carried — no drawing claim.</p>
 */
public class SkbTemplate {
    private Drawable mBalloonBg;
    private final Vector<KeyIconRecord> mKeyIconRecords = new Vector<>();
    private final Vector<KeyRecord> mKeyRecords = new Vector<>();
    private final Vector<SoftKeyType> mKeyTypeList = new Vector<>();
    private Drawable mPopupBg;
    private Drawable mSkbBg;
    private int mSkbTemplateId;
    private float mXMargin;
    private float mYMargin;

    public SkbTemplate(int skbTemplateId) {
        this.mSkbTemplateId = skbTemplateId;
    }

    public void setBackgrounds(Drawable skbBg, Drawable balloonBg, Drawable popupBg) {
        this.mSkbBg = skbBg;
        this.mBalloonBg = balloonBg;
        this.mPopupBg = popupBg;
    }

    public Drawable getSkbBackground() {
        return mSkbBg;
    }

    public Drawable getBalloonBackground() {
        return mBalloonBg;
    }

    public Drawable getPopupBackground() {
        return mPopupBg;
    }

    public void setXMargin(float xMargin) {
        this.mXMargin = xMargin;
    }

    public void setYMargin(float yMargin) {
        this.mYMargin = yMargin;
    }

    public float getXMargin() {
        return mXMargin;
    }

    public float getYMargin() {
        return mYMargin;
    }

    public int getSkbTemplateId() {
        return mSkbTemplateId;
    }

    /**
     * Origin bytecode (13dd6c): null key ignored; the record is INSERTED
     * before the first record whose keyId &gt;= the new keyId (ordered list).
     */
    public void addDefaultKey(int keyId, SoftKey softKey) {
        if (softKey == null) {
            return;
        }
        KeyRecord record = new KeyRecord();
        record.keyId = keyId;
        record.softKey = softKey;
        int insertAt = mKeyRecords.size();
        for (int i = 0; i < mKeyRecords.size(); i++) {
            if (mKeyRecords.get(i).keyId >= keyId) {
                insertAt = i;
                break;
            }
        }
        mKeyRecords.insertElementAt(record, insertAt);
    }

    /** Origin bytecode (13dc28): exact keyId match only, else null. */
    public SoftKey getDefaultKey(int keyId) {
        for (KeyRecord record : mKeyRecords) {
            if (record.keyId >= keyId) {
                if (record.keyId == keyId) {
                    return record.softKey;
                }
                break;
            }
        }
        return null;
    }

    public void addDefaultKeyIcons(int keyCode, Drawable icon, Drawable iconPopup) {
        KeyIconRecord record = new KeyIconRecord();
        record.keyCode = keyCode;
        record.keyIcon = icon;
        record.keyIconPopup = iconPopup;
        mKeyIconRecords.add(record);
    }

    /** Origin bytecode (13db18): first exact keyCode match, else null. */
    public Drawable getDefaultKeyIcon(int keyCode) {
        for (KeyIconRecord record : mKeyIconRecords) {
            if (record.keyCode == keyCode) {
                return record.keyIcon;
            }
        }
        return null;
    }

    public Drawable getDefaultKeyIconPopup(int keyCode) {
        for (KeyIconRecord record : mKeyIconRecords) {
            if (record.keyCode == keyCode) {
                return record.keyIconPopup;
            }
        }
        return null;
    }

    public SoftKeyType createKeyType(int keyTypeId, Drawable bg, Drawable hlBg) {
        SoftKeyType keyType = new SoftKeyType(keyTypeId, bg, hlBg);
        mKeyTypeList.add(keyType);
        return keyType;
    }

    public boolean addKeyType(SoftKeyType keyType) {
        return mKeyTypeList.add(keyType);
    }

    /** First key type whose mKeyTypeId matches, else null. */
    public SoftKeyType getKeyType(int keyTypeId) {
        for (SoftKeyType keyType : mKeyTypeList) {
            if (keyType.mKeyTypeId == keyTypeId) {
                return keyType;
            }
        }
        return null;
    }
}
