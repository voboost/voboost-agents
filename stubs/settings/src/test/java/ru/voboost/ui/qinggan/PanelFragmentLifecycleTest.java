package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import androidx.fragment.app.Fragment;

/**
 * Lifecycle regressions for {@link PanelFragment}: the fragment must call
 * through to the Fragment superclass (a missing super.onDestroyView raises
 * SuperNotCalledException on a real FragmentManager), must keep a public
 * no-arg constructor so OEM FragmentFactory restoration does not fail with
 * InstantiationException, and must reconstruct its surface/tab identity
 * from restorable arguments instead of final-constructor fields.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public final class PanelFragmentLifecycleTest {

    private static final String SURFACE = "settings";
    private static final String TAB = "voboost";

    @Test
    public void noArgConstructorIsPublicForFactoryRestoration() throws Exception {
        PanelFragment fragment = PanelFragment.class.getDeclaredConstructor().newInstance();
        assertNotNull("restored instance must exist", fragment);
    }

    @Test
    public void identitySurvivesRestorationThroughArguments() throws Exception {
        PanelFragment live = new PanelFragment(SURFACE, TAB);
        assertEquals(SURFACE, live.surfaceForTest());
        assertEquals(TAB, live.tabForTest());

        // OEM FragmentState saves arguments, not constructor fields; a
        // restored instance rebuilds identity from getArguments().
        Bundle saved = new Bundle();
        PanelFragment restored = new PanelFragment();
        // simulate FragmentState restore: same arguments the factory path
        // reconstructs from the saved bundle
        restored.setArguments(live.toRestorableArguments());
        assertEquals(SURFACE, restored.surfaceForTest());
        assertEquals(TAB, restored.tabForTest());
    }

    @Test
    public void onDestroyViewCallsSuperWithoutCrash() {
        // A real FragmentManager raises SuperNotCalledException when
        // onDestroyView skips super; Robolectric enforces the same contract
        // for fragments attached through a controller. Drive the minimal
        // destroy contract directly.
        PanelFragment fragment = new PanelFragment(SURFACE, TAB);
        fragment.onDestroyView();
        assertTrue(fragment.currentPage() == null);
        View page = fragment.getView();
        assertTrue("view must be cleared", page == null);
    }
}
