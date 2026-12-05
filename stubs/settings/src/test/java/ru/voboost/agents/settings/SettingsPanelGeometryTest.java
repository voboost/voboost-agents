package ru.voboost.agents.settings;

import static org.junit.Assert.*;
import android.content.Context;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.pateo.material.widgets.QGRadioGroup;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.GeneratedAgentCatalog;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.qinggan.Composer;

/** Full production panel: independent defaults pinned by the retained component source snapshots. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsPanelGeometryTest {
    @Test
    public void startupIsTheOnlyRadioAndKeepsContentWidthsAcrossCopyLocales() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (String locale : new String[] {"en", "ru", "zh"}) {
            Panel panel = SettingsPanelSpec.panelFor(model(locale), new SettingsUninstall());
            assertEquals(1, panel.sections().get(0).fields().size());
            RadioSpec spec = (RadioSpec) panel.sections().get(0).fields().get(0);
            assertEquals(java.util.Arrays.asList("interface", "hidden", "none"), spec.options());
            assertEquals("interface", spec.selected());
            LinearLayout root = (LinearLayout) Composer.compose(context, locale, "settings", panel);
            root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(12000, View.MeasureSpec.AT_MOST));
            root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
            LinearLayout module = (LinearLayout) root.getChildAt(0);
            LinearLayout content = (LinearLayout) module.getChildAt(1);
            assertEquals(1, content.getChildCount());
            assertRadio((LinearLayout) content.getChildAt(0), spec, locale);
        }
    }

    @Test
    public void actualPanelPreservesFirstAndUninstallSpacingAcrossLanguagesDensityAndFontScale()
            throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float density = metrics.density, scaled = metrics.scaledDensity;
        try {
            for (String locale : new String[] {"en", "ru", "zh"}) {
                for (float scale : new float[] {1f, 1.5f, 2f}) {
                    metrics.density = scale;
                    metrics.scaledDensity = scale * 1.3f;
                    SettingsUninstall uninstall = new SettingsUninstall();
                    for (String status : new String[] {"idle", "unavailable", "accepted"}) {
                        if (!"idle".equals(status)) uninstall.onResult(status);
                        Panel panel = SettingsPanelSpec.panelFor(model(locale), uninstall);
                        assertEquals(java.util.Arrays.asList("startup", "localization", "vehicle", "interface", "uninstall"),
                                panel.sections().stream().map(ru.voboost.ui.SectionSpec::key).collect(java.util.stream.Collectors.toList()));
                        assertNull(panel.sections().get(panel.sections().size() - 1).description());
                        assertNotNull(((ButtonSpec) panel.sections().get(panel.sections().size() - 1).fields().get(0)).description());
                        LinearLayout root = (LinearLayout) Composer.compose(context, locale, "settings", panel);
                        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(12000, View.MeasureSpec.AT_MOST));
                        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
                        assertEquals(panel.sections().size() * 2, root.getChildCount());
                        LinearLayout first = (LinearLayout) root.getChildAt(0);
                        ViewGroup firstContent = (ViewGroup) first.getChildAt(1);
                        assertEquals(98, first.getChildAt(0).getHeight()); // SectionTheme.TITLE_BAR_HEIGHT
                        assertEquals(40, firstContent.getPaddingTop()); // CONTENT_PADDING_TOP
                        assertEquals(1, firstContent.getChildCount());
                        LinearLayout startup = (LinearLayout) firstContent.getChildAt(0);
                        assertEquals(40, startup.getTop());
                        assertNotNull(((RadioSpec) panel.sections().get(0).fields().get(0)).description());
                        assertEquals(0, ((ViewGroup.MarginLayoutParams) startup.getLayoutParams()).bottomMargin);
                        assertRadio(startup, (RadioSpec) panel.sections().get(0).fields().get(0), locale);
                        assertEquals("interface", ((RadioSpec) panel.sections().get(0).fields().get(0)).options().get(0));
                        LinearLayout last = (LinearLayout) root.getChildAt(root.getChildCount() - 2);
                        ViewGroup lastContent = (ViewGroup) last.getChildAt(1);
                        assertEquals(1, lastContent.getChildCount());
                        LinearLayout action = (LinearLayout) lastContent.getChildAt(0);
                        assertEquals(40, action.getTop());
                        assertEquals(2, action.getChildCount());
                        android.widget.Button button = (android.widget.Button) action.getChildAt(0);
                        assertEquals(70, button.getMinimumHeight()); // Source-owned minimum, native text may wrap.
                        assertTrue(button.getHeight() >= 70);
                        assertTrue(button.getHeight() >= button.getLayout().getHeight()
                                + button.getCompoundPaddingTop() + button.getCompoundPaddingBottom());
                        TextView description = (TextView) action.getChildAt(1);
                        assertEquals(ru.voboost.ui.UninstallCopy.description(locale), description.getText().toString());
                        assertEquals(24f, description.getTextSize(), 0.01f);
                        assertEquals(20, description.getLeft() - action.getChildAt(0).getRight());
                        assertEquals(40, lastContent.getHeight() - action.getBottom()); // Button38 + Section2
                        assertEquals(25, root.getHeight() - last.getBottom());
                        for (int index = 2; index < root.getChildCount(); index += 2) {
                            assertEquals(25, root.getChildAt(index).getTop() - root.getChildAt(index - 2).getBottom());
                        }
                    }
                }
            }
        } finally { metrics.density = density; metrics.scaledDensity = scaled; }
    }

    private static void assertRadio(LinearLayout row, RadioSpec spec, String locale) throws Exception {
        TextView title = (TextView) row.getChildAt(0);
        QGRadioGroup group = (QGRadioGroup) row.getChildAt(1);
        TextView description = spec.description() == null ? null : (TextView) row.getChildAt(2);
        assertEquals(spec.title().resolve(locale), title.getText().toString());
        assertEquals(32f, title.getTextSize(), 0.01f);
        assertEquals(37, group.getTop() - title.getBottom());
        assertEquals(70, group.getHeight());
        if (description != null) {
            assertEquals(20, description.getTop() - group.getBottom());
            assertEquals(24f, description.getTextSize(), 0.01f);
            assertEquals(47, row.getHeight() - description.getBottom());
        } else {
            assertEquals(2, row.getChildCount());
            assertEquals(group.getBottom(), row.getHeight());
        }
        for (int index = 0; index < group.getChildCount(); index++) {
            TextView option = (TextView) group.getChildAt(index);
            int text = (int) Math.ceil(option.getPaint().measureText(option.getText().toString()));
            assertEquals(Math.max(120, text + 2 * 26), option.getWidth());
            group.check(option.getId());
            java.lang.reflect.Field slider = QGRadioGroup.class.getDeclaredField("sliderWidth");
            slider.setAccessible(true);
            assertEquals(option.getWidth(), slider.getInt(group));
        }
    }

    static SettingsPanelModel model(String language) throws Exception { return SettingsPanelModel.fromProjection(profile(language)); }

    /** Persisted section switches: every section is open, as for a profile that never closed one. */
    private static final String[] SECTIONS =
            new String[] {"english-localization", "russian-localization", "vehicle", "interface", "unstable", "media", "system"};

    public static AgentProfile profile(String language) throws Exception {
        JSONArray entries = new JSONArray();
        JSONObject groups = new JSONObject();
        for (String group : SECTIONS) groups.put(group, true);
        for (GeneratedAgentCatalog.Entry source : GeneratedAgentCatalog.CHECKBOXES) {
            String group = section(source);
            groups.put(group, true);
            entries.put(new JSONObject().put("id", source.id).put("status", source.status)
                    .put("category", source.category).put("group", group).put("order", entries.length())
                    .put("applicability", "supported").put("title", new JSONObject(source.title))
                    .put("description", new JSONObject(source.description))
                    .put("activation", new JSONObject().put("type", "checkbox").put("default", true))
                    .put("disables", new JSONArray()).put("options", new JSONArray())
                    .put("values", new JSONObject().put("enabled", true)));
        }
        JSONObject profile = new JSONObject().put("startup", "interface").put("groups", groups)
                .put("entries", entries);
        AgentProfile confirmed = AgentProfile.fromConfirmedSnapshot(new JSONObject()
                .put("documentGeneration", 1).put("profile", profile).toString());
        assertNotNull(confirmed);
        return confirmed;
    }

    /** The daemon's persisted section of a checkbox agent: `Group::for_agent` in voboost-inject. */
    private static String section(GeneratedAgentCatalog.Entry entry) {
        String id = entry.id;
        if (id.equals("i18n-en") || id.equals("keyboard-en")) return "english-localization";
        if (id.equals("i18n-ru") || id.equals("keyboard-ru") || id.equals("font-cyrillic")) return "russian-localization";
        if (id.equals("cluster-theme-minimalist")) return "cluster";
        if (id.equals("settings-engineering-menu") || id.equals("login-activation-skip")) return "system";
        if (id.equals("media-apps") || id.equals("media-popup-external-apps") || id.equals("steering-media-app-switcher")
                || id.equals("steering-media-session") || id.equals("vehicle-lighting-rhythm-external-media")) return "media";
        return "interface".equals(entry.category) || "vehicle".equals(entry.category) ? entry.category : "unstable";
    }
}
