package com.qinggan.app.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.qinggan.app.vehicletype.ui.activity.AirActivity;
import com.qinggan.app.vehicletype.vehicle.fragments.air_and_seat.AirConditionFrontFragment;
import com.qinggan.launcher.navigation.NavigationBarController;
import com.qinggan.launcher.navigation.NavigationBarMain;
import com.qinggan.launcher.navigation.NavigationBarSecond;
import com.qinggan.mainlauncher.navigation.NavigationBar;
import com.qinggan.utils.ScreenLiftUtils;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Pins exact OEM names, descriptors, and modifiers used by the source agents. */
public class LoweredLayoutCapabilityFixtureTest {
    @Test
    public void launcherLoweredDockSeamsAreExact() throws Exception {
        Method initDown = NavigationBar.class.getDeclaredMethod("initScreenDownViews");
        assertTrue(Modifier.isPrivate(initDown.getModifiers()));
        assertEquals(void.class, initDown.getReturnType());
        assertNotNull(NavigationBar.class.getDeclaredMethod("doScreenLift", int.class));
        assertNotNull(
                NavigationBar.class.getDeclaredMethod(
                        "updateSelectedApp", String.class, String.class));
        assertNotNull(NavigationBar.class.getDeclaredMethod("updateTheme"));
        assertNotNull(NavigationBar.class.getDeclaredMethod("release"));
        assertNotNull(LauncherModel.class.getDeclaredMethod("initNavigationBar"));
        assertNotNull(LauncherModel.class.getDeclaredMethod("doScreenLift", int.class));

        assertPrivateField(NavigationBar.class, "mScreenId");
        assertPrivateField(NavigationBar.class, "mScreenDownView");
        assertPrivateField(NavigationBar.class, "mScreenDownRadioGroup");
        assertPrivateField(NavigationBar.class, "mScreenUpTemperatureContentView");
        assertPrivateField(LauncherModel.class, "mMainScreenNavigationBar");
        assertPrivateField(LauncherModel.class, "mSecondScreenNavigationBar");
    }

    @Test
    public void launcherSplitLoweredDockSeamsAreExact() throws Exception {
        assertPrivateField(NavigationBarController.class, "mNavigationBar");
        assertNotNull(NavigationBarController.class.getDeclaredMethod("doScreenLift", int.class));
        assertNotNull(
                NavigationBarController.class.getDeclaredMethod(
                        "updateSelectedApp", String.class, String.class));
        assertNotNull(NavigationBarController.class.getDeclaredMethod("updateTheme"));
        assertNotNull(NavigationBarController.class.getDeclaredMethod("release"));

        assertSplitView(NavigationBarMain.class, "mScreenUpItemView1", "mScreenUpItemView3");
        assertSplitView(NavigationBarSecond.class, "mScreenUpAirView", "mScreenUpSeatView");
    }

    @Test
    public void climateLifecycleAndLiftSeamsAreExact() throws Exception {
        assertEquals(
                int.class,
                ScreenLiftUtils.class.getDeclaredMethod("getScreenLiftState").getReturnType());
        assertTrue(
                Modifier.isStatic(
                        ScreenLiftUtils.class
                                .getDeclaredMethod("getScreenLiftState")
                                .getModifiers()));
        assertNotNull(AirActivity.class.getDeclaredMethod("onCreate", android.os.Bundle.class));
        assertNotNull(AirActivity.class.getDeclaredMethod("onResume"));
        assertNotNull(
                AirActivity.class.getDeclaredMethod("onNewIntent", android.content.Intent.class));
        assertNotNull(
                AirActivity.class.getDeclaredMethod(
                        "onConfigurationChanged", android.content.res.Configuration.class));
        assertNotNull(AirActivity.class.getDeclaredMethod("onDestroy"));
        assertNotNull(
                AirConditionFrontFragment.class.getDeclaredMethod(
                        "onCreateView",
                        android.view.LayoutInflater.class,
                        android.view.ViewGroup.class,
                        android.os.Bundle.class));
        assertNotNull(
                AirConditionFrontFragment.class.getDeclaredMethod(
                        "onConfigurationChanged", android.content.res.Configuration.class));
        assertNotNull(AirConditionFrontFragment.class.getDeclaredMethod("onDestroyView"));
    }

    private static void assertPrivateField(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        assertTrue(Modifier.isPrivate(field.getModifiers()));
        assertFalse(Modifier.isStatic(field.getModifiers()));
    }

    private static void assertSplitView(Class<?> type, String firstAction, String secondAction)
            throws Exception {
        Method initDown = type.getDeclaredMethod("initScreenDownViews");
        assertTrue(Modifier.isPrivate(initDown.getModifiers()));
        assertPrivateField(type, "mScreenId");
        assertPrivateField(type, "mScreenDownView");
        assertPrivateField(type, "mScreenDownRadioGroup");
        assertPrivateField(type, "mScreenUpHomeView");
        assertPrivateField(type, firstAction);
        assertPrivateField(type, secondAction);
        assertPrivateField(type, "mScreenUpAllAppView");
    }
}
