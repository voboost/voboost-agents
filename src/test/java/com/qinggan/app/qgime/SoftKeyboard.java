package com.qinggan.app.qgime;

import java.util.ArrayList;
import java.util.List;

/** Test-only mirror of the OEM soft keyboard aggregate. */
public class SoftKeyboard {
    public static final class KeyRow {
        private final List<SoftKey> mSoftKeys = new ArrayList<>();

        public List<SoftKey> softKeysFixture() {
            return mSoftKeys;
        }
    }

    private final List<KeyRow> mKeyRows = new ArrayList<>();
    private boolean mIsQwertyUpperCase;

    public SoftKeyboard(int xmlId, SkbTemplate template, int width, int height) {}

    public void setCacheId(int id) {}

    public int getCacheId() {
        return 0;
    }

    public int getSkbXmlId() {
        return 0;
    }

    public void setSkbCoreSize(int width, int height) {}

    public void setNewlyLoadedFlag(boolean flag) {}

    public void beginNewRow(int rowId, float height) {
        mKeyRows.add(new KeyRow());
    }

    public boolean addSoftKey(SoftKey key) {
        return true;
    }

    public void switchQwertyMode(int mode, boolean upper) {}

    public void enableToggleStates(InputModeSwitcher.ToggleStates states) {}

    public void disableToggleState(int stateId, boolean flag) {}

    public void setFlags(boolean cache, boolean sticky, boolean qwerty, boolean upper) {}

    public void setKeyMargins(float x, float y) {}

    List<KeyRow> keyRowsFixture() {
        return mKeyRows;
    }
}
