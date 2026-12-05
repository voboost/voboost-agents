package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.GraphicsMode;
import ru.voboost.agents.*;
import ru.voboost.agents.settings.SettingsAgent;
import ru.voboost.agents.settings.SettingsPanelGeometryTest;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Panel;
import ru.voboost.ui.State;

/** Actual composed targets emit once, with owner/stop fences and unchanged OEM locale. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = SettingsLayoutEvidenceTest.LogPipe.class,
        instrumentedPackages = {"ru.voboost.agents.AgentLog"})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsLayoutEvidenceTest {
    @Implements(value = AgentLog.class, isInAndroidSdk = false)
    public static class LogPipe {
        static final List<String> records = new ArrayList<>();
        @Implementation protected static void log(long time, int level, String source, String message) {
            if (message.startsWith("VOBDBG1 ")) records.add(message.substring(8));
        }
    }
    @Test
    public void actualRadioAndUninstallReceiptsAreBoundedSingleCaptureAndStopFenced() throws Exception {
        Field active = QingganExecutor.class.getDeclaredField("started");
        active.setAccessible(true);
        boolean previous = active.getBoolean(null);
        SettingsAgent agent = new SettingsAgent();
        AgentProfileState.clear();
        java.util.Locale system = java.util.Locale.getDefault();
        String resource = RuntimeEnvironment.getApplication().getResources().getConfiguration().getLocales().get(0).toLanguageTag();
        try {
            active.setBoolean(null,true); // Host fixture supplies the executor's owned active lifecycle.
            long exactRevision = 1791464893125469712L;
            String generation = new String(new char[64]).replace('\0', 'a');
            String catalog = new String(new char[64]).replace('\0', 'b');
            String raw = new JSONObject(SettingsPanelGeometryTest.profile("ru").snapshotIdentity())
                    .put("documentGeneration", exactRevision).put("generationId", generation)
                    .put("catalogSha256", catalog).toString();
            assertTrue("the real profile exceeds the diagnostics string limit", raw.length() > 256);
            AgentProfileState.publish(AgentProfile.fromConfirmedSnapshot(raw));
            agent.start(AgentContext.create("settings",new JSONObject()));
            Panel panel = null;
            for (Mount mount : State.get().latest()) if ("settings".equals(mount.owner())) panel = mount.panel();
            assertNotNull(panel);
            LogPipe.records.clear();
            View root = Composer.compose(RuntimeEnvironment.getApplication(),"ru","settings",panel);
            layout(root,1920);
            assertEquals(1,count("ui.layout.capture"));
            java.util.Set<String> expectedRoles = new java.util.HashSet<>();
            for (ru.voboost.ui.SectionSpec section : panel.sections()) {
                expectedRoles.add("section." + section.key() + ".title/" + section.key());
                for (ru.voboost.ui.Field field : section.fields()) {
                    if (field instanceof ru.voboost.ui.CheckboxSpec) {
                        ru.voboost.ui.CheckboxSpec box = (ru.voboost.ui.CheckboxSpec) field;
                        expectedRoles.add("checkbox." + box.key() + ".title/" + box.key());
                        if (box.description() != null) expectedRoles.add("checkbox." + box.key() + ".description/" + box.key());
                    }
                }
            }
            // The startup radio is published without a title: the version-titled section
            // names it and the selected-mode explanation sits beside the control, so the
            // evidence has no startup.title target to measure.
            ru.voboost.ui.RadioSpec startup = (ru.voboost.ui.RadioSpec) panel.sections().get(0).fields().get(0);
            assertEquals("startup", startup.key());
            assertNull("a titled startup radio publishes a startup.title target", startup.title());
            assertTrue(startup.hasDescriptionBeside());
            expectedRoles.addAll(java.util.Arrays.asList("startup.description/startup", "startup/interface", "startup/hidden", "startup/none", "uninstall.action/uninstall", "uninstall.status/status"));
            for (ru.voboost.ui.SectionSpec section : panel.sections())
                for (ru.voboost.ui.Field field : section.fields())
                    if (field instanceof ru.voboost.ui.RadioSpec)
                        assertNotEquals("language", ((ru.voboost.ui.RadioSpec) field).key());
            java.util.Set<String> actualRoles = new java.util.HashSet<>();
            for (String record : LogPipe.records) {
                JSONObject row = new JSONObject(record);
                if ("ui.layout".equals(row.getString("event"))) {
                    JSONObject fields = row.getJSONObject("fields");
                    assertTrue(actualRoles.add(fields.getString("role") + "/" + fields.getString("value")));
                }
            }
            assertEquals(expectedRoles, actualRoles);
            assertEquals(expectedRoles.size(), count("ui.layout.geometry"));
            assertEquals(expectedRoles.size() + panel.sections().size() + ru.voboost.agents.GeneratedAgentCatalog.CHECKBOXES.length, count("ui.layout.identity"));
            assertCurrentIdentities(root);
            assertEquals(panel.sections().size(), count("ui.layout.section"));
            assertEquals(panel.sections().size(), count("ui.layout.section.body"));
            assertEquals(ru.voboost.agents.GeneratedAgentCatalog.CHECKBOXES.length, count("ui.layout.checkbox"));
            assertTrue("all section labels must be measured", count("ui.layout") > 8);
            for (String text : LogPipe.records) {
                JSONObject row = new JSONObject(text);
                if ("ui.layout".equals(row.getString("event"))) {
                    assertFalse(row.optBoolean("truncated"));
                    assertEquals(12,row.getJSONObject("fields").length());
                    assertEquals(0,row.getJSONObject("fields").getInt("ellipsis"));
                    assertTrue(row.getJSONObject("fields").getInt("width") > 0);
                }
                if ("ui.layout.section.body".equals(row.getString("event"))) {
                    JSONObject body = row.getJSONObject("fields");
                    assertFalse(row.optBoolean("truncated"));
                    assertEquals(12, body.length());
                    assertEquals(40, body.getInt("paddingTop"));
                    assertEquals(2, body.getInt("paddingBottom"));
                    assertTrue(body.getInt("firstChildTop") >= body.getInt("paddingTop"));
                    assertTrue(body.getInt("height") - body.getInt("lastChildBottom") >= body.getInt("paddingBottom"));
                    assertEquals(body.getInt("height"), body.getInt("bottom") - body.getInt("top"));
                }
                if ("ui.layout.checkbox".equals(row.getString("event"))) {
                    JSONObject toggle = row.getJSONObject("fields");
                    assertFalse(row.optBoolean("truncated"));
                    assertEquals(12, toggle.length());
                    assertEquals(42, toggle.getInt("height"));
                    assertEquals(42, toggle.getInt("bottom") - toggle.getInt("top"));
                    assertEquals(0, toggle.getInt("parentPaddingTop"));
                    assertEquals(0, toggle.getInt("top") - toggle.getInt("parentTop"));
                    assertTrue(toggle.getInt("parentTop") >= toggle.getInt("rowTop"));
                    assertTrue(toggle.getInt("parentBottom") <= toggle.getInt("rowBottom"));
                }
                if ("ui.layout.capture".equals(row.getString("event"))) {
                    JSONObject fields = row.getJSONObject("fields");
                    assertFalse(row.optBoolean("truncated"));
                    assertEquals(11, fields.length());
                    assertFalse(fields.has("snapshotIdentity"));
                    assertTrue(fields.get("desiredRevision") instanceof String);
                    assertEquals("1791464893125469712", fields.getString("desiredRevision"));
                    assertEquals(generation, fields.getString("generationId"));
                    assertEquals(catalog, fields.getString("catalogSha256"));
                    String identity = fields.getString("snapshotSha256");
                    assertTrue(identity.matches("[0-9a-f]{64}"));
                    byte[] bytes = java.security.MessageDigest.getInstance("SHA-256")
                            .digest(AgentProfileState.latest().snapshotIdentity().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    StringBuilder expected = new StringBuilder();
                    for (byte value : bytes) expected.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
                    assertEquals(expected.toString(), identity);
                }
                if ("ui.compose".equals(row.getString("event"))) {
                    assertEquals("ru",row.getJSONObject("fields").getString("effectiveLanguage"));
                    assertEquals(system.toLanguageTag(),row.getJSONObject("fields").getString("defaultLocale"));
                    assertEquals(resource,row.getJSONObject("fields").getString("resourceLocale"));
                }
            }
            layout(root,1800);
            assertEquals(expectedRoles.size(), count("ui.layout"));
            LogPipe.records.clear();
            ViewGroup lastModule = (ViewGroup) ((ViewGroup) root).getChildAt((panel.sections().size() - 1) * 2);
            ViewGroup lastContent = (ViewGroup) lastModule.getChildAt(1);
            ViewGroup actionRow = (ViewGroup) lastContent.getChildAt(0);
            Composer.captureAction(actionRow.getChildAt(0));
            assertEquals(1, count("ui.layout.capture"));
            for (String record : LogPipe.records) {
                JSONObject row = new JSONObject(record);
                if ("ui.layout.capture".equals(row.getString("event")))
                    assertEquals("pre-click", row.getJSONObject("fields").getString("phase"));
            }
            LogPipe.records.clear();
            View retired = Composer.compose(RuntimeEnvironment.getApplication(),"ru","settings",panel);
            agent.stop();
            layout(retired,1920);
            assertEquals(0,count("ui.layout"));
            active.setBoolean(null,false);
            LogPipe.records.clear();
            View stopped = Composer.compose(RuntimeEnvironment.getApplication(),"ru","settings",panel);
            layout(stopped,1920);
            assertEquals(0,count("ui.layout"));
            assertEquals(system,java.util.Locale.getDefault());
        } finally { agent.stop(); AgentProfileState.clear(); active.setBoolean(null,previous); }
    }
    private static void assertCurrentIdentities(View root) throws Exception {
        List<View> objects = new ArrayList<>();
        collect(root, objects);
        java.util.Set<String> roles = new java.util.HashSet<>();
        String rootIdentity = root.getClass().getName() + "@" + Integer.toHexString(root.hashCode());
        for (String record : LogPipe.records) {
            JSONObject event = new JSONObject(record);
            if (!"ui.layout.identity".equals(event.getString("event"))) continue;
            assertFalse(event.optBoolean("truncated"));
            JSONObject fields = event.getJSONObject("fields");
            assertEquals(7, fields.length());
            assertFalse(fields.has("text"));
            assertFalse(fields.has("caption"));
            assertEquals(rootIdentity, fields.getString("rootIdentity"));
            assertTrue(roles.add(fields.getString("role") + "/" + fields.getString("value")));
            View matched = null;
            for (View candidate : objects) {
                String identity = candidate.getClass().getName() + "@" + Integer.toHexString(candidate.hashCode());
                if (identity.equals(fields.getString("viewIdentity"))) {
                    assertNull("identity collision cannot be silently joined", matched);
                    matched = candidate;
                }
            }
            assertNotNull("identity refers to the actual composed hierarchy", matched);
            int[] actual = new int[2];
            matched.getLocationOnScreen(actual);
            assertEquals(actual[0], fields.getInt("screenX"));
            assertEquals(actual[1], fields.getInt("screenY"));
        }
    }
    private static void collect(View current, List<View> found) {
        found.add(current);
        if (current instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) current;
            for (int index = 0; index < group.getChildCount(); index++) collect(group.getChildAt(index), found);
        }
    }
    @Test
    public void compatibleRefreshLogsItsRealLanguageWithoutClaimingFullComposition() throws Exception {
        SettingsAgent agent = new SettingsAgent();
        AgentProfileState.clear();
        java.util.Locale system = java.util.Locale.getDefault();
        String resource = RuntimeEnvironment.getApplication().getResources().getConfiguration().getLocales().get(0).toLanguageTag();
        try {
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("en"));
            agent.start(AgentContext.create("settings", new JSONObject()));
            Panel initial = State.get().latest().get(0).panel();
            View root = Composer.compose(RuntimeEnvironment.getApplication(), "en", "settings", initial);
            LogPipe.records.clear();
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("zh"));
            Panel confirmed = State.get().latest().get(0).panel();
            assertTrue(Composer.refresh(root, "zh", "settings", confirmed));
            assertEquals(0, count("ui.compose"));
            assertEquals(1, count("ui.render"));
            JSONObject fields = null;
            for (String record : LogPipe.records) {
                JSONObject row = new JSONObject(record);
                if ("ui.render".equals(row.getString("event"))) fields = row.getJSONObject("fields");
            }
            assertNotNull(fields);
            assertEquals(4, fields.length());
            assertEquals("zh", fields.getString("effectiveLanguage"));
            assertEquals(system.toLanguageTag(), fields.getString("defaultLocale"));
            assertEquals(resource, fields.getString("resourceLocale"));
            assertTrue(fields.getLong("elapsed_ms") >= 0);
            assertEquals(system, java.util.Locale.getDefault());
        } finally { agent.stop(); AgentProfileState.clear(); }
    }

    @Test
    public void dialogMeasuresBothActualActionsBeforeClickAndRejectsRetiredPanel() throws Exception {
        Field active = QingganExecutor.class.getDeclaredField("started");
        active.setAccessible(true);
        boolean previous = active.getBoolean(null);
        SettingsAgent agent = new SettingsAgent();
        android.app.Dialog dialog = new android.app.Dialog(RuntimeEnvironment.getApplication());
        try {
            active.setBoolean(null, true);
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("en"));
            agent.start(AgentContext.create("settings", new JSONObject()));
            android.widget.LinearLayout content = new android.widget.LinearLayout(RuntimeEnvironment.getApplication());
            for (int id : new int[] {com.qinggan.app.setting.R.id.button1, com.qinggan.app.setting.R.id.button2}) {
                android.widget.Button button = new android.widget.Button(RuntimeEnvironment.getApplication());
                button.setId(id);
                button.setText("Actual action");
                content.addView(button);
            }
            dialog.setContentView(content);
            dialog.show();
            LogPipe.records.clear();
            SettingsLayoutEvidence.observeDialog(dialog);
            layout(dialog.getWindow().getDecorView(), 1000);
            assertEquals(1, count("ui.layout.capture"));
            assertEquals(2, count("ui.layout"));
            for (String record : LogPipe.records) {
                JSONObject row = new JSONObject(record);
                if ("ui.layout.capture".equals(row.getString("event"))) {
                    assertEquals("dialog", row.getJSONObject("fields").getString("surface"));
                    assertEquals("pre-click", row.getJSONObject("fields").getString("phase"));
                }
            }
            LogPipe.records.clear();
            SettingsLayoutEvidence.observeDialog(dialog);
            agent.stop();
            layout(dialog.getWindow().getDecorView(), 900);
            assertEquals(0, count("ui.layout.capture"));
        } finally { dialog.dismiss(); agent.stop(); AgentProfileState.clear(); active.setBoolean(null, previous); }
    }

    @Test
    public void allLocalesMeasureEverySectionAndExecutorRestartRejectsOldReceipt() throws Exception {
        Field active = QingganExecutor.class.getDeclaredField("started");
        active.setAccessible(true);
        boolean previous = active.getBoolean(null);
        SettingsAgent agent = new SettingsAgent();
        try {
            active.setBoolean(null, true);
            for (String locale : new String[] {"en", "ru", "zh"}) {
                AgentProfileState.publish(SettingsPanelGeometryTest.profile(locale));
                agent.start(AgentContext.create("settings", new JSONObject()));
                Panel panel = State.get().latest().get(0).panel();
                LogPipe.records.clear();
                View root = Composer.compose(RuntimeEnvironment.getApplication(), locale, "settings", panel);
                layout(root, 1920);
                assertEquals(panel.sections().size(), count("ui.layout.section"));
                assertEquals(1, count("ui.layout.capture"));
                assertTrue(count("ui.layout") > 8);
                for (String record : LogPipe.records) {
                    JSONObject row = new JSONObject(record);
                    assertFalse(row.optBoolean("truncated"));
                    if ("ui.layout.capture".equals(row.getString("event")))
                        assertEquals(locale, row.getJSONObject("fields").getString("effectiveLanguage"));
                }
                LogPipe.records.clear();
                View stale = Composer.compose(RuntimeEnvironment.getApplication(), locale, "settings", panel);
                new QingganExecutor().stop();
                active.setBoolean(null, true);
                layout(stale, 1920);
                assertEquals(0, count("ui.layout.capture"));
                agent.stop();
            }
        } finally { agent.stop(); AgentProfileState.clear(); active.setBoolean(null, previous); }
    }

    @Test
    public void receiptsReflectAlteredActualBodyPaddingAndSwitchHeight() throws Exception {
        Field active = QingganExecutor.class.getDeclaredField("started");
        active.setAccessible(true);
        boolean previous = active.getBoolean(null);
        SettingsAgent agent = new SettingsAgent();
        try {
            active.setBoolean(null, true);
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("en"));
            agent.start(AgentContext.create("settings", new JSONObject()));
            Panel panel = State.get().latest().get(0).panel();
            ViewGroup root = (ViewGroup) Composer.compose(RuntimeEnvironment.getApplication(), "en", "settings", panel);
            ViewGroup firstModule = (ViewGroup) root.getChildAt(0);
            ViewGroup body = (ViewGroup) firstModule.getChildAt(1);
            body.setPadding(0, 41, 0, 5);
            ViewGroup checkboxModule = (ViewGroup) root.getChildAt(2);
            android.widget.CompoundButton toggle = checkboxModule.findViewById(com.qinggan.app.setting.R.id.hint_switch_button);
            ViewGroup.LayoutParams dimensions = toggle.getLayoutParams();
            dimensions.height = 43;
            toggle.setLayoutParams(dimensions);
            LogPipe.records.clear();
            layout(root, 1920);
            boolean sawBody = false, sawSwitch = false;
            for (String record : LogPipe.records) {
                JSONObject row = new JSONObject(record);
                JSONObject fields = row.optJSONObject("fields");
                if ("ui.layout.section.body".equals(row.getString("event")) && panel.sections().get(0).key().equals(fields.getString("key"))) {
                    assertEquals(41, fields.getInt("paddingTop"));
                    assertEquals(5, fields.getInt("paddingBottom"));
                    sawBody = true;
                }
                if ("ui.layout.checkbox".equals(row.getString("event")) && fields.getString("key").equals(((ru.voboost.ui.CheckboxSpec) panel.sections().get(1).fields().get(0)).key())) {
                    assertEquals(43, fields.getInt("height"));
                    sawSwitch = true;
                }
            }
            assertTrue(sawBody);
            assertTrue(sawSwitch);
            JSONObject header = null;
            for (String record : LogPipe.records) {
                JSONObject row = new JSONObject(record);
                if ("ui.layout.capture".equals(row.getString("event"))) {
                    assertNull("one current publication", header);
                    header = row.getJSONObject("fields");
                }
            }
            assertNotNull(header);
            assertEquals(header.getInt("count"), count("ui.layout"));
            assertEquals(panel.sections().size(), count("ui.layout.section.body"));
            assertEquals(ru.voboost.agents.GeneratedAgentCatalog.CHECKBOXES.length, count("ui.layout.checkbox"));
            assertCurrentIdentities(root);
        } finally { agent.stop(); AgentProfileState.clear(); active.setBoolean(null, previous); }
    }

    private static int count(String event) throws Exception {
        int count = 0;
        for (String text : LogPipe.records) if (event.equals(new JSONObject(text).getString("event"))) count++;
        return count;
    }
    private static void layout(View root,int width) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(12000,View.MeasureSpec.AT_MOST));
        root.layout(0,0,root.getMeasuredWidth(),root.getMeasuredHeight());
    }
}
