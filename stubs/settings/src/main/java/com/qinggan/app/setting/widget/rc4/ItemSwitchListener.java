package com.qinggan.app.setting.widget.rc4;

import android.widget.CompoundButton;

/** Exact listener descriptor consumed reflectively by the injected UI. */
public interface ItemSwitchListener {
    void onCommonSwitchClick(ItemSwitcherView view, CompoundButton button, boolean checked);
}
