package com.qinggan.app.setting.widget.rc4;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Behavioral fixture for the stable Settings toggle-row contract. */
public class ItemSwitcherView extends LinearLayout {
    private final TextView title;
    private final TextView description;
    private final CheckBox toggle;
    private ItemSwitchListener listener;
    private boolean applying;

    public ItemSwitcherView(Context context) {
        this(context, null);
    }

    public ItemSwitcherView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        android.view.LayoutInflater.from(context).inflate(com.qinggan.app.setting.R.layout.hint_switch, this, true);
        title = findViewById(com.qinggan.app.setting.R.id.hint_switch_title);
        description = findViewById(com.qinggan.app.setting.R.id.hint_content_bottom);
        toggle = findViewById(com.qinggan.app.setting.R.id.hint_switch_button);
        description.setVisibility(GONE);
        toggle.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        if (!applying && listener != null) {
                            listener.onCommonSwitchClick(ItemSwitcherView.this, button, checked);
                        }
                    }
                });
    }

    public void setTitleStr(String value) {
        title.setText(value);
    }

    public void setDesc(String value) {
        description.setText(value);
        description.setVisibility(value == null || value.isEmpty() ? GONE : VISIBLE);
    }

    public void setChecked(boolean checked) {
        applying = true;
        try {
            toggle.setChecked(checked);
        } finally {
            applying = false;
        }
    }

    public void setItemSwitchListener(ItemSwitchListener listener) {
        this.listener = listener;
    }

    public void updateTheme() {}

    public CharSequence title() {
        return title.getText();
    }

    public CharSequence description() {
        return description.getText();
    }

    public CheckBox toggle() {
        return toggle;
    }
}
