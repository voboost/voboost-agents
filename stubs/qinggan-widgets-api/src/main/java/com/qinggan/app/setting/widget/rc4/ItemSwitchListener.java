package com.qinggan.app.setting.widget.rc4;

import android.widget.CompoundButton;

/**
 * Compile-only API surface resolved from the host Settings process at runtime.
 *
 * Confirmed OEM ABI (Setting-93ecb87389b6, 6.0.3):
 *   void onCommonSwitchClick(ItemSwitcherView, CompoundButton, boolean)
 */
public interface ItemSwitchListener {
    void onCommonSwitchClick(ItemSwitcherView itemSwitcherView, CompoundButton compoundButton, boolean z);
}
