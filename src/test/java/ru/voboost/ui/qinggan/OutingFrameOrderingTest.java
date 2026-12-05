package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/** Construction contract: OEM binding must never win over the last pre-draw reconciliation. */
final class OutingFrameOrderingTest {
    @Test
    void reconcilesBeforeFrameAndRepeatsLayoutInsteadOfDrawingStaleGeometry() throws Exception {
        String source = read("HookVehicleSetting.java");
        assertTrue(source.contains("implements AutoCloseable"));
        int callback = source.indexOf("public boolean onPreDraw()");
        int reconcile = source.indexOf("allowFrame(", callback);
        assertTrue(callback >= 0 && reconcile > callback);
        assertTrue(
                source.contains("return observedRoot != null && observedRoot.isLayoutRequested()"));
        assertTrue(source.contains("addOnPreDrawListener(beforeDraw)"));
        assertTrue(source.contains("removeOnPreDrawListener(beforeDraw)"));
        assertTrue(source.contains("Looper.myLooper() == main.getLooper()) refresh.run()"));
        assertFalse(source.contains("postDelayed"));
        assertFalse(source.contains("!live.isShown()"));
        assertFalse(source.contains("!live.isAttachedToWindow()"));
        int destroy = source.indexOf("hooker.method(FRAGMENT, \"onDestroyView\")");
        int cleanup = source.indexOf("observeFrames(null);", destroy);
        int detach = source.indexOf("detach();", cleanup);
        assertTrue(destroy >= 0 && cleanup > destroy && detach > cleanup);
        assertFalse(source.substring(destroy, detach).contains("postRefresh()"));
    }

    @Test
    void fullscreenWindowIsSizedBeforeItIsShown() throws Exception {
        String source = read("ScreenHost.java");
        int width = source.indexOf("attributes.width = WindowManager.LayoutParams.MATCH_PARENT;");
        int height = source.indexOf("attributes.height = WindowManager.LayoutParams.MATCH_PARENT;");
        int apply = source.indexOf("window.setAttributes(attributes);");
        int show = source.indexOf("dialog.show();");
        assertTrue(width >= 0 && height > width && apply > height && show > apply);
    }

    @Test
    void outingReusesIndividualButtonAndHintTextFromTheHost() throws Exception {
        String action = read("OutingAction.java");
        String hook = read("HookVehicleSetting.java");
        assertTrue(action.contains("\"drive_mode_personal_setting\""));
        assertFalse(action.contains("spec.label()"));
        assertTrue(hook.contains("\"drive_mode_personal_tip\""));
        assertTrue(hook.contains("\"drive_mode_tips\""));
    }

    @Test
    void editorRetainsTheNativeIndividualGeometryAndTypography() throws Exception {
        String source = read("Screen.java");
        assertTrue(source.contains("\"activity_individal_edit\""));
        assertTrue(source.contains("LayoutInflater.from(context).inflate(layout, null, false)"));
        assertTrue(source.contains("Radio.bindHostGroup(language, owner, spec, group)"));
        assertTrue(source.contains("\"save_settings\", \"cancel_settings\""));
        assertFalse(source.contains("setTextSize("));
        assertFalse(source.contains("setTypeface("));
        assertFalse(source.contains("setPadding("));
        assertFalse(source.contains("setMargins("));
    }

    @Test
    void oemBindingCannotExposeTipAndLayoutCancellationSettlesOnNextFrame() {
        final boolean[] tipVisible = {true}; // OEM executeBindings before pre-draw.
        final boolean[] pendingLayout = {false};
        Runnable reconciliation =
                new Runnable() {
                    @Override
                    public void run() {
                        if (tipVisible[0]) {
                            tipVisible[0] = false;
                            pendingLayout[0] = true;
                        }
                    }
                };
        java.util.function.BooleanSupplier layout =
                new java.util.function.BooleanSupplier() {
                    @Override
                    public boolean getAsBoolean() {
                        return pendingLayout[0];
                    }
                };
        assertFalse(HookVehicleSetting.allowFrame(reconciliation, layout));
        assertFalse(tipVisible[0]);
        pendingLayout[0] = false; // Next native measure/layout traversal.
        assertTrue(HookVehicleSetting.allowFrame(reconciliation, layout));
        tipVisible[0] = true; // A later OEM binding may set VISIBLE again.
        assertFalse(HookVehicleSetting.allowFrame(reconciliation, layout));
        assertFalse(tipVisible[0]);
        pendingLayout[0] = false;
        assertTrue(HookVehicleSetting.allowFrame(reconciliation, layout));
    }

    private static String read(String name) throws Exception {
        return new String(
                Files.readAllBytes(Paths.get("src/main/java/ru/voboost/ui/qinggan", name)),
                StandardCharsets.UTF_8);
    }
}
