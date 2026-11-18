package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;

import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import ru.voboost.agents.HookEngine;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public final class SettingsInitialApplicationsTest {
    public static final class Owner extends Activity {
        public RadioGroup radioGroup;
        public int lastClickTabId = android.R.id.button1;
        public int currentMenuItemClick;
        public String openedTag;

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            radioGroup = new RadioGroup(this);
            setContentView(radioGroup);
        }

        public void changeOrCreateFragment(String tag) { openedTag = tag; }
    }

    private static final class Host {
        final Owner owner = Robolectric.buildActivity(Owner.class).setup().get();
        final RadioButton network = new RadioButton(owner);
        final RadioButton applications = new RadioButton(owner);
        final HookSetting hook;

        Host(boolean contributed) throws Exception {
            network.setId(android.R.id.button1);
            applications.setId(android.R.id.button2);
            owner.radioGroup.addView(network);
            Constructor<HookSetting> constructor = HookSetting.class.getDeclaredConstructor(HookEngine.class);
            constructor.setAccessible(true);
            hook = constructor.newInstance((Object) null);
            set(hook, "activity", owner);
            set(hook, "running", true);
            set(hook, "radioGroupField", Owner.class.getField("radioGroup"));
            set(hook, "lastClickTabIdField", Owner.class.getField("lastClickTabId"));
            set(hook, "currentMenuItemClickField", Owner.class.getField("currentMenuItemClick"));
            set(hook, "changeFragmentMethod", Owner.class.getMethod("changeOrCreateFragment", String.class));
            if (contributed) {
                owner.radioGroup.addView(applications, 0);
                Field field = HookSetting.class.getDeclaredField("buttons");
                field.setAccessible(true);
                @SuppressWarnings("unchecked") Map<String, View> buttons = (Map<String, View>) field.get(hook);
                buttons.put("applications", applications);
            }
        }

        void selectInitial() throws Exception {
            Method method = HookSetting.class.getDeclaredMethod("selectInitialApplications");
            method.setAccessible(true);
            method.invoke(hook);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test public void untouchedMenuOpensApplicationsAndSynchronizesNativeRestore() throws Exception {
        Host host = new Host(true);
        host.selectInitial();
        assertEquals("applications", host.owner.openedTag);
        assertTrue(host.applications.isChecked());
        assertEquals(host.applications.getId(), host.owner.lastClickTabId);
        assertEquals(host.applications.getId(), host.owner.currentMenuItemClick);
    }

    @Test public void missingContributionLeavesNativeDefaultUntouched() throws Exception {
        Host host = new Host(false);
        host.selectInitial();
        assertNull(host.owner.openedTag);
        assertEquals(host.network.getId(), host.owner.lastClickTabId);
        assertEquals(View.NO_ID, host.owner.radioGroup.getCheckedRadioButtonId());
    }

    @Test public void retainedOemMinusOneInitialMarkerAlsoOpensApplications() throws Exception {
        Host host = new Host(true);
        host.owner.currentMenuItemClick = -1;
        host.selectInitial();
        assertEquals("applications", host.owner.openedTag);
        assertTrue(host.applications.isChecked());
    }

    @Test public void checkedNativeDestinationWinsOverInitialApplications() throws Exception {
        Host host = new Host(true);
        host.owner.radioGroup.check(host.network.getId());
        host.selectInitial();
        assertNull(host.owner.openedTag);
        assertTrue(host.network.isChecked());
    }

    @Test public void priorNativeSelectionWinsEvenBeforeRadioRestore() throws Exception {
        Host host = new Host(true);
        host.owner.currentMenuItemClick = host.network.getId();
        host.selectInitial();
        assertNull(host.owner.openedTag);
        assertEquals(host.network.getId(), host.owner.lastClickTabId);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
