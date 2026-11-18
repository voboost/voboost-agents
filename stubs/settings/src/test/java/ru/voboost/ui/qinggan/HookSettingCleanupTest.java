package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;

/**
 * Regression suite for the {@link HookSetting} shutdown ownership: the public
 * {@code close()} must remove the cloned menu buttons even though it also
 * clears the internal ownership state synchronously. Reconstructed from the
 * 2026-09-22 architecture review reproduction (plans/2026-09-22 evidence):
 * the queued main-thread removal runs after {@code cleanup()} has already
 * nulled {@code activity} and cleared {@code buttons}, so the physical views
 * stay mounted in the OEM menu forever.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public final class HookSettingCleanupTest {

    /** Host object exposing the {@code radioGroup} field probed via reflection. */
    public static class MenuOwner {
        public final LinearLayout radioGroup = new LinearLayout(RuntimeEnvironment.getApplication());
        public int lastClickTabId;
        public int currentMenuItemClick;
    }

    private static final class Fixture {
        final HookSetting hook;
        final MenuOwner owner = new MenuOwner();
        final View owned = new View(owner.radioGroup.getContext());

        Fixture() throws Exception {
            Constructor<HookSetting> constructor =
                    HookSetting.class.getDeclaredConstructor(HookEngine.class);
            constructor.setAccessible(true);
            hook = constructor.newInstance((HookEngine) null);
            owner.radioGroup.addView(owned);
            field("activity").set(hook, owner);
            field("radioGroupField").set(hook, MenuOwner.class.getDeclaredField("radioGroup"));
            @SuppressWarnings("unchecked")
            Map<String, View> buttons = (Map<String, View>) field("buttons").get(hook);
            buttons.put("voboost", owned);
        }
    }

    private static Field field(String name) throws Exception {
        Field field = HookSetting.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test
    public void republishedOwnedSelectionKeepsRadioAndOemStateWithoutStealingStockSelection() throws Exception {
        for (boolean stockSelected : new boolean[] {false, true}) {
            Fixture fixture = new Fixture();
            fixture.owner.radioGroup.removeView(fixture.owned);
            RadioButton owned = new RadioButton(fixture.owner.radioGroup.getContext());
            owned.setId(101);
            owned.setChecked(!stockSelected);
            RadioButton stock = new RadioButton(fixture.owner.radioGroup.getContext());
            stock.setId(202);
            stock.setChecked(stockSelected);
            fixture.owner.radioGroup.addView(owned);
            fixture.owner.radioGroup.addView(stock);
            Map<String, View> buttons = buttons(fixture.hook);
            buttons.put("voboost", owned);
            fixture.owner.lastClickTabId = stockSelected ? 202 : 101;
            fixture.owner.currentMenuItemClick = fixture.owner.lastClickTabId;
            field("currentTab").set(fixture.hook, "voboost");
            field("lastClickTabIdField").set(fixture.hook, MenuOwner.class.getField("lastClickTabId"));
            field("currentMenuItemClickField").set(fixture.hook, MenuOwner.class.getField("currentMenuItemClick"));
            Method capture = HookSetting.class.getDeclaredMethod("selectedTabForReconcile");
            capture.setAccessible(true);
            String selected = (String) capture.invoke(fixture.hook);
            RadioButton replacement = new RadioButton(fixture.owner.radioGroup.getContext());
            replacement.setId(303);
            fixture.owner.radioGroup.removeView(owned);
            fixture.owner.radioGroup.addView(replacement);
            buttons.put("voboost", replacement);
            Method restore = HookSetting.class.getDeclaredMethod("restorePublishedSelection", String.class);
            restore.setAccessible(true);
            restore.invoke(fixture.hook, selected);
            assertEquals(!stockSelected, replacement.isChecked());
            assertEquals(stockSelected ? 202 : 303, fixture.owner.lastClickTabId);
            assertEquals(fixture.owner.lastClickTabId, fixture.owner.currentMenuItemClick);
            fixture.hook.close();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(null, replacement.getParent());
            assertEquals(1, fixture.owner.radioGroup.getChildCount());
            assertSame(stock, fixture.owner.radioGroup.getChildAt(0));
            restore.invoke(fixture.hook, selected);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("A closed owner cannot remount its old selection", 1,
                    fixture.owner.radioGroup.getChildCount());
            assertSame(stock, fixture.owner.radioGroup.getChildAt(0));
            assertTrue(buttons.isEmpty());
        }
    }

    @Test
    public void controlRemovalWorksWithBoundMenuAndButton() throws Exception {
        Fixture fixture = new Fixture();
        Method remove = HookSetting.class.getDeclaredMethod("removeButtonsQuietly");
        remove.setAccessible(true);
        remove.invoke(fixture.hook);
        assertEquals(0, fixture.owner.radioGroup.getChildCount());
    }

    @Test
    public void closeDropsButtonOwnershipBeforeQueuedRemoval() throws Exception {
        Fixture fixture = new Fixture();
        fixture.hook.close();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(
                "Owned menu button must be removed after close",
                0,
                fixture.owner.radioGroup.getChildCount());
    }

    @Test
    public void closeRestoresExactStockMarginAfterQueuedRemoval() throws Exception {
        Fixture fixture = new Fixture();
        View stock = new View(fixture.owner.radioGroup.getContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(100, 100);
        params.topMargin = 7;
        fixture.owner.radioGroup.addView(stock, params);
        adjust(fixture.hook, stock, 31);
        fixture.hook.close();
        assertEquals(31, params.topMargin);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(7, params.topMargin);
        assertSame(params, stock.getLayoutParams());
    }

    private static void adjust(HookSetting hook, View stock, int margin) throws Exception {
        Method method = HookSetting.class.getDeclaredMethod("adjustFirstStockMargin", View.class, int.class);
        method.setAccessible(true);
        method.invoke(hook, stock, margin);
    }

    @Test public void queuedCleanupPreservesSuccessorMarginAndExternalLayoutEdits() throws Exception {
        for (boolean external : new boolean[] {false, true}) {
            Fixture stale = new Fixture();
            View stock = new View(stale.owner.radioGroup.getContext());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(100, 100);
            params.topMargin = 7;
            stale.owner.radioGroup.addView(stock, params);
            adjust(stale.hook, stock, 31);
            stale.hook.close();
            Fixture replacement = new Fixture();
            if (external) params.topMargin = 53;
            else adjust(replacement.hook, stock, 43);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(external ? 53 : 43, params.topMargin);
            if (!external) {
                field("activity").set(replacement.hook, stale.owner);
                replacement.hook.close();
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals(7, params.topMargin);
            }
        }
    }

    @Test
    public void closeRemovesOwnedButtonAndPreservesStockSibling() throws Exception {
        Fixture fixture = new Fixture();
        View stock = new View(fixture.owner.radioGroup.getContext());
        fixture.owner.radioGroup.addView(stock);
        fixture.hook.close();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame(fixture.owner.radioGroup, stock.getParent());
        assertEquals(
                "Only stock sibling should remain",
                1,
                fixture.owner.radioGroup.getChildCount());
    }

    @Test
    public void repeatedCloseAfterConfirmedRemovalIsHarmless() throws Exception {
        Fixture fixture = new Fixture();
        Method remove = HookSetting.class.getDeclaredMethod("removeButtonsQuietly");
        remove.setAccessible(true);
        remove.invoke(fixture.hook);
        fixture.hook.close();
        fixture.hook.close();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, fixture.owner.radioGroup.getChildCount());
    }

    /**
     * Card 02 action 3: close is bound to the identity of one publication.
     * A stale close that runs after a replacement publication mounted its
     * own buttons must remove exactly the stale one's buttons and keep the
     * replacement's (the snapshot + ownership check prevents a stale close
     * from unmounting the successor's surface).
     */
    @Test
    public void staleCloseKeepsReplacementPublicationButtonsMounted() throws Exception {
        Fixture stale = new Fixture();
        View stock = new View(stale.owner.radioGroup.getContext());
        stale.owner.radioGroup.addView(stock);
        // The stale hook closes (queues the removal) before the replacement.
        stale.hook.close();
        // The replacement publication mounts its own button into the same
        // live menu while the stale removal is still queued.
        HookSetting replacementHook = new Fixture().hook;
        View replacementButton = new View(stale.owner.radioGroup.getContext());
        stale.owner.radioGroup.addView(replacementButton);
        Map<String, View> replacementButtons = new java.util.HashMap<>();
        replacementButtons.put("voboost", replacementButton);
        Map<String, View> replacementOwned = buttons(replacementHook);
        replacementOwned.clear();
        replacementOwned.putAll(replacementButtons);
        // The stale queued removal now runs.
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(
                "Replacement button must survive the stale close",
                stale.owner.radioGroup.indexOfChild(replacementButton) >= 0);
        assertTrue(
                "Stock sibling must survive the stale close",
                stale.owner.radioGroup.indexOfChild(stock) >= 0);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, View> buttons(HookSetting hook) throws Exception {
        return (Map<String, View>) field("buttons").get(hook);
    }

    @Test
    public void failedUnhookRetainsCleanupAuthority() throws Exception {
        Fixture fixture = new Fixture();
        HookHandle handle =
                new HookHandle() {
                    @Override
                    public boolean installed() {
                        return true;
                    }

                    @Override
                    public void unhook() {
                        throw new IllegalStateException("injected-unhook-failure");
                    }
                };
        field("createFragmentHook").set(fixture.hook, handle);
        fixture.hook.close();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(
                "Still-installed hook must remain owned for retry",
                !handle.installed() || field("createFragmentHook").get(fixture.hook) == handle);
    }

    /** Host exposing both the radioGroup field and the OEM tab-state ints. */
    public static final class IntHolder extends MenuOwner {
        public int lastClickTabId;
        public int currentMenuItemClick;
    }

    /**
     * Card 03 D4 gate: withdrawing the selected tab must hand the selection
     * back to a live stock button and synchronize the OEM tab-state fields,
     * so the stock onWindowFocusChanged restore (findViewById(lastClickTabId)
     * .setChecked) never dereferences our removed button id.
     */
    @Test
    public void withdrawnSelectedTabRestoresStockSelectionBeforeFocusRegain()
            throws Exception {
        Fixture fixture = new Fixture();
        IntHolder holder = new IntHolder();
        android.widget.RadioButton stock =
                new android.widget.RadioButton(holder.radioGroup.getContext());
        holder.radioGroup.addView(stock, 0);
        android.view.View owned =
                new android.view.View(holder.radioGroup.getContext());
        holder.radioGroup.addView(owned, 1);
        owned.setId(0x7f010001);
        stock.setId(0x7f010002);
        holder.lastClickTabId = owned.getId();
        holder.currentMenuItemClick = owned.getId();
        // Bind the hook to the holder: menuGroup reads radioGroupField and
        // the OEM tab-state writes go to the holder's int fields.
        field("radioGroupField").set(fixture.hook, MenuOwner.class.getDeclaredField("radioGroup"));
        field("lastClickTabIdField")
                .set(fixture.hook, IntHolder.class.getDeclaredField("lastClickTabId"));
        field("currentMenuItemClickField")
                .set(fixture.hook, IntHolder.class.getDeclaredField("currentMenuItemClick"));
        field("activity").set(fixture.hook, holder);
        Method withdraw = HookSetting.class.getDeclaredMethod("restoreStockSelection");
        withdraw.setAccessible(true);
        withdraw.invoke(fixture.hook);
        assertEquals(
                "Selection must move to the live stock button id",
                stock.getId(),
                holder.lastClickTabId);
        assertEquals(
                "The click guard must move with the selection",
                stock.getId(),
                holder.currentMenuItemClick);
        assertTrue("Stock button must be checked", stock.isChecked());
    }
}
