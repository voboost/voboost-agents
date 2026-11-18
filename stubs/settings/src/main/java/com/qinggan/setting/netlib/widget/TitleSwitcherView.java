package com.qinggan.setting.netlib.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.RelativeLayout;
import android.widget.TextView;

/** Real-shape stable-FQCN section-title fixture. */
public class TitleSwitcherView extends RelativeLayout {
    private final TextView titleView;
    private boolean hasSwitcher;
    private boolean checked;
    private OnCheckedChangeListener listener;

    public TitleSwitcherView(Context context) {
        super(context);
        titleView = createTitle(context);
    }

    public TitleSwitcherView(Context context, AttributeSet attrs) {
        super(context, attrs);
        titleView = createTitle(context);
    }

    private TextView createTitle(Context context) {
        TextView title = new TextView(context);
        title.setId(com.qinggan.app.setting.R.id.tv_header_title);
        addView(title, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        return title;
    }

    public void setTitleTv(String title) {
        titleView.setText(title);
    }

    public String title() {
        return titleView.getText().toString();
    }

    public void setHasSwitcher(boolean hasSwitcher) {
        this.hasSwitcher = hasSwitcher;
    }

    public boolean hasSwitcher() {
        return hasSwitcher;
    }

    public void setSwitcherCheck(boolean checked) { this.checked = checked; }
    public boolean isChecked() { return checked; }
    public void setOnCheckedChangeListener(OnCheckedChangeListener listener) { this.listener = listener; }
    public interface OnCheckedChangeListener {
        void onCheckedChanged(android.view.View view, com.pateo.material.widgets.QGCheckBox button,
                boolean checked);
    }
    public void updateTheme() {}
}
