package com.qinggan.app.setting.module.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.qinggan.app.setting.R;
import com.qinggan.app.setting.widget.rc4.ItemTextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Method;

@RunWith(RobolectricTestRunner.class)
public class TboxSystemFragmentContractTest {
    @Test
    public void exactP04LifecycleDescriptorsAndL3AnchorArePresent() throws Exception {
        assertSame(
                View.class,
                SystemFragment.class
                        .getDeclaredMethod(
                                "onCreateView",
                                LayoutInflater.class,
                                ViewGroup.class,
                                Bundle.class)
                        .getReturnType());
        for (String name : new String[] {"onLocaleChanged", "updateTheme", "onDestroyView"}) {
            Method method = SystemFragment.class.getDeclaredMethod(name);
            assertSame(Void.TYPE, method.getReturnType());
        }

        SystemFragment fragment = new SystemFragment();
        LinearLayout container = new LinearLayout(RuntimeEnvironment.getApplication());
        LinearLayout row = (LinearLayout) fragment.onCreateView(null, container, null);
        assertEquals(LinearLayout.HORIZONTAL, row.getOrientation());
        assertEquals(150, row.getLayoutParams().height);
        assertEquals(3, row.getChildCount());
        assertEquals(R.id.kv_tbox_vin_code, row.getChildAt(0).getId());
        assertEquals(R.id.kv_tbox_mcu_res_version, row.getChildAt(1).getId());
        assertEquals(View.GONE, row.getChildAt(1).getVisibility());
        View anchor = row.getChildAt(2);
        assertEquals(R.id.kv_ai_driver, anchor.getId());
        assertEquals(View.INVISIBLE, anchor.getVisibility());
        assertTrue(anchor instanceof ItemTextView);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) anchor.getLayoutParams();
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, params.width);
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, params.height);
        assertEquals(1f, params.weight, 0f);
    }
}
