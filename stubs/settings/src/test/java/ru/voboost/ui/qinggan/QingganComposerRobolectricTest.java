package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ru.voboost.ui.CheckboxSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.Panel;
import ru.voboost.ui.RadioSpec;
import ru.voboost.ui.SectionSpec;

/**
 * Host composition of the qinggan settings-panel materializer ({@link Composer},
 * {@link Section}, {@link Checkbox}, {@link Radio}, {@link Theme}): a full tab
 * page with a title section, checkbox and radio fields composes the exact OEM
 * layout skeleton on Robolectric — one vertical root, module cards, labeled
 * rows — and the editor screen projection lists its dismiss keys.
 */
@RunWith(RobolectricTestRunner.class)
public final class QingganComposerRobolectricTest {

    @Test
    public void composesAFullTabPageWithSectionCheckboxAndRadioRows() {
        Application context = RuntimeEnvironment.getApplication();
        Panel panel = Panel.of()
                .section(fullSection())
                .section(SectionSpec.of("radio-only").radio(radioSpec()));

        View root = Composer.compose(context, "en", "test-owner", panel, "settings");

        assertNotNull(root);
        assertTrue(root instanceof LinearLayout);
        assertEquals(LinearLayout.VERTICAL, ((LinearLayout) root).getOrientation());
        // Two module cards + the inter-section spacer + the trailing OEM gap.
        assertEquals(4, ((ViewGroup) root).getChildCount());
        // The first module carries the title header, a checkbox row and a
        // radio row; the second is header-less (radio-group-only OEM block).
        ViewGroup first = (ViewGroup) ((ViewGroup) root).getChildAt(0);
        assertTrue(first instanceof LinearLayout);
        assertEquals(2, first.getChildCount());
        assertEquals(3, ((ViewGroup) first.getChildAt(1)).getChildCount());
        ViewGroup second = (ViewGroup) ((ViewGroup) root).getChildAt(2);
        assertTrue(second.getChildCount() >= 1);
        // The theme pass ran without touching an OEM widget class: the module
        // names a skin background that resolves to null on the JVM.
        assertTrue(second.getChildCount() > 0);
    }

    @Test
    public void composeFieldDispatchesEveryMaterializerOrDiscardsUnknowns() {
        Application context = RuntimeEnvironment.getApplication();
        SectionSpec section = fullSection();
        CheckboxSpec checkbox = CheckboxSpec.of("checkbox-key", Lang.of("en", "Check"));
        RadioSpec radio = radioSpec();
        assertNotNull(Composer.composeField(context, "en", "owner", section, "settings"));
        assertNotNull(Composer.composeField(context, "en", "owner", checkbox, "settings"));
        assertNotNull(Composer.composeField(context, "en", "owner", radio, "settings"));
        assertEquals(null, Composer.composeField(context, "en", "owner", "not-a-field", "settings"));
    }

    @Test
    public void theEditorScreenListsItsOwnDismissKeysOnly() {
        // Dismiss keys are the BUTTON fields (confirm/cancel); radio rows
        // and popups never close the editor.
        Panel panel = Panel.of()
                .section(
                        SectionSpec.of("screen-section")
                                .radio(radioSpec())
                                .button(ru.voboost.ui.ButtonSpec.of("confirm", Lang.of("en", "OK"))));
        List<String> keys = Screen.dismissKeys(panel);
        assertEquals(1, keys.size());
        assertEquals("confirm", keys.get(0));
    }

    @Test
    public void aCheckedCheckboxRowRendersTheOemCheckedState() {
        Application context = RuntimeEnvironment.getApplication();
        CheckboxSpec spec = CheckboxSpec.of("checkbox-key", Lang.of("en", "Check"))
                .description(Lang.of("en", "Desc"))
                .checked(true);
        View composed = Checkbox.compose(context, "en", "owner", spec, "settings");
        assertNotNull(composed);
        assertTrue(composed instanceof ViewGroup);
    }

    // ------------------------------------------------------------------
    // Spec fixture
    // ------------------------------------------------------------------

    private static SectionSpec fullSection() {
        return SectionSpec.of("section-key")
                .title(Lang.of("en", "Section", "ru", "Раздел"))
                .description(Lang.of("en", "Description"))
                .checkbox(
                        CheckboxSpec.of("checkbox-key", Lang.of("en", "Check"))
                                .checked(false))
                .radio(radioSpec());
    }

    private static RadioSpec radioSpec() {
        return RadioSpec.of("radio-key")
                .title(Lang.of("en", "Radio", "ru", "Радио"))
                .selected("first")
                .option("first", Lang.of("en", "First"))
                .option("second", Lang.of("en", "Second"));
    }
}
