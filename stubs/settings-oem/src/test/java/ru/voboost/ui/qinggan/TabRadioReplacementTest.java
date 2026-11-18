package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.widget.RadioButton;
import android.widget.RadioGroup;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import ru.voboost.agents.HookEngine;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public final class TabRadioReplacementTest {
    public static final class Owner {
        public int lastClick;
        public int currentClick;
    }

    @Test
    public void replacedRadioRetainsSelectionWhenGroupCachesTheSameId() throws Exception {
        RadioGroup group = new RadioGroup(RuntimeEnvironment.getApplication());
        RadioButton original = new RadioButton(RuntimeEnvironment.getApplication());
        original.setId(android.R.id.button1);
        group.addView(original);
        group.check(original.getId());
        group.removeView(original);
        assertEquals(original.getId(), group.getCheckedRadioButtonId());
        RadioButton replacement = new RadioButton(RuntimeEnvironment.getApplication());
        replacement.setId(original.getId());
        group.addView(replacement);

        Constructor<HookSetting> constructor = HookSetting.class.getDeclaredConstructor(HookEngine.class);
        constructor.setAccessible(true);
        HookSetting hook = constructor.newInstance((Object) null);
        Owner owner = new Owner();
        set(hook, "activity", owner);
        set(hook, "currentTab", "voboost");
        set(hook, "lastClickTabIdField", Owner.class.getField("lastClick"));
        set(hook, "currentMenuItemClickField", Owner.class.getField("currentClick"));
        Field buttons = HookSetting.class.getDeclaredField("buttons");
        buttons.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, android.view.View> views = (Map<String, android.view.View>) buttons.get(hook);
        views.put("voboost", replacement);
        Method restore = HookSetting.class.getDeclaredMethod("restorePublishedSelection", String.class);
        restore.setAccessible(true);
        restore.invoke(hook, "voboost");
        assertTrue("replacement must remain visibly checked", replacement.isChecked());
        assertEquals(replacement.getId(), group.getCheckedRadioButtonId());
        assertEquals(replacement.getId(), owner.lastClick);
        assertEquals(replacement.getId(), owner.currentClick);
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
