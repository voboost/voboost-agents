// OEM slice: profile=free11-ru-rc71
// Method-extract from the retained decompile listed in
// stubs/fixtures/free11-ru-rc71/setting-manifest.json (sourceSha256 below).
// Critical members kept verbatim: MAIN_NAV_IDS, MAIN_BTNS, radioGroup, onCheckedChanged, performMenuOpen, changeOrCreateFragment, createFragmentByTag
// Adaptations (declared in the manifest):
//   strip-unsupported-imports, stub-fragment-instantiation,
//   keep-menu-radio-buttons-creation-and-listener-firing.
// Test-only file: never packaged into production DEX (FIX04).
package com.qinggan.app.setting.activity;

import android.os.Bundle;
import android.util.Log;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import com.qinggan.app.setting.R;
import com.pateo.material.widgets.QGRadioGroup;
import java.util.ArrayList;
import java.util.List;
// Per-profile resource ids pinned from public.xml evidence:
//   {"main_contentView": "0x7f0a0291", "menu_radio_display": "0x7f0a02a3", "menu_radio_group": "0x7f0a02a4", "menu_radio_network": "0x7f0a02a5", "menu_radio_privacy": "0x7f0a02a6", "menu_radio_recommend": "0x7f0a02a7", "menu_radio_sound": "0x7f0a02a8", "menu_radio_system": "0x7f0a02a9", "menu_radio_vehicle": "0x7f0a02aa", "menu_radio_voice": "0x7f0a02ab", "root_layout": "0x7f0a03f6"}

public class MainActivity extends FragmentActivity {
    private static final String TAG = "Setting";
    private QGRadioGroup radioGroup;
    private RadioButton menu_radio_network;
    private RadioButton menu_radio_vehicle;
    private RadioButton menu_radio_privacy;
    private RadioButton menu_radio_display;
    private RadioButton menu_radio_voice;
    private RadioButton menu_radio_sound;
    private RadioButton menu_radio_recommend;
    private RadioButton menu_radio_system;
    public static final String RECOMMEND = "recommend";
    public static final String SOUND = "sound";
    String[] MAIN_NAV_IDS = {"nav_to_WiFi", "nav_to_display", "nav_to_drive_voice", "nav_to_sound_effect", "nav_to_remind", "nav_to_device", "nav_to_menu_privacy_text", "nav_to_system"};
    List<RadioButton> MAIN_BTNS = new ArrayList();
    private int currentMenuItemClick;
    private int lastClickTabId;
    private final RadioGroup.OnCheckedChangeListener onCheckedChangeListener = new RadioGroup.OnCheckedChangeListener() {
        @Override
        public void onCheckedChanged(RadioGroup radioGroup, int i) {
            if (currentMenuItemClick == i) {
                return;
            }
            performMenuOpen(i);
        }
    };

    @Override
    protected void onCreate(Bundle bundle) {
        // Adaptation point (interception): a registered production
        // hook chain runs instead of the stock body; the stock body
        // runs exactly once inside the callback's original invoke.
        if (OemHookAdapter.interceptOnCreate(this, bundle)) {
            return;
        }
        super.onCreate(bundle);
        lastClickTabId = R.id.menu_radio_network;
        setContentView(R.layout.activity_root);
        initView();
        initListener();
    }

    private void initView() {
        radioGroup = (QGRadioGroup) findViewById(R.id.menu_radio_group);
        menu_radio_network = (RadioButton) findViewById(R.id.menu_radio_network);
        menu_radio_vehicle = (RadioButton) findViewById(R.id.menu_radio_vehicle);
        menu_radio_privacy = (RadioButton) findViewById(R.id.menu_radio_privacy);
        menu_radio_display = (RadioButton) findViewById(R.id.menu_radio_display);
        menu_radio_voice = (RadioButton) findViewById(R.id.menu_radio_voice);
        menu_radio_sound = (RadioButton) findViewById(R.id.menu_radio_sound);
        menu_radio_recommend = (RadioButton) findViewById(R.id.menu_radio_recommend);
        menu_radio_system = (RadioButton) findViewById(R.id.menu_radio_system);
    }

    private void initListener() {
        radioGroup.setOnQGCheckedChangeListener(onCheckedChangeListener);
    }

