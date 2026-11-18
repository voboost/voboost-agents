package com.qinggan.app.setting.activity;

import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.pateo.material.widgets.BoldRadioButton;
import com.pateo.material.widgets.QGRadioGroup;

import java.util.ArrayList;
import java.util.List;

/** A9/A11 Settings root-menu capability fixture; not a product dependency. */
public class MainActivity extends FragmentActivity {
    private ScrollView leftMenuScroll;
    private RadioButton menu_radio_display;
    private RadioButton menu_radio_network;
    private RadioButton menu_radio_privacy;
    private RadioButton menu_radio_recommend;
    private RadioButton menu_radio_sound;
    private RadioButton menu_radio_system;
    private RadioButton menu_radio_vehicle;
    private RadioButton menu_radio_voice;
    private QGRadioGroup radioGroup;
    private LinearLayout rightContentView;
    String[] MAIN_NAV_IDS = {
        "nav_to_WiFi",
        "nav_to_display",
        "nav_to_drive_voice",
        "nav_to_sound_effect",
        "nav_to_remind",
        "nav_to_device",
        "nav_to_menu_privacy_text",
        "nav_to_system"
    };
    List<RadioButton> MAIN_BTNS = new ArrayList<>();
    private int currentMenuItemClick;
    private int lastClickTabId;
    private String currentTag = "system";

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        leftMenuScroll = new ScrollView(this);
        radioGroup = new QGRadioGroup(this);
        leftMenuScroll.addView(radioGroup);
        root.addView(
                leftMenuScroll,
                new LinearLayout.LayoutParams(268, ViewGroup.LayoutParams.MATCH_PARENT));
        rightContentView = new LinearLayout(this);
        rightContentView.setId(android.view.View.generateViewId());
        root.addView(
                rightContentView,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f));

        menu_radio_network = addMenuButton("Network", 0);
        menu_radio_display = addMenuButton("Display", 40);
        menu_radio_voice = addMenuButton("Voice", 40);
        menu_radio_sound = addMenuButton("Sound", 40);
        menu_radio_recommend = addMenuButton("Recommend", 40);
        menu_radio_vehicle = addMenuButton("Vehicle", 40);
        menu_radio_privacy = addMenuButton("Privacy", 40);
        menu_radio_system = addMenuButton("System", 40);
        radioGroup.setOnQGCheckedChangeListener(
                new android.widget.RadioGroup.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(android.widget.RadioGroup group, int checkedId) {
                        if (checkedId == menu_radio_system.getId()) {
                            changeOrCreateFragment("system");
                        }
                    }
                });
        setContentView(root);
    }

    private RadioButton addMenuButton(String text, int topMargin) {
        BoldRadioButton button = new BoldRadioButton(this);
        button.setText(text);
        button.setId(android.view.View.generateViewId());
        android.widget.RadioGroup.LayoutParams params =
                new android.widget.RadioGroup.LayoutParams(268, 100);
        params.topMargin = topMargin;
        radioGroup.addView(button, params);
        MAIN_BTNS.add(button);
        return button;
    }

    public void changeOrCreateFragment(String tag) {
        currentTag = tag;
        androidx.fragment.app.FragmentManager manager = getSupportFragmentManager();
        androidx.fragment.app.FragmentTransaction transaction = manager.beginTransaction();
        Fragment target = manager.findFragmentByTag(tag);
        if (target != null) {
            for (Fragment fragment : manager.getFragments()) {
                if (fragment == target) {
                    transaction.show(fragment);
                } else {
                    transaction.hide(fragment);
                }
            }
        } else {
            for (Fragment fragment : manager.getFragments()) {
                transaction.hide(fragment);
            }
            target = createFragmentByTag(tag);
            if (target != null) {
                transaction.add(rightContentView.getId(), target, tag);
            }
        }
        transaction.commitAllowingStateLoss();
        manager.executePendingTransactions();
    }

    public Fragment createFragmentByTag(String tag) {
        return new Fragment();
    }

    public void updateTheme() {}

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    public String currentTag() {
        return currentTag;
    }

    public int currentMenuItemClick() {
        return currentMenuItemClick;
    }

    public int lastClickTabId() {
        return lastClickTabId;
    }
}
