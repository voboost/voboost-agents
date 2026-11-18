package com.qinggan.app.qgime;

import android.graphics.drawable.Drawable;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage-062 (059b) DEX-verified {@code com.qinggan.app.qgime.SoftKeyboard}
 * (artifacts-task-062/dexdump-d-SoftKeyboard-a09.txt): the exact origin
 * field surface and the member surface the loader, SkbPool and the
 * contracts bind (setFlags, addSoftKey, beginNewRow, cache ids,
 * newly-loaded flag, toggle-state enable/disable, qwerty switch).
 * Rendering-adjaneous behavior is NOT carried — no drawing claim.
 */
public class SoftKeyboard {

    /** DEX-verified {@code SoftKeyboard$KeyRow}: the mSoftKeys list. */
    public class KeyRow {
        public final List<SoftKey> mSoftKeys = new ArrayList<>();
        public int mKeyWidth;
        public int mKeyHeight;
        public int mStartPosX;
        public int mStartPosY;
        public float mKeyXMargin;
        public float mKeyYMargin;
        public boolean mKeysAreInRange;
        public boolean mEnabled;
        public boolean mIsCursor;
    }

    private Drawable mBalloonBg;
    private boolean mCacheFlag;
    private int mCacheId;
    private int mEnabledRowId;
    private boolean mIsQwerty;
    private boolean mIsQwertyUpperCase;
    private final List<KeyRow> mKeyRows = new ArrayList<>();
    private float mKeyXMargin;
    private float mKeyYMargin;
    private boolean mNewlyLoadedFlag;
    private Drawable mPopupBg;
    private Drawable mSkbBg;
    private int mSkbCoreHeight;
    private int mSkbCoreWidth;
    private final SkbTemplate mSkbTemplate;
    private int mSkbXmlId;
    private boolean mStickyFlag;
    private final Rect mTmpRect = new Rect();

    public SoftKeyboard(int skbXmlId, SkbTemplate skbTemplate, int skbCoreWidth,
            int skbCoreHeight) {
        this.mSkbXmlId = skbXmlId;
        this.mSkbTemplate = skbTemplate;
        this.mSkbCoreWidth = skbCoreWidth;
        this.mSkbCoreHeight = skbCoreHeight;
        // Origin: the qwerty flags come from the template's keyboard defaults.
        this.mIsQwerty = false;
        this.mIsQwertyUpperCase = false;
    }

    public void setFlags(boolean cacheFlag, boolean stickyFlag, boolean isQwerty,
            boolean isQwertyUpperCase) {
        this.mCacheFlag = cacheFlag;
        this.mStickyFlag = stickyFlag;
        this.mIsQwerty = isQwerty;
        this.mIsQwertyUpperCase = isQwertyUpperCase;
    }

    /** Origin descriptor beginNewRow(IF)V: the row id and its Y start. */
    public void beginNewRow(int rowId, float startPosY) {
        KeyRow row = new KeyRow();
        row.mStartPosY = Math.round(startPosY * mSkbCoreHeight);
        row.mEnabled = rowId == 0;
        mKeyRows.add(row);
        this.mLastRowId = rowId;
    }

    /** Declared additive seam: the loader tracks the current row id. */
    public int getLastRowId() {
        return mLastRowId;
    }

    private int mLastRowId;

    /** Origin descriptor setSkbCoreSize(II)V. */
    public void setSkbCoreSize(int skbCoreWidth, int skbCoreHeight) {
        this.mSkbCoreWidth = skbCoreWidth;
        this.mSkbCoreHeight = skbCoreHeight;
    }

    public boolean addSoftKey(SoftKey softKey) {
        if (softKey == null || mKeyRows.isEmpty()) {
            return false;
        }
        KeyRow row = mKeyRows.get(mKeyRows.size() - 1);
        softKey.setSkbCoreSize(mSkbCoreWidth, mSkbCoreHeight);
        row.mSoftKeys.add(softKey);
        return true;
    }

    public int getKeyRowsCount() {
        return mKeyRows.size();
    }

    public KeyRow getKeyRow(int rowId) {
        return mKeyRows.get(rowId);
    }

    public void setKeyMargins(float xMargin, float yMargin) {
        this.mKeyXMargin = xMargin;
        this.mKeyYMargin = yMargin;
    }

    public void enableToggleStates(InputModeSwitcher.ToggleStates toggleStates) {
        // Declared branch-limited: the origin walks the enabled toggle rows
        // through mEnabledRowId; the slice keeps the row-id observable only.
        this.mEnabledRowId = toggleStates == null ? 0 : toggleStates.mRowIdToEnable;
    }

    public void disableToggleState(int rowId, boolean disable) {
        this.mEnabledRowId = disable ? 0 : rowId;
    }

    /** Origin descriptor switchQwertyMode(IZ)V: row id + upper case. */
    public void switchQwertyMode(int rowId, boolean upperCase) {
        this.mIsQwertyUpperCase = upperCase;
        if (rowId >= 0 && rowId < mKeyRows.size()) {
            for (SoftKey key : mKeyRows.get(rowId).mSoftKeys) {
                key.changeCase(upperCase);
            }
        }
    }

    public int getCacheId() {
        return mCacheId;
    }

    public void setCacheId(int cacheId) {
        this.mCacheId = cacheId;
    }

    public int getSkbXmlId() {
        return mSkbXmlId;
    }

    public void setNewlyLoadedFlag(boolean newlyLoaded) {
        this.mNewlyLoadedFlag = newlyLoaded;
    }

    public boolean isQwertyUpperCase() {
        return mIsQwertyUpperCase;
    }

    public SkbTemplate getSkbTemplate() {
        return mSkbTemplate;
    }
}
