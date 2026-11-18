package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.text.Layout;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.SectionSpec;

/**
 * Remediation 2026-10-04 R18: the committed regression for the structural and
 * symbolic owning OEM action row/style. The composition no longer carries
 * Voboost-owned numeric geometry: Section.compose resolves the owning row
 * ({@link OemActionStyle}: the host layout's factory action row, anchored on
 * the OEM's own destructive system action) and the owning action style
 * (btn_size_28_bg, taken from the anchor element's own style attribute), and
 * the measured composition is asserted against the resolved capability.
 * Preserved from R12/R13/R7: the row closes the module, follows the header
 * without extra spacing, the description hint renders measurably, and the
 * full localized label stays on one line inside the action at the supported
 * font scales (the owning style's wrap_content width).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UninstallActionRowComposeTest {
    private com.qinggan.QGMskin.manager.loader.QGMSkinManager qgm;
    private android.content.Context previousContext;
    private android.content.res.Resources previousResources;
    private String previousPackage;
    private boolean previousDefault;

    @Before
    public void initializeOemSkinContext() {
        qgm = com.qinggan.QGMskin.manager.loader.QGMSkinManager.getInstance();
        previousContext = qgm.context;
        previousResources = qgm.mResources;
        previousPackage = qgm.skinPackageName;
        previousDefault = qgm.defaultSkin;
        qgm.context = RuntimeEnvironment.getApplication();
        qgm.mResources = null;
        qgm.defaultSkin = true;
    }

    @After
    public void restoreOemSkinContext() {
        qgm.context = previousContext;
        qgm.mResources = previousResources;
        qgm.skinPackageName = previousPackage;
        qgm.defaultSkin = previousDefault;
    }

    @Test
    public void uninstallActionComposesIntoTheOwningOemRowWithFittingLabel() {
        for (float scale : new float[] {1f, 1.3f}) {
            Context base = RuntimeEnvironment.getApplication();
            Configuration configuration = new Configuration(base.getResources().getConfiguration());
            configuration.fontScale = scale;
            Context context = new ContextThemeWrapper(
                    base.createConfigurationContext(configuration),
                    android.R.style.Theme_Material_Light_NoActionBar);
            OemActionStyle.Action action = OemActionStyle.resolve(context);
            for (String language : new String[] {"en", "ru"}) {
                String status = "en".equals(language)
                        ? "Removal started. Cleanup will continue automatically."
                        : "Удаление запущено. Очистка продолжится автоматически.";
                ButtonSpec button = ButtonSpec.of(
                        "uninstall",
                        Lang.of("en", "Uninstall Voboost", "ru", "Удалить Voboost"))
                        .description(Lang.of("en", status, "ru", status));
                LinearLayout section = (LinearLayout) Section.compose(
                        context,
                        language,
                        "settings",
                        SectionSpec.of("uninstall")
                                .title(Lang.of("en", "Uninstall", "ru", "Удаление"))
                                .button(button));
                section.measure(
                        View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST));
                section.layout(0, 0, section.getMeasuredWidth(), section.getMeasuredHeight());

                // Source-owned section inset and Button side-description topology.
                View header = section.getChildAt(0);
                LinearLayout content = (LinearLayout) section.getChildAt(1);
                assertEquals(1, content.getChildCount());
                LinearLayout row = (LinearLayout) content.getChildAt(0);
                android.widget.Button buttonView = (android.widget.Button) row.getChildAt(0);
                TextView hint = (TextView) row.getChildAt(1);
                assertEquals(status, hint.getText().toString());
                assertTrue(hint.getMeasuredHeight() > 0 && hint.getWidth() > 0);
                assertEquals(24f, hint.getTextSize(), 0.01f);
                assertEquals(20, hint.getLeft() - buttonView.getRight());
                assertEquals(40, content.getPaddingTop());
                assertEquals(40, row.getTop());
                assertEquals(2, content.getPaddingBottom());
                assertEquals(40, content.getHeight() - row.getBottom());
                assertTrue(content.getTop() >= header.getBottom());
                assertEquals(LinearLayout.LayoutParams.WRAP_CONTENT, row.getLayoutParams().height);
                assertEquals(2, row.getChildCount());
                assertEquals(LinearLayout.LayoutParams.WRAP_CONTENT, buttonView.getLayoutParams().width);
                assertEquals(LinearLayout.LayoutParams.WRAP_CONTENT, buttonView.getLayoutParams().height);
                assertEquals(70, buttonView.getMinimumHeight());
                assertEquals(Gravity.CENTER_VERTICAL,
                        ((LinearLayout.LayoutParams) buttonView.getLayoutParams()).gravity);
                assertTrue("the button retains the owning row's start margin", buttonView.getLeft() > 0);
                assertTrue(Math.abs(buttonView.getTop() - (row.getHeight() - buttonView.getBottom())) <= 1);
                assertOwningActionStyle(context, action, buttonView);

                Layout layout = buttonView.getLayout();
                int availableHeight =
                        buttonView.getHeight()
                                - buttonView.getCompoundPaddingTop()
                                - buttonView.getCompoundPaddingBottom();
                int textWidth =
                        (int) buttonView.getPaint().measureText(buttonView.getText().toString());
                assertTrue(
                        "the full label must fit the button width at fontScale " + scale,
                        buttonView.getWidth() >= textWidth + buttonView.getCompoundPaddingLeft()
                                + buttonView.getCompoundPaddingRight());
                assertEquals(
                        "the label must stay on one line at fontScale " + scale,
                        1, layout.getLineCount());
                assertTrue(
                        "the single text line must fit the action at fontScale " + scale,
                        layout.getHeight() <= availableHeight);
            }
        }
    }

    /** The action must carry the owning style's typography, not Voboost values. */
    private static void assertOwningActionStyle(Context context, OemActionStyle.Action action,
            android.widget.Button buttonView) {
        TypedArray style = context.obtainStyledAttributes(action.styleId, new int[] {
                android.R.attr.textSize, android.R.attr.textColor});
        float textSize = style.getDimensionPixelSize(0, 0);
        int textColor = style.getColor(1, 0);
        style.recycle();
        assertEquals("the action text size comes from the owning style",
                textSize, buttonView.getTextSize(), 0.01f);
        assertEquals("the action text color comes from the owning style",
                textColor, buttonView.getTextColors().getDefaultColor());
        assertNotNull("the action background comes from the owning style",
                buttonView.getBackground());
    }
}
