package com.qinggan.launcher.base.adapter;

import static org.junit.Assert.assertThrows;

import android.content.Context;
import android.content.res.Resources;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;
import com.qinggan.launcher.base.bean.AppBean;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AllAppAdapterSemanticTest {
    private AllAppAdapter adapter;
    private AllAppAdapter.AppViewHolder holder;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        AppBean synthetic = new AppBean(0, 0, "test.package");
        adapter = new AllAppAdapter(Collections.singletonList(synthetic));
        holder =
                new AllAppAdapter.AppViewHolder(
                        new View(context), new View(context), new TextView(context));
    }

    @Test
    public void everyTypedAndErasedBinderPathDereferencesZeroResources() {
        assertThrows(
                Resources.NotFoundException.class,
                () -> adapter.onBindViewHolder(holder, 0));
        assertThrows(
                Resources.NotFoundException.class,
                () -> adapter.onBindViewHolder(holder, 0, Collections.emptyList()));
        assertThrows(
                Resources.NotFoundException.class,
                () -> adapter.onBindViewHolder(holder, 0, Arrays.<Object>asList(1)));

        RecyclerView.Adapter<RecyclerView.ViewHolder> erased =
                castToFrameworkAdapter(adapter);
        assertThrows(
                Resources.NotFoundException.class,
                () -> erased.onBindViewHolder(holder, 0));
        assertThrows(
                Resources.NotFoundException.class,
                () -> erased.onBindViewHolder(holder, 0, Collections.emptyList()));
    }

    @SuppressWarnings("unchecked")
    private static RecyclerView.Adapter<RecyclerView.ViewHolder> castToFrameworkAdapter(
            AllAppAdapter value) {
        return (RecyclerView.Adapter<RecyclerView.ViewHolder>) (RecyclerView.Adapter<?>) value;
    }
}
