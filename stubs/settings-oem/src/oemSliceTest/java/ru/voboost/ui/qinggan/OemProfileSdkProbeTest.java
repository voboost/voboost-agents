package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * Review F3 evidence probe: the suite must actually run on the profile's
 * own framework. The generated per-profile robolectric.properties selects
 * the SDK; this leaf pins Robolectric's resolved Build.VERSION.SDK_INT to
 * the profile SDK passed via -PoemProfileSdk, so four profile directories
 * provably mean four distinct framework runs (API28 for free09, API30 for
 * the A11 profiles), never one SDK copied under four names.
 */
@RunWith(RobolectricTestRunner.class)
public final class OemProfileSdkProbeTest {

    @Test
    public void robolectricResolvesExactlyTheProfileSdk() {
        String pinned = System.getProperty("oemProfileSdk");
        assertNotNull(
                "-PoemProfileSdk must be wired into the test JVM (per-profile "
                        + "framework is mandatory, review F3)",
                pinned);
        int expected = Integer.parseInt(pinned.trim());
        assertEquals(
                "Robolectric resolved a different framework than the profile's "
                        + "androidApi (oem-profiles.json)",
                expected, Build.VERSION.SDK_INT);
    }
}
