package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.SectionSpec;

@RunWith(RobolectricTestRunner.class)
public class SectionSpacingTest {
    @Test
    public void changedActionGroupDispatchesNewSecondAction() {
        SectionSpec before = SectionSpec.of("apps")
                .button(ru.voboost.ui.ButtonSpec.of("stop", Lang.of("en", "Stop")))
                .button(ru.voboost.ui.ButtonSpec.of("old", Lang.of("en", "Old")));
        LinearLayout root = (LinearLayout) Composer.compose(RuntimeEnvironment.getApplication(), "en", "action-test",
                ru.voboost.ui.Panel.of().section(before), "settings");
        SectionSpec after = SectionSpec.of("apps")
                .button(ru.voboost.ui.ButtonSpec.of("stop", Lang.of("en", "Stop")))
                .button(ru.voboost.ui.ButtonSpec.of("new", Lang.of("en", "New")));
        final java.util.List<String> events = new java.util.ArrayList<>();
        ru.voboost.ui.Registration old = ru.voboost.ui.Events.get().on("action-test", "old", value -> events.add("old"));
        ru.voboost.ui.Registration updated = ru.voboost.ui.Events.get().on("action-test", "new", value -> events.add("new"));
        try {
            assertTrue(Composer.refresh(root, "en", "action-test", ru.voboost.ui.Panel.of().section(after)));
            ViewGroup content = (ViewGroup) ((ViewGroup) root.getChildAt(0)).getChildAt(0);
            ((ViewGroup) content.getChildAt(0)).getChildAt(1).performClick();
            assertEquals(java.util.Collections.singletonList("new"), events);
        } finally { old.close(); updated.close(); }
    }

    @Test
    public void sectionHeaderOffCollapsesContentAndKeepsNativeTransition() {
        SectionSpec enabled = SectionSpec.of("apps").title(Lang.of("en", "Applications"))
                .headerCheckbox(CheckboxSpec.of("all", Lang.of("en", "All")).checked(true))
                .checkbox(CheckboxSpec.of("app", Lang.of("en", "App")));
        LinearLayout module = (LinearLayout) Section.compose(RuntimeEnvironment.getApplication(), "en", "launcher", enabled);
        View content = module.getChildAt(1);
        assertEquals(View.VISIBLE, content.getVisibility());
        assertNotNull(module.getLayoutTransition());
        SectionSpec disabled = SectionSpec.of("apps").title(Lang.of("en", "Applications"))
                .headerCheckbox(CheckboxSpec.of("all", Lang.of("en", "All")).checked(false))
                .checkbox(CheckboxSpec.of("app", Lang.of("en", "App")));
        Section.refresh(module, "en", "launcher", disabled);
        assertSame(content, module.getChildAt(1));
        assertEquals(View.GONE, content.getVisibility());
    }

    @Test
    public void pendingRefreshKeepsTheExistingHeaderSelectionWithoutWritingItAgain() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        LinearLayout module = (LinearLayout) Section.compose(context, "en", "settings",
                checkboxSection(false, true));
        TrackingHeader header = new TrackingHeader(context);
        module.removeViewAt(0);
        module.addView(header, 0);
        header.setHasSwitcher(true);
        header.setSwitcherCheck(true);
        header.checkedWrites = 0;

        Section.refresh(module, "en", "settings", checkboxSection(true, false));
        assertTrue(header.isChecked());
        assertFalse(header.isEnabled());
        Section.refresh(module, "en", "settings", checkboxSection(true, true));
        assertTrue(header.isEnabled());
        assertEquals(0, header.checkedWrites);

