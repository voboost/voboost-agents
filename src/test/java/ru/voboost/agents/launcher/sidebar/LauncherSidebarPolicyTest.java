package ru.voboost.agents.launcher.sidebar;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LauncherSidebarPolicyTest {
    @Test
    void a11ExecutionSeamIsHandleAndNeverFallbackToScheduledUpdate() throws Exception {
        assertEquals(
                "updateMainNavigationBar",
                LauncherSidebarAgent.executionMethod(DispatchModel.class, 28, false).getName());
        assertEquals(
                "handleUpdateMainNavigationBar",
                LauncherSidebarAgent.executionMethod(DispatchModel.class, 30, false).getName());
        assertEquals(
                "handleUpdateSecondNavigationBar",
                LauncherSidebarAgent.executionMethod(DispatchModel.class, 30, true).getName());
        assertThrows(
                NoSuchMethodException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherSidebarAgent.executionMethod(A9OnlyModel.class, 30, false);
                    }
                });
        assertEquals(
                "com.qinggan.launcher.base.utils.AppUtils",
                LauncherSidebarAgent.appUtilsOwner(
                        "com.qinggan.launcher.navigation.INavigationBarController"));
    }

    private static final class DispatchModel {
        private void updateMainNavigationBar(String pkg, String act, boolean visible) {}

        private void updateSecondNavigationBar(String pkg, String act, boolean visible) {}

        private void handleUpdateMainNavigationBar(String pkg, String act, boolean visible) {}

        private void handleUpdateSecondNavigationBar(String pkg, String act, boolean visible) {}
    }

    private static final class A9OnlyModel {
        private void updateMainNavigationBar(String pkg, String act, boolean visible) {}
    }

    @Test
    void free603AndNxpBindTheirOwnSymbolicUtilityFamilies() {
        assertEquals(
                "com.qinggan.launcher.base.utils.AppUtils",
                LauncherSidebarAgent.appUtilsOwner(
                        "com.qinggan.mainlauncher.navigation.NavigationBar"));
        assertEquals(
                "com.qinggan.app.launcher.utils.AppUtils",
                LauncherSidebarAgent.appUtilsOwner(
                        "com.qinggan.app.launcher.navigation.NavigationBar"));
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    @Override
                    public void execute() {
                        LauncherSidebarAgent.appUtilsOwner("com.example.NavigationBar");
                    }
                });
    }

    @Test
    void disableRequiresRestartToRestoreCurrentVisualAndQueuedOemState() {
        LauncherSidebarAgent agent = new LauncherSidebarAgent();
        assertEquals(ru.voboost.agents.AgentStopMode.RESTART_PROCESS, agent.stopMode());
        agent.stop();
        agent.stop();
    }

    @Test
    void onlyKnownThirdPartyAndRaisedScreenCanShow() {
        assertTrue(LauncherSidebarPolicy.forceShow(true, 2));
        assertFalse(LauncherSidebarPolicy.forceShow(false, 2));
        assertFalse(LauncherSidebarPolicy.forceShow(true, null));
        assertFalse(LauncherSidebarPolicy.forceShow(true, 0));
        assertFalse(LauncherSidebarPolicy.forceShow(true, 1));
    }

    @Test
    void eitherMovingScreenKeepsOemDismissAndReplayOwnership() {
        assertTrue(LauncherSidebarPolicy.suppressDismiss(true, false, false));
        assertFalse(LauncherSidebarPolicy.suppressDismiss(true, true, false));
        assertFalse(LauncherSidebarPolicy.suppressDismiss(true, false, true));
        assertFalse(LauncherSidebarPolicy.suppressDismiss(true, true, true));
        assertFalse(LauncherSidebarPolicy.suppressDismiss(false, false, false));
    }

    @Test
    void topComponentRequiresBothPackageAndActivity() {
        assertEquals("app.pkg", LauncherSidebarPolicy.packageOf("app.pkg/.Main"));
        assertNull(LauncherSidebarPolicy.packageOf(null));
        assertNull(LauncherSidebarPolicy.packageOf("app.pkg"));
        assertNull(LauncherSidebarPolicy.packageOf("/Main"));
        assertNull(LauncherSidebarPolicy.packageOf("app.pkg/"));
    }

    @Test
    void systemAndUpdatedSystemPackagesAreExcluded() {
        assertTrue(LauncherPackageAdmission.thirdParty(0));
        assertFalse(LauncherPackageAdmission.thirdParty(1));
        assertFalse(LauncherPackageAdmission.thirdParty(128));
        assertFalse(LauncherPackageAdmission.thirdParty(129));
    }
}
