package androidx.recyclerview.widget;

import android.view.View;
import java.util.List;

/** Minimal semantic RecyclerView surface needed to generate OEM binder bridges. */
public final class RecyclerView {
    private RecyclerView() {}

    public abstract static class ViewHolder {
        public final View itemView;

        protected ViewHolder(View itemView) {
            this.itemView = itemView;
        }
    }

    public abstract static class Adapter<VH extends ViewHolder> {
        public abstract void onBindViewHolder(VH holder, int position);

        public void onBindViewHolder(VH holder, int position, List<Object> payloads) {
            onBindViewHolder(holder, position);
        }
    }
}
