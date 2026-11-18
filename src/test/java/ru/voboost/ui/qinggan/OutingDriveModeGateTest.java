package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OutingDriveModeGateTest {
    @Test
    void onlyConfirmedOutingOpensTheExactPredicate() {
        assertTrue(HookVehicleSetting.allows(4, "drive-mode==outing"));
        for (int mode : new int[] {-1, 0, 1, 2, 3, 5, 6, 99}) {
            assertFalse(HookVehicleSetting.allows(mode, "drive-mode==outing"));
        }
        assertFalse(HookVehicleSetting.allows(null, "drive-mode==outing"));
        assertFalse(HookVehicleSetting.allows(4, null));
        assertFalse(HookVehicleSetting.allows(4, "unknown==outing"));
    }

    @Test
    void rejectedSelectionReadsEffectiveDataAndUnknownClearsGate() {
        Fragment fragment = new Fragment();
        ((BaseFragment) fragment).binding.data.mode = 2;
        assertEquals(Integer.valueOf(2), HookVehicleSetting.driveMode(fragment));
        assertFalse(
                HookVehicleSetting.allows(
                        HookVehicleSetting.driveMode(fragment), "drive-mode==outing"));
        ((BaseFragment) fragment).binding.data.mode = 4;
        assertTrue(
                HookVehicleSetting.allows(
                        HookVehicleSetting.driveMode(fragment), "drive-mode==outing"));
        ((BaseFragment) fragment).binding.data = null;
        assertNull(HookVehicleSetting.driveMode(fragment));
        assertFalse(
                HookVehicleSetting.allows(
                        HookVehicleSetting.driveMode(fragment), "drive-mode==outing"));
    }

    @Test
    void missingBindingAndDestroyedFragmentFailClosed() {
        assertNull(HookVehicleSetting.driveMode(new Object()));
        assertNull(HookVehicleSetting.driveMode(null));
    }

    public static class BaseFragment {
        private final Binding binding = new Binding();
    }

    public static final class Fragment extends BaseFragment {}

    public static final class Binding {
        private Data data = new Data();

        public Data getDriveData() {
            return data;
        }
    }

    public static final class Data {
        private int mode;

        public int getDriveMode() {
            return mode;
        }
    }
}
