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

    public abstract static class AdapterDataObserver {
        public void onChanged() {}
    }

    public abstract static class Adapter<VH extends ViewHolder> {
        private final java.util.List<AdapterDataObserver> observers = new java.util.ArrayList<>();

        public abstract int getItemCount();

        public void registerAdapterDataObserver(AdapterDataObserver observer) { observers.add(observer); }

        public final void notifyDataSetChanged() {
            for (AdapterDataObserver observer : observers) observer.onChanged();
        }

        public abstract void onBindViewHolder(VH holder, int position);

        public void onBindViewHolder(VH holder, int position, List<Object> payloads) {
            onBindViewHolder(holder, position);
        }
    }
}