    // Extracted from the retained origin for profile=free11-ru-rc71
    private void performMenuOpen(int i) {
        if (i == R.id.menu_radio_display) {
            currentMenuItemClick = R.id.menu_radio_display;
            lastClickTabId = R.id.menu_radio_display;
            changeOrCreateFragment("display");
            return;
        }
        if (i == R.id.menu_radio_network) {
            currentMenuItemClick = R.id.menu_radio_network;
            lastClickTabId = R.id.menu_radio_network;
            changeOrCreateFragment("network");
            return;
        }
        if (i == R.id.menu_radio_privacy) {
            currentMenuItemClick = R.id.menu_radio_privacy;
            lastClickTabId = R.id.menu_radio_privacy;
            changeOrCreateFragment("privacy");
            return;
        }
        if (i == R.id.menu_radio_recommend) {
            currentMenuItemClick = R.id.menu_radio_recommend;
            lastClickTabId = R.id.menu_radio_recommend;
            changeOrCreateFragment(RECOMMEND);
            return;
        }
        if (i == R.id.menu_radio_sound) {
            currentMenuItemClick = R.id.menu_radio_sound;
            lastClickTabId = R.id.menu_radio_sound;
            changeOrCreateFragment(SOUND);
            return;
        }
        if (i == R.id.menu_radio_system) {
            currentMenuItemClick = R.id.menu_radio_system;
            lastClickTabId = R.id.menu_radio_system;
            changeOrCreateFragment("system");
            return;
        }
        if (i == R.id.menu_radio_vehicle) {
            currentMenuItemClick = R.id.menu_radio_vehicle;
            lastClickTabId = R.id.menu_radio_vehicle;
            changeOrCreateFragment("vehicle");
            return;
        }
        if (i == R.id.menu_radio_voice) {
            currentMenuItemClick = R.id.menu_radio_voice;
            lastClickTabId = R.id.menu_radio_voice;
            changeOrCreateFragment("voice");
            return;
        }
    }

    public void changeOrCreateFragment(String str) {
        try {
            Log.i(TAG, "changeOrCreateFragment tag --- " + str);
            FragmentManager supportFragmentManager = getSupportFragmentManager();
            FragmentTransaction fragmentTransactionBeginTransaction = supportFragmentManager.beginTransaction();
            List<Fragment> fragments = supportFragmentManager.getFragments();
            Fragment fragmentFindFragmentByTag = supportFragmentManager.findFragmentByTag(str);
            if (fragmentFindFragmentByTag != null) {
                Log.i(TAG, "targetFragment != null");
                for (Fragment fragment : fragments) {
                    if (fragment == fragmentFindFragmentByTag) {
                        Log.i(TAG, "f == targetFragment" + fragment.getTag());
                        fragmentTransactionBeginTransaction.show(fragment);
                    } else {
                        Log.i(TAG, "f == targetFragment, hide" + fragment.getTag());
                        fragmentTransactionBeginTransaction.hide(fragment);
                    }
                }
            } else {
                for (Fragment fragment2 : fragments) {
                    fragmentTransactionBeginTransaction.hide(fragment2);
                    Log.i(TAG, "f == targetFragment, hide" + fragment2.getTag());
                }
                Fragment fragmentCreateFragmentByTag = createFragmentByTag(str);
                Log.i(TAG, "createFragmentByTag tag ===" + fragmentCreateFragmentByTag.getTag());
                if (!fragmentCreateFragmentByTag.isAdded()) {
                    Log.i(TAG, "add targetFragment tag --- " + str);
                    fragmentTransactionBeginTransaction.add(R.id.main_contentView, fragmentCreateFragmentByTag, str);
                } else {
                    Log.i(TAG, "add targetFragment tag show --- " + str);
                    fragmentTransactionBeginTransaction.show(fragmentCreateFragmentByTag);
                }
            }
            fragmentTransactionBeginTransaction.commitAllowingStateLoss();
            supportFragmentManager.executePendingTransactions();
        } catch (Exception e) {
                        Log.i(TAG, "changeOrCreateFragment Exception --- " + e.getMessage());
        }
    }

    public Fragment createFragmentByTag(String str) {
        // Adaptation point: production hooks registered on
        // this member dispatch through the boundary; without a
        // registration the stock switch below runs unchanged.
        // Adaptation point (interception): consumed means the hook
        // chain produced the fragment (short-circuit or original).
        OemHookAdapter.CreateFragmentOutcome outcome =
                OemHookAdapter.interceptCreateFragment(this, str);
        if (outcome.consumed) {
            return outcome.fragment;
        }
        switch (str) {
            case "network":
                return new Fragment();
            case "vehicle":
                return new Fragment();
            case "display":
                return new Fragment();
            case "voice":
                return new Fragment();
            case "sound":
                return new Fragment();
            case "recommend":
                return new Fragment();
            case "system":
                return new Fragment();
            case "privacy":
                return new Fragment();
            default:
                return null;
        }
    }

    public void updateTheme() {
        if (OemHookAdapter.interceptUpdateTheme(this)) {
            return;
        }
    }

    @Override
    public void onWindowFocusChanged(boolean z) {
        if (OemHookAdapter.interceptOnWindowFocusChanged(this, z)) {
            return;
        }
        super.onWindowFocusChanged(z);
        if (!z) {
            return;
        }
        if (lastClickTabId != 0) {
            RadioButton button = (RadioButton) findViewById(lastClickTabId);
            if (button != null) {
                button.setChecked(true);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (OemHookAdapter.interceptOnDestroy(this)) {
            return;
        }
        super.onDestroy();
    }

    public int lastClickTabId() {
        return lastClickTabId;
    }

    public int currentMenuItemClick() {
        return currentMenuItemClick;
    }
}
