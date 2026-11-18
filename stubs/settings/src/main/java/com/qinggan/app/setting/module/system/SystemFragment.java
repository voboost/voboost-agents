package com.qinggan.app.setting.module.system;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.fragment.app.Fragment;

import com.qinggan.app.setting.R;
import com.qinggan.app.setting.widget.rc4.ItemTextView;

/** Minimal exact P04 L3 lifecycle and VIN-row fixture. */
public class SystemFragment extends Fragment {
    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        android.content.Context context =
                container == null ? requireContext() : container.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 150));
        row.addView(item(context, R.id.kv_tbox_vin_code, View.VISIBLE));
        row.addView(item(context, R.id.kv_tbox_mcu_res_version, View.GONE));
        row.addView(item(context, R.id.kv_ai_driver, View.INVISIBLE));
        return row;
    }

    public void onLocaleChanged() {}

    public void updateTheme() {}

    @Override
    public void onDestroyView() {
        super.onDestroyView();
    }

    private ItemTextView item(android.content.Context context, int id, int visibility) {
        ItemTextView item = new ItemTextView(context);
        item.setId(id);
        item.setVisibility(visibility);
        item.setLayoutParams(
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1f));
        return item;
    }
}
