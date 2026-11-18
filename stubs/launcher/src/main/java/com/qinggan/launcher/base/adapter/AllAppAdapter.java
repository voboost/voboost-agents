package com.qinggan.launcher.base.adapter;

import android.content.res.Resources;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.qinggan.launcher.base.bean.AppBean;
import java.util.List;

/** Base-grid binder that deliberately rejects zero-resource synthetic beans. */
public class AllAppAdapter extends RecyclerView.Adapter<AllAppAdapter.AppViewHolder> {
    private List<AppBean> mAppBeans;

    public AllAppAdapter(List<AppBean> appBeans) {
        this.mAppBeans = appBeans;
    }

    @Override
    public int getItemCount() { return mAppBeans == null ? 0 : mAppBeans.size(); }

    @Override
    public void onBindViewHolder(AppViewHolder holder, int position) {
        AppBean bean = mAppBeans.get(position);
        if (bean.getNameRes() == 0 || bean.getIcon() == 0) {
            throw new Resources.NotFoundException("zero-resource synthetic bean reached OEM binder");
        }
        holder.itemView.setTag(bean);
        holder.nameView.setText(bean.getNameRes());
        holder.iconView.setTag(bean.getIcon());
        holder.iconView.setBackground(com.qinggan.theme.SkinResourceManager
                .getInstance(holder.iconView.getContext()).getDrawable(bean.getIcon()));
    }

    @Override
    public void onBindViewHolder(AppViewHolder holder, int position, List<Object> payloads) {
        onBindViewHolder(holder, position);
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
