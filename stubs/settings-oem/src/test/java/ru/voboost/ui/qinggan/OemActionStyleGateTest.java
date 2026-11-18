package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import android.content.Context;
import android.content.ContextWrapper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Lang;
import ru.voboost.ui.SectionSpec;

/**
 * Remediation 2026-10-04 R18 gates: the owning OEM action row/style is
 * resolved structurally and symbolically from the host package
 * ({@link OemActionStyle}), and every missing or ambiguous capability
 * refuses the composition instead of falling back to Voboost-owned numeric
 * geometry. A host without the OEM capability cannot compose the action at
 * all (Section.compose propagates the refusal); the section hint degrades to
 * absence without a fallback stand-in.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OemActionStyleGateTest {

    @Test
    public void refusesWhenTheOwningLayoutIsMissing() {
        Context context = RuntimeEnvironment.getApplication();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () -> OemActionStyle.resolve(context, "fixture_action_layout_absent"));
        assertEquals("oem-action-layout-missing", failure.getMessage());
    }

    @Test
    public void refusesWhenTheOwningRowIsMissing() {
        Context context = RuntimeEnvironment.getApplication();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () -> OemActionStyle.resolve(context, "fixture_action_row_missing"));
        assertEquals("oem-action-row-missing", failure.getMessage());
    }

    @Test
    public void refusesAmbiguousOwningRows() {
        Context context = RuntimeEnvironment.getApplication();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () -> OemActionStyle.resolve(context, "fixture_action_row_ambiguous"));
        assertEquals("oem-action-row-ambiguous", failure.getMessage());
    }

    @Test
    public void refusesANonOwningRowShape() {
        Context context = RuntimeEnvironment.getApplication();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () -> OemActionStyle.resolve(context, "fixture_action_row_shape"));
        assertEquals("oem-action-row-shape", failure.getMessage());
    }

    @Test
    public void refusesAnUnstyledOwningAction() {
        Context context = RuntimeEnvironment.getApplication();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () -> OemActionStyle.resolve(context, "fixture_action_style_missing"));
        assertEquals("oem-action-style-missing", failure.getMessage());
    }

    @Test
    public void refusesAnIncompleteOwningStyleContract() {
        Context context = RuntimeEnvironment.getApplication();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () -> OemActionStyle.resolve(context, "fixture_action_style_incomplete"));
        assertEquals("oem-action-style-incomplete", failure.getMessage());
    }

    @Test
    public void sectionCompositionRefusesWhenTheHostLacksTheCapability() {
        Context context = withoutHostResources(RuntimeEnvironment.getApplication());
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                Section.compose(
                                        context,
                                        "en",
                                        "settings",
                                        SectionSpec.of("uninstall")
                                                .button(
                                                        ButtonSpec.of(
                                                                "uninstall",
                                                                Lang.of(
                                                                        "en",
                                                                        "Uninstall Voboost",
                                                                        "ru",
                                                                        "Удалить Voboost")))));
        assertEquals("oem-action-layout-missing", failure.getMessage());
    }

    @Test
    public void theSectionHintIsDroppedWithoutTheOwningStyle() {
        Context context = withoutHostResources(RuntimeEnvironment.getApplication());
        assertNull(
                Section.descriptionHint(
                        context,
                        "en",
                        SectionSpec.of("uninstall").description(Lang.of("en", "Removal started."))));
    }

    /** A context whose package owns no OEM resources (every lookup misses). */
    private static Context withoutHostResources(Context base) {
        return new ContextWrapper(base) {
            @Override
            public String getPackageName() {
                return "oem.capability.absent";
            }
        };
    }
}
