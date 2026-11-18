package com.qinggan.app.launcher.adapter;

import android.content.res.Resources;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.qinggan.app.launcher.bean.AppBean;
import java.util.List;

/**
 * NXP grid binder exposing every overload the nxp-v1 contract binds.
 *
 * <p>Deliberately not a {@code RecyclerView.Adapter} subclass: the OEM class carries the
 * typed and erased {@code onBindViewHolder} overloads with the exact descriptors in the
 * contract, which a generic {@code Adapter<AppViewHolder>} cannot express in Java.
 */
public class AllAppAdapter {
    private List<AppBean> mAppBeans;

    public AllAppAdapter(List<AppBean> appBeans) {
        this.mAppBeans = appBeans;
    }

    public void onBindViewHolder(AppViewHolder holder, int position) {
        AppBean bean = mAppBeans.get(position);
        if (bean.getNameRes() == 0 || bean.getIcon() == 0) {
            throw new Resources.NotFoundException("zero-resource synthetic bean reached OEM binder");
        }
        holder.itemView.setTag(bean);
        holder.nameView.setText(bean.getNameRes());
        holder.iconView.setTag(bean.getIcon());
    }

    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
        // Erased two-argument OEM overload.
    }

    public void onBindViewHolder(AppViewHolder holder, int position, List<Object> payloads) {
        onBindViewHolder(holder, position);
    }

    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, List<Object> payloads) {
        // Erased three-argument OEM overload.
    }

    /** Holder exposing the OEM field layout resolved by the contract bindings. */
    public static class AppViewHolder extends RecyclerView.ViewHolder {
        View iconView;
        TextView nameView;

        public AppViewHolder(View itemView, View iconView, TextView nameView) {
            super(itemView);
            this.iconView = iconView;
            this.nameView = nameView;
        }
    }
}
