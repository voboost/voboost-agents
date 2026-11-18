package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import android.content.res.Configuration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherWindowContractTest {
    public static class Process {}

    public static class A9 {
        void updateOverrideConfiguration() {}

        void setProcess(Process process) {}
    }

    public static class A11 {
        public void onConfigurationChanged(Configuration parent) {}

        void setProcess(Process process) {}
    }

    public static class WrongReturn {
        public boolean onConfigurationChanged(Configuration parent) {
            return true;
        }
    }

    public static class Atm {
        final Object mGlobalLock = new Object();
    }

    @Test
    void a11UsesActualWmGlobalLockAndNeverTheActivityServiceOrMapMonitor() throws Exception {
        Atm service = new Atm();
        assertSame(service.mGlobalLock, LauncherWindowAgent.configurationLock(service, 30));
        assertSame(service, LauncherWindowAgent.configurationLock(service, 28));
        assertThrows(
                NoSuchFieldException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherWindowAgent.configurationLock(new Object(), 30);
                    }
                });
    }

    @Test
    void a11UsesActualWmRequestedConfigurationAbiInsteadOfA9Names() throws Exception {
        LauncherWindowContract modern = LauncherWindowContract.forSdk(30);
        assertEquals("com.android.server.wm.ActivityRecord", modern.activityRecord);
        assertEquals("com.android.server.wm.WindowProcessController", modern.processRecord);
        assertEquals(
                A11.class.getDeclaredMethod("setProcess", Process.class),
                modern.resolveAttach(A11.class, Process.class));
        assertEquals("mAtmService", modern.serviceField);
        assertEquals("getRequestedOverrideConfiguration", modern.overrideMethod);
        assertEquals("onRequestedOverrideConfigurationChanged", modern.applyMethod);
        assertEquals(8, modern.infoArgument);
        assertEquals(
                A11.class.getDeclaredMethod("onConfigurationChanged", Configuration.class),
                modern.resolveUpdate(A11.class));
        assertThrows(
                NoSuchMethodException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherWindowContract.forSdk(30).resolveUpdate(A9.class);
                    }
                });
    }

    @Test
    void a9RetainsItsOriginalAbi() throws Exception {
        LauncherWindowContract legacy = LauncherWindowContract.forSdk(28);
        assertEquals("com.android.server.am.ActivityRecord", legacy.activityRecord);
        assertEquals("com.android.server.am.ProcessRecord", legacy.processRecord);
        assertEquals(
                A9.class.getDeclaredMethod("setProcess", Process.class),
                legacy.resolveAttach(A9.class, Process.class));
        assertEquals("service", legacy.serviceField);
        assertEquals("getOverrideConfiguration", legacy.overrideMethod);
        assertEquals("onOverrideConfigurationChanged", legacy.applyMethod);
        assertEquals(7, legacy.infoArgument);
        assertEquals(
                A9.class.getDeclaredMethod("updateOverrideConfiguration"),
                legacy.resolveUpdate(A9.class));
    }

    @Test
    void a11ConstructorRequiresFeaturePackageAndWmTypesAtExactPositions() {
        String[] observed = {
            "com.android.server.wm.ActivityTaskManagerService",
            "com.android.server.wm.WindowProcessController",
            "int",
            "int",
            "java.lang.String",
            "java.lang.String",
            "android.content.Intent",
            "java.lang.String",
            "android.content.pm.ActivityInfo",
            "android.content.res.Configuration",
            "com.android.server.wm.ActivityRecord",
            "java.lang.String",
            "int",
            "boolean",
            "boolean",
            "com.android.server.wm.ActivityStackSupervisor",
            "android.app.ActivityOptions",
            "com.android.server.wm.ActivityRecord"
        };
        LauncherWindowContract modern = LauncherWindowContract.forSdk(30);
        assertTrue(modern.matchesConstructor(observed));
        assertFalse(LauncherWindowContract.forSdk(28).matchesConstructor(observed));
        observed[5] = "android.content.Intent";
        assertFalse(modern.matchesConstructor(observed));
        observed[5] = "java.lang.String";
        observed[1] = "com.android.server.am.ProcessRecord";
        assertFalse(modern.matchesConstructor(observed));
    }

    @Test
    void unknownSdkAndInvalidUpdateShapeFailClosed() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherWindowContract.forSdk(29);
                    }
                });
        assertThrows(
                NoSuchMethodException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherWindowContract.forSdk(30).resolveUpdate(WrongReturn.class);
                    }
                });
    }
}
