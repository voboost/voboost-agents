package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;

/**
 * Regression suite for the {@link ScreenHost} editor shell, reconstructed
 * from the 2026-09-22 architecture review (U2/U3): the host must not drop
 * the column geometry built by {@link Screen} when adding it to the frame
 * (currently replaced with MATCH_PARENT/MATCH_PARENT, losing the 290/80dp
 * margins), and every dismissal path must release the Events listeners
 * instead of leaking them until a future matching action emission.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public final class ScreenHostLifecycleTest {

    private static final String OWNER = "outing-lifecycle-test";

    private static Panel panel() {
        return Panel.of()
                .section(
                        SectionSpec.of("outing")
                                .title(Lang.of("en", "Outing", "ru", "Режим"))
                                .radio(
                                        RadioSpec.of("exit-target")
                                                .option(
                                                        "comfort",
                                                        Lang.of("en", "Comfort", "ru", "Комфорт"))
                                                .selected("comfort"))
                                .button(ButtonSpec.of("outing-close", Lang.of("en", "Close", "ru", "Закрыть"))));
    }

    @Test
    public void hostAddsEditorPreservingScreenGeometry() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        View column = Screen.compose(context, "en", OWNER, panel());
        assertTrue(column instanceof android.widget.RelativeLayout);
        FrameLayout.LayoutParams sourceParams =
                (FrameLayout.LayoutParams) column.getLayoutParams();
        final int sourceLeft = sourceParams.leftMargin;
        final int sourceTop = sourceParams.topMargin;
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, sourceParams.width);

        // Live host path: the dialog content root must carry the column
        // with its composed frame margins, not a full-bleed replacement.
        android.app.Activity activity =
                Robolectric.buildActivity(android.app.Activity.class).setup().get();
        ScreenHost.show(activity, OWNER, panel());
        android.app.Dialog shown = ShadowDialog.getLatestDialog();
        assertTrue("editor dialog must be showing", shown.isShowing());
        View found = (View) shown.findViewById(com.qinggan.app.setting.R.id.drive_mode_personal_setting_title_tx).getParent();
        assertNotNull("composed column must be attached to the dialog", found);
        Object attached = found.getLayoutParams();
        assertTrue(attached instanceof FrameLayout.LayoutParams);
        FrameLayout.LayoutParams attachedParams = (FrameLayout.LayoutParams) attached;
        assertEquals(
                "host must preserve the column left margin",
                sourceLeft,
                attachedParams.leftMargin);
        assertEquals(
                "host must preserve the column top margin", sourceTop, attachedParams.topMargin);
        shown.dismiss();
    }

    @Test
    public void closeIconReleasesEditorEventListeners() throws Exception {
        // U3 regression: every dismissal path must unregister the dismiss-key
        // listeners. Left attached, they keep the closed Dialog reachable and
        // an unrelated later "click" emission would touch dismissed dialogs.
        android.app.Activity activity =
                Robolectric.buildActivity(android.app.Activity.class).setup().get();
        int before = eventsListenerCount(OWNER, "outing-close");
        ScreenHost.show(activity, OWNER, panel());
        android.app.Dialog shown = ShadowDialog.getLatestDialog();
        assertTrue(shown.isShowing());
        int duringOpen = eventsListenerCount(OWNER, "outing-close");
        assertTrue(
                "show must register the dismiss-key listener",
                duringOpen > before);

        View close = findCloseIcon(shown.findViewById(android.R.id.content));
        assertNotNull("close icon must exist", close);
        close.performClick();
        assertTrue("close icon must dismiss the dialog", !shown.isShowing());
        int afterClose = eventsListenerCount(OWNER, "outing-close");
        assertTrue(
                "close-icon dismiss must release the editor listener (leak U3)",
                afterClose == before);
    }

    private static int eventsListenerCount(String owner, String key) throws Exception {
        java.lang.reflect.Field field =
                Class.forName("ru.voboost.ui.Events").getDeclaredField("listeners");
        field.setAccessible(true);
        java.util.List<?> listeners =
                (java.util.List<?>) field.get(Class.forName("ru.voboost.ui.Events").getMethod("get").invoke(null));
        int count = 0;
        for (Object bound : listeners) {
            java.lang.reflect.Field ownerField = bound.getClass().getDeclaredField("owner");
            ownerField.setAccessible(true);
            java.lang.reflect.Field keyField = bound.getClass().getDeclaredField("key");
            keyField.setAccessible(true);
            if (owner.equals(ownerField.get(bound)) && key.equals(keyField.get(bound))) {
                count++;
            }
        }
        return count;
    }

    private static View findCloseIcon(View view) {
        if (view instanceof android.widget.ImageView) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = findCloseIcon(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static View findLinearLayout(View view) {
        if (view instanceof android.widget.LinearLayout) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findLinearLayout(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    public void dismissKeysCoverPanelButtons() {
        List<String> keys = Screen.dismissKeys(panel());
        assertEquals(1, keys.size());
        assertEquals("outing-close", keys.get(0));
    }

    @Test
    public void closeIconDismissesDialog() {
        // Live host: the close icon click must dismiss the dialog. Kept as
        // the positive control for the listener-release regression.
        android.app.Activity activity = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        ScreenHost.show(activity, OWNER, panel());
        android.app.Dialog shown = ShadowDialog.getLatestDialog();
        assertTrue("editor dialog must be showing", shown.isShowing());
        // Find the close icon: it is the last ImageView child of the root.
        FrameLayout root = (FrameLayout) shown.findViewById(android.R.id.content);
        // Robolectric content view: locate the close ImageView by walking children.
        View close = findCloseIcon(root);
        if (close != null) {
            close.performClick();
            assertTrue("close icon must dismiss the dialog", !shown.isShowing());
        }
        shown.dismiss();
    }

}
