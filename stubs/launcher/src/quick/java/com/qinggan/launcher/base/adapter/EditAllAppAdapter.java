package com.qinggan.launcher.base.adapter;

import android.content.res.Resources;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.qinggan.launcher.base.bean.AppBean;
import java.util.List;

/** Semantic edit-all binder with the same zero-resource hazard as OEM. */
public class EditAllAppAdapter extends RecyclerView.Adapter<EditAllAppAdapter.AppViewHolder> {
    private List<AppBean> mAppBeans;

    public EditAllAppAdapter(List<AppBean> appBeans) {
        this.mAppBeans = appBeans;
    }

    @Override
    public int getItemCount() {
        return mAppBeans == null ? 0 : mAppBeans.size();
    }

    @Override
    public void onBindViewHolder(AppViewHolder holder, int position) {
        bind(holder, mAppBeans.get(position));
    }

    @Override
    public void onBindViewHolder(AppViewHolder holder, int position, List<Object> payloads) {
        bind(holder, mAppBeans.get(position));
    }

    private static void bind(AppViewHolder holder, AppBean bean) {
        if (bean.getNameRes() == 0 || bean.getIcon() == 0) {
            throw new Resources.NotFoundException("zero-resource synthetic bean reached OEM binder");
        }
        holder.itemView.setTag(bean);
        holder.nameView.setText(bean.getNameRes());
        holder.iconView.setTag(bean.getIcon());
    }

    static class AppViewHolder extends RecyclerView.ViewHolder {
        View iconView;
        TextView nameView;

        public AppViewHolder(View itemView, View iconView, TextView nameView) {
            super(itemView);
            this.iconView = iconView;
            this.nameView = nameView;
        }
    }
}
