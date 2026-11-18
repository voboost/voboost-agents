package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Modifier;

import com.qinggan.app.launcher.BuildConfig;
import com.qinggan.launcher.base.allapp.AllAppDataManager;
import com.qinggan.launcher.base.utils.ConstUtils;

import org.junit.Test;

import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;
import ru.voboost.agents.AgentFixtureContractExecutor;

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
public class LauncherAppsCapabilityFixtureTest {
    @Test
    public void contractSelectsTheExactBaseAndSecondaryGridFamily() {
        LauncherAppsCapabilities capabilities = selectCapabilities();
        try {
            assertTrue(
                    "base".equals(BuildConfig.CAPABILITY_MODE)
                            || "complete".equals(BuildConfig.CAPABILITY_MODE)
                            || "partial".equals(BuildConfig.CAPABILITY_MODE));
            assertEquals(LauncherAppsContractSelector.MODERN, capabilities.contractId());
            assertTrue(capabilities.secondaryGrid());
            assertEquals("base-grid+secondary", capabilities.family());
        } finally {
            capabilities.close();
        }
    }

    @Test
    public void requiredMembersCarryExactDescriptorsAndModifiers() {
        LauncherAppsCapabilities capabilities = selectCapabilities();
        try {
            assertNotNull(capabilities.method("theme-color"));
            assertEquals(int.class, capabilities.method("theme-color").getReturnType());
            assertNotNull(capabilities.method("manager-load-data"));
            assertTrue(Modifier.isPrivate(capabilities.method("manager-load-data").getModifiers()));
            assertTrue(!Modifier.isStatic(capabilities.method("manager-load-data").getModifiers()));
            assertNotNull(capabilities.method("adapter-bind-erased-two"));
            assertTrue(capabilities.method("adapter-bind-erased-two").isBridge());
            assertTrue(capabilities.method("adapter-bind-erased-two").isSynthetic());
            assertEquals(ConstUtils.ALL_APPS, readConstant(capabilities, "constants-all-apps"));
            assertEquals(
                    ConstUtils.SECOND_ALL_APPS,
                    readConstant(capabilities, "constants-second-all-apps"));
        } finally {
            capabilities.close();
        }
    }

    private static LauncherAppsCapabilities selectCapabilities() {
        AgentContractExecutor executor =
                new AgentFixtureContractExecutor(
                        BuildConfig.APPLICATION_ID,
                        AllAppDataManager.class.getClassLoader(),
                        org.robolectric.RuntimeEnvironment.getApplication().getResources());
        AgentContractSelection selection =
                new AgentContractSelector()
                        .select("launcher-apps", executor, LauncherAppsContracts.catalog());
        if (!selection.isSelected()) {
            executor.close();
            throw new IllegalStateException(selection.reason());
        }
        AgentContractBinding binding = selection.bind(executor);
        return new LauncherAppsCapabilities(binding);
    }

    private static Object readConstant(LauncherAppsCapabilities capabilities, String key) {
        try {
            return capabilities.field(key).get(null);
        } catch (IllegalAccessException failure) {
            throw new AssertionError(failure);
        }
    }
}
