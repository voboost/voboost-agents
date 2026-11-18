package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import androidx.fragment.app.Fragment;
import com.qinggan.app.setting.activity.MainActivity;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import ru.voboost.agents.HookEngine;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public class HookSettingInitialSelectionTest {
    @Test
    public void initialSelectionWaitsUntilTheCurrentFragmentTransactionFinishes() throws Exception {
        Fixture fixture = new Fixture();
        SelectingFragment network = new SelectingFragment();
        network.fixture = fixture;
        fixture.activity.getSupportFragmentManager().beginTransaction()
                .add(network, "network").commitNow();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(fixture.applications.isChecked());
        assertEquals("applications", fixture.activity.currentTag());
        assertNotNull(fixture.activity.getSupportFragmentManager().findFragmentByTag("applications"));
        assertTrue("Network content must no longer be selected", network.isHidden());
    }

    public static class SelectingFragment extends Fragment {
        Fixture fixture;
        @Override public void onStart() {
            super.onStart();
            fixture.select();
        }
    }

    @Test
    public void aNewerStockSelectionCancelsTheQueuedInitialDestination() throws Exception {
        Fixture fixture = new Fixture();
        fixture.select();
        fixture.group.check(fixture.stock.getId());
        fixture.activity.changeOrCreateFragment("display");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(fixture.applications.isChecked());
        assertEquals("display", fixture.activity.currentTag());
    }

    private static class Fixture {
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        final RadioGroup group;
        final RadioButton applications = new RadioButton(activity);
        final RadioButton stock;
        final HookSetting hook;
        Fixture() throws Exception {
            Constructor<HookSetting> constructor = HookSetting.class.getDeclaredConstructor(HookEngine.class);
            constructor.setAccessible(true);
            hook = constructor.newInstance((HookEngine) null);
            Field menu = MainActivity.class.getDeclaredField("radioGroup");
            menu.setAccessible(true);
            group = (RadioGroup) menu.get(activity);
            stock = (RadioButton) group.getChildAt(1);
            applications.setId(View.generateViewId());
            group.addView(applications, 0);
            field("activity").set(hook, activity);
            field("running").set(hook, true);
            field("radioGroupField").set(hook, menu);
            field("changeFragmentMethod").set(hook, MainActivity.class.getMethod("changeOrCreateFragment", String.class));
            for (String name : new String[] {"currentMenuItemClick", "lastClickTabId"}) {
                Field member = MainActivity.class.getDeclaredField(name);
                member.setAccessible(true);
                field(name + "Field").set(hook, member);
            }
            ((Map<String, View>) field("buttons").get(hook)).put("applications", applications);
        }
        void select() {
            try {
                Method method = HookSetting.class.getDeclaredMethod("selectInitialApplications");
                method.setAccessible(true);
                method.invoke(hook);
            } catch (Exception failure) { throw new AssertionError(failure); }
        }
    }
    private static Field field(String name) throws Exception {
        Field field = HookSetting.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
