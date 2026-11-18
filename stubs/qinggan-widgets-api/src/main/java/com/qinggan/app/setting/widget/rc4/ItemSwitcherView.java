package com.qinggan.app.setting.widget.rc4;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RelativeLayout;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 *   public ItemSwitcherView(Context)
 *   public void setTitleStr(String)
 *   public void setDesc(String)
 *   public void setChecked(boolean)
 *   public void setItemSwitchListener(ItemSwitchListener)
 *   public void updateTheme()
 */
public class ItemSwitcherView extends RelativeLayout {
    public ItemSwitcherView(Context context) {
        super(context);
    }

    public ItemSwitcherView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    public ItemSwitcherView(Context context, AttributeSet attributeSet, int i) {
        super(context, attributeSet, i);
    }

    public void setItemSwitchListener(ItemSwitchListener itemSwitchListener) {}

    public boolean getChecked() {
        return false;
    }

    public void setChecked(boolean z) {}

    public String getDesc() {
        return null;
    }

    public void setDesc(String str) {}

    public String getTitleStr() {
        return null;
    }

    public void setTitleStr(String str) {}

    public void updateTheme() {}
}