        Section.refresh(module, "en", "settings", checkboxSection(false, true));
        assertFalse(header.isChecked());
        assertEquals(1, header.checkedWrites);
    }

    @Test
    public void userClickAndItsReceiptsKeepTheNativeHeaderAndDoNotRestartItsMotion() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        String owner = "section-test";
        SectionSpec closed = checkboxSection(false, true);
        LinearLayout root = (LinearLayout) Composer.compose(context, "en", owner,
                ru.voboost.ui.Panel.of().section(closed));
        LinearLayout module = (LinearLayout) root.getChildAt(0);
        TrackingHeader header = new TrackingHeader(context);
        module.removeViewAt(0);
        module.addView(header, 0);
        header.setHasSwitcher(true);
        final int[] calls = new int[3];
        SectionMotion[] motion = new SectionMotion[1];
        motion[0] = new SectionMotion(new SectionMotion.Animation() {
            @Override
            public boolean cancel(boolean visible) {
                calls[0]++;
                motion[0].update(true);
                return true;
            }
            @Override
            public boolean show(boolean visible) {
                assertTrue(visible);
                calls[1]++;
                return true;
            }
        }, new SectionMotion.Fallback() {
            @Override public void activate(boolean visible) { fail("unexpected fallback"); }
            @Override public void show(boolean visible) { fail("unexpected fallback"); }
            @Override public void cancel(boolean visible) { fail("unexpected fallback"); }
        }, false);
        module.setTag(motion[0]);
        Section.refresh(module, "en", owner, closed);

        ru.voboost.ui.Registration listener = ru.voboost.ui.Events.get().on(owner, "group", value -> {
            assertEquals("true", value);
            calls[2]++;
        });
        try {
            header.userCheck(true);
            assertTrue(Composer.refresh(root, "en", owner, ru.voboost.ui.Panel.of()
                    .section(checkboxSection(true, false))));
            // A stale owner snapshot is projected with the pending local selection.
            assertTrue(Composer.refresh(root, "en", owner, ru.voboost.ui.Panel.of()
                    .section(checkboxSection(true, false))));
            assertTrue(Composer.refresh(root, "en", owner, ru.voboost.ui.Panel.of()
                    .section(checkboxSection(true, true))));
        } finally {
            listener.close();
        }
        assertSame(module, root.getChildAt(0));
        assertSame(header, module.getChildAt(0));
        assertTrue(header.isChecked());
        assertTrue(header.isEnabled());
        assertEquals(0, header.checkedWrites);
        assertEquals(0, header.titleWrites);
        assertEquals(0, header.themeWrites);
        assertArrayEquals(new int[] {1, 1, 1}, calls);
    }

    private static SectionSpec checkboxSection(boolean checked, boolean enabled) {
        return SectionSpec.of("vehicle").title(Lang.of("en", "Vehicle"))
                .headerCheckbox(CheckboxSpec.of("group", Lang.of("en", "Vehicle"))
                        .checked(checked).enabled(enabled))
                .checkbox(CheckboxSpec.of("member", Lang.of("en", "Member")));
    }

    private static final class TrackingHeader extends com.qinggan.setting.netlib.widget.TitleSwitcherView {
        int checkedWrites;
        int titleWrites;
        int themeWrites;
        private OnCheckedChangeListener callback;

        TrackingHeader(android.content.Context context) {
            super(context);
        }

        @Override
        public void setSwitcherCheck(boolean checked) {
            checkedWrites++;
            super.setSwitcherCheck(checked);
        }

        @Override
        public void setTitleTv(String title) {
            titleWrites++;
            super.setTitleTv(title);
        }

        @Override
        public void updateTheme() {
            themeWrites++;
            super.updateTheme();
        }

        @Override
        public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
            callback = listener;
            super.setOnCheckedChangeListener(listener);
        }

        void userCheck(boolean checked) {
            super.setSwitcherCheck(checked);
            callback.onCheckedChanged(this, null, checked);
        }
    }

    @Test
    public void applicationExpansionKeepsExistingModuleInsteadOfReplacingPage() {
        SectionSpec collapsed = SectionSpec.of("apps").title(Lang.of("en", "Applications"))
                .checkbox(CheckboxSpec.of("app", Lang.of("en", "App")));
        LinearLayout root = (LinearLayout) Composer.compose(RuntimeEnvironment.getApplication(), "en", "launcher",
                ru.voboost.ui.Panel.of().section(collapsed), "settings");
        View module = root.getChildAt(0);
        View checkbox = ((ViewGroup) ((ViewGroup) module).getChildAt(1)).getChildAt(0);
        SectionSpec expanded = SectionSpec.of("apps").title(Lang.of("en", "Applications"))
                .checkbox(CheckboxSpec.of("app", Lang.of("en", "App")))
                .radio(ru.voboost.ui.RadioSpec.of("scale").option("160", Lang.of("en", "Default")));
        assertTrue(Composer.refresh(root, "en", "launcher", ru.voboost.ui.Panel.of().section(expanded)));
        assertSame(module, root.getChildAt(0));
        assertSame(checkbox, ((ViewGroup) ((ViewGroup) module).getChildAt(1)).getChildAt(0));
        assertEquals(2, ((ViewGroup) ((ViewGroup) module).getChildAt(1)).getChildCount());
    }

    @Test
    public void consecutiveActionsShareRowWithHintAfterBothButtons() {
        SectionSpec spec = SectionSpec.of("apps")
                .button(ru.voboost.ui.ButtonSpec.of("stop", Lang.of("en", "Stop")))
                .button(ru.voboost.ui.ButtonSpec.of("remove", Lang.of("en", "Uninstall"))
                        .description(Lang.of("en", "Stop or uninstall")));
        LinearLayout module = (LinearLayout) Section.compose(RuntimeEnvironment.getApplication(), "en", "launcher", spec);
        ViewGroup content = (ViewGroup) module.getChildAt(0);
        assertEquals(1, content.getChildCount());
        LinearLayout row = (LinearLayout) content.getChildAt(0);
        assertEquals(LinearLayout.HORIZONTAL, row.getOrientation());
        assertEquals(3, row.getChildCount());
        assertEquals("Stop", ((android.widget.TextView) row.getChildAt(0)).getText().toString());
        assertEquals("Uninstall", ((android.widget.TextView) row.getChildAt(1)).getText().toString());
        assertEquals(ComponentSpacing.RADIO_TITLE_START,
                ((ViewGroup.MarginLayoutParams) row.getChildAt(2).getLayoutParams()).getMarginEnd());
    }

    @Test
    public void sectionAppliesSharedTopAndDescriptionDependentCheckboxMargins() {
        SectionSpec spec = SectionSpec.of("interface").title(Lang.of("en", "Interface"))
                .checkbox(CheckboxSpec.of("one", Lang.of("en", "One")).description(Lang.of("en", "Description")))
                .checkbox(CheckboxSpec.of("two", Lang.of("en", "Two")));
        LinearLayout module = (LinearLayout) Section.compose(RuntimeEnvironment.getApplication(), "en", "settings", spec);
        ViewGroup content = (ViewGroup) module.getChildAt(1);
        assertEquals(ComponentSpacing.SECTION_TOP, content.getPaddingTop());
        assertEquals(ComponentSpacing.SECTION_BOTTOM, content.getPaddingBottom());
        assertEquals(2, content.getChildCount());
        ViewGroup.MarginLayoutParams first = (ViewGroup.MarginLayoutParams) content.getChildAt(0).getLayoutParams();
        ViewGroup.MarginLayoutParams second = (ViewGroup.MarginLayoutParams) content.getChildAt(1).getLayoutParams();
        assertEquals(ComponentSpacing.CHECKBOX_TOP, first.topMargin);
        assertEquals(ComponentSpacing.checkboxBottom(true), first.bottomMargin);
        assertEquals(ComponentSpacing.CHECKBOX_TOP, second.topMargin);
        assertEquals(ComponentSpacing.checkboxBottom(false), second.bottomMargin);
    }
    @Test
    public void realLayoutHasOneSectionTopAndNoDuplicatedCheckboxInsets() {
        SectionSpec spec = SectionSpec.of("interface").title(Lang.of("en", "Interface"))
                .checkbox(CheckboxSpec.of("one", Lang.of("en", "One")).description(Lang.of("en", "Description")))
                .checkbox(CheckboxSpec.of("two", Lang.of("en", "Two")));
        LinearLayout module = (LinearLayout) Section.compose(RuntimeEnvironment.getApplication(), "en", "settings", spec);
        layout(module);
        ViewGroup content = (ViewGroup) module.getChildAt(1);
        com.qinggan.app.setting.widget.rc4.ItemSwitcherView first =
                (com.qinggan.app.setting.widget.rc4.ItemSwitcherView) content.getChildAt(0);
        View toggle = first.findViewById(com.qinggan.app.setting.R.id.hint_switch_button);
        assertEquals(ComponentSpacing.SECTION_HEADER + ComponentSpacing.SECTION_TOP + ComponentSpacing.CHECKBOX_TOP,
                topIn(toggle, module));
        assertEquals(ComponentSpacing.CHECKBOX_HEIGHT, toggle.getHeight());
        View description = first.findViewById(com.qinggan.app.setting.R.id.hint_content_bottom);
        assertEquals(ComponentSpacing.CHECKBOX_DESCRIPTION_GAP, description.getTop() - toggle.getBottom());
        assertEquals(ComponentSpacing.checkboxBottom(true) + ComponentSpacing.CHECKBOX_TOP,
                content.getChildAt(1).getTop() - first.getBottom());
        assertEquals(ComponentSpacing.checkboxBottom(false) + ComponentSpacing.SECTION_BOTTOM,
                content.getHeight() - content.getChildAt(1).getBottom());
    }

    @Test
    public void consecutiveRadiosKeepTitlesAndDescriptionDefaultsWithoutRepeatedSectionTop() {
        ru.voboost.ui.RadioSpec first = ru.voboost.ui.RadioSpec.of("language")
                .title(Lang.of("en", "Language")).description(Lang.of("en", "Description"))
                .option("en", Lang.of("en", "English")).option("ru", Lang.of("en", "Russian"));
        ru.voboost.ui.RadioSpec second = ru.voboost.ui.RadioSpec.of("startup")
                .title(Lang.of("en", "Startup"))
                .option("none", Lang.of("en", "None")).option("hidden", Lang.of("en", "Hidden"));
        LinearLayout module = (LinearLayout) Section.compose(RuntimeEnvironment.getApplication(), "en", "settings",
                SectionSpec.of("language").title(Lang.of("en", "Version")).radio(first).radio(second));
        layout(module);
        ViewGroup content = (ViewGroup) module.getChildAt(1);
        LinearLayout firstRow = (LinearLayout) content.getChildAt(0);
        LinearLayout secondRow = (LinearLayout) content.getChildAt(1);
        assertEquals("Language", ((android.widget.TextView) firstRow.getChildAt(0)).getText().toString());
        assertEquals("Startup", ((android.widget.TextView) secondRow.getChildAt(0)).getText().toString());
        assertEquals(ComponentSpacing.RADIO_TITLE_START, firstRow.getChildAt(0).getLeft());
        assertEquals(ComponentSpacing.RADIO_TITLE_START, secondRow.getChildAt(0).getLeft());
        assertEquals(ComponentSpacing.SECTION_TOP, firstRow.getTop());
        assertEquals(ComponentSpacing.RADIO_TITLE_GAP,
                firstRow.getChildAt(1).getTop() - firstRow.getChildAt(0).getBottom());
        assertEquals(ComponentSpacing.RADIO_DESCRIPTION_TOP,
                firstRow.getChildAt(2).getTop() - firstRow.getChildAt(1).getBottom());
        assertEquals(ComponentSpacing.RADIO_DESCRIPTION_BOTTOM,
                firstRow.getHeight() - firstRow.getChildAt(2).getBottom());
        assertEquals(0, secondRow.getTop() - firstRow.getBottom());
        assertEquals(ComponentSpacing.RADIO_DESCRIPTION_BOTTOM,
                secondRow.getTop() - (firstRow.getTop() + firstRow.getChildAt(2).getBottom()));
        assertEquals(ComponentSpacing.RADIO_BOTTOM,
                ((ViewGroup.MarginLayoutParams) secondRow.getLayoutParams()).bottomMargin);
    }

    @Test
    public void radioWithDescriptionBesideKeepsStandardSpaceBelowTheRow() {
        ru.voboost.ui.RadioSpec radio = ru.voboost.ui.RadioSpec.of("startup")
                .descriptionBeside(Lang.of("en", "Starts with the car"))
                .option("interface", Lang.of("en", "Normal start"));
        LinearLayout module = (LinearLayout) Section.compose(RuntimeEnvironment.getApplication(),
                "en", "settings", SectionSpec.of("startup").title(Lang.of("en", "Version")).radio(radio));
        layout(module);
        ViewGroup content = (ViewGroup) module.getChildAt(1);
        View row = content.getChildAt(0);
        assertEquals(ComponentSpacing.SECTION_TOP, row.getTop());
        assertEquals(ComponentSpacing.RADIO_BOTTOM + ComponentSpacing.SECTION_BOTTOM,
                content.getHeight() - row.getBottom());
    }

    @Test
    public void unchangedRadioRefreshDoesNotRequestAnotherLayout() {
        ru.voboost.ui.RadioSpec radio =
                ru.voboost.ui.RadioSpec.of("startup")
                        .descriptionBeside(Lang.of("en", "Starts with the car"))
                        .option("interface", Lang.of("en", "Normal start"));
        View row = Radio.compose(RuntimeEnvironment.getApplication(), "en", "settings", radio);
        layout(row);
        assertFalse(row.isLayoutRequested());
        Radio.refresh(row, "en", radio);
        assertFalse(row.isLayoutRequested());
    }

    @Test
    public void actionStatusAndSectionBottomRemainWhilePanelGapsAreNotDoubled() {
        ru.voboost.ui.SectionSpec action = SectionSpec.of("uninstall").title(Lang.of("en", "Uninstall"))
                .button(ru.voboost.ui.ButtonSpec.of("uninstall", Lang.of("en", "Uninstall"))
                        .description(Lang.of("en", "Ready")));
        ru.voboost.ui.Panel panel = ru.voboost.ui.Panel.of()
                .section(SectionSpec.of("first").title(Lang.of("en", "First")))
                .section(action);
        LinearLayout root = (LinearLayout) Composer.compose(RuntimeEnvironment.getApplication(), "en", "settings", panel);
        layout(root);
        assertEquals(4, root.getChildCount());
        View first = root.getChildAt(0);
        LinearLayout last = (LinearLayout) root.getChildAt(2);
        assertEquals(ComponentSpacing.SECTION_GAP, last.getTop() - first.getBottom());
        assertEquals(ComponentSpacing.PANEL_BOTTOM, root.getHeight() - last.getBottom());
        ViewGroup content = (ViewGroup) last.getChildAt(1);
        assertEquals(1, content.getChildCount());
        LinearLayout buttonRow = (LinearLayout) content.getChildAt(0);
        android.widget.TextView status = (android.widget.TextView) buttonRow.getChildAt(1);
        assertEquals("Ready", status.getText().toString());
        assertEquals(ComponentSpacing.SECTION_TOP + ComponentSpacing.BUTTON_TOP, buttonRow.getTop());
        assertEquals(ComponentSpacing.BUTTON_DESCRIPTION_GAP,
                status.getLeft() - buttonRow.getChildAt(0).getRight());
        assertEquals((float) ComponentSpacing.BUTTON_DESCRIPTION_TEXT, status.getTextSize(), 0.01f);
        assertEquals(ComponentSpacing.BUTTON_HEIGHT, buttonRow.getChildAt(0).getHeight());
        assertEquals(ComponentSpacing.BUTTON_BOTTOM + ComponentSpacing.SECTION_BOTTOM,
                content.getHeight() - buttonRow.getBottom());
    }

    @Test
    public void missingCheckboxCapabilityFailsBeforeMutatingTheOwnedWidget() throws Exception {
        android.content.Context context = RuntimeEnvironment.getApplication();
        com.qinggan.app.setting.widget.rc4.ItemSwitcherView row =
                new com.qinggan.app.setting.widget.rc4.ItemSwitcherView(context);
        View toggle = row.findViewById(com.qinggan.app.setting.R.id.hint_switch_button);
        View description = row.findViewById(com.qinggan.app.setting.R.id.hint_content_bottom);
        ViewGroup inner = (ViewGroup) toggle.getParent();
        int oldPadding = inner.getPaddingBottom();
        ViewGroup.MarginLayoutParams old = (ViewGroup.MarginLayoutParams) toggle.getLayoutParams();
        int oldTop = old.topMargin;
        int oldHeight = old.height;
        inner.removeView(description);
        java.lang.reflect.Method normalize = Checkbox.class.getDeclaredMethod("normalizeOwnedSpacing",
                android.content.Context.class, com.qinggan.app.setting.widget.rc4.ItemSwitcherView.class);
        normalize.setAccessible(true);
        try {
            normalize.invoke(null, context, row);
            fail("missing symbolic description capability must reject composition");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            assertTrue(expected.getCause() instanceof IllegalStateException);
        }
        assertEquals(oldPadding, inner.getPaddingBottom());
        assertEquals(oldTop, ((ViewGroup.MarginLayoutParams) toggle.getLayoutParams()).topMargin);
        assertEquals(oldHeight, toggle.getLayoutParams().height);
    }

    private static void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1364, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(10000, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    private static int topIn(View view, View ancestor) {
        int top = 0;
        for (View current = view; current != ancestor; current = (View) current.getParent()) top += current.getTop();
        return top;
    }

}
