package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsValueObjectsTest {
    @Test
    void descriptorIdentityAndConstructorValidateEveryFieldIndependently() {
        LauncherAppsInstalledAppDescriptor value = descriptor("pkg", "pkg/.Main", "App", 1);
        assertEquals("pkg", value.packageName());
        assertEquals("pkg/.Main", value.componentName());
        assertEquals("App", value.label());
        assertEquals(1L, value.lastUpdateTime());
        assertEquals(value, value);
        assertEquals(value, descriptor("pkg", "pkg/.Main", "App", 1));
        assertNotEquals(value, null);
        assertNotEquals(value, "other");
        assertNotEquals(value, descriptor("other", "pkg/.Main", "App", 1));
        assertNotEquals(value, descriptor("pkg", "other/.Main", "App", 1));
        assertNotEquals(value, descriptor("pkg", "pkg/.Main", "Other", 1));
        assertNotEquals(value, descriptor("pkg", "pkg/.Main", "App", 2));
        assertEquals(value.hashCode(), descriptor("pkg", "pkg/.Main", "App", 1).hashCode());
        assertDescriptorRejected(null, "c", "l", 0);
        assertDescriptorRejected("", "c", "l", 0);
        assertDescriptorRejected("p", null, "l", 0);
        assertDescriptorRejected("p", "", "l", 0);
        assertDescriptorRejected("p", "c", null, 0);
        assertDescriptorRejected("p", "c", "", 0);
        assertDescriptorRejected("p", "c", "l", -1);
    }

    @Test
    void bucketIdentityValidatesAccountPreferenceAndScreenIndependently() {
        LauncherAppsBucketKey value = new LauncherAppsBucketKey("guest", "all_apps", 0);
        assertEquals("guest", value.accountId());
        assertEquals("all_apps", value.preferenceKey());
        assertEquals(0, value.screenId());
        assertEquals(value, value);
        assertEquals(value, new LauncherAppsBucketKey("guest", "all_apps", 0));
        assertNotEquals(value, null);
        assertNotEquals(value, "other");
        assertNotEquals(value, new LauncherAppsBucketKey("user", "all_apps", 0));
        assertNotEquals(value, new LauncherAppsBucketKey("guest", "second", 0));
        assertNotEquals(value, new LauncherAppsBucketKey("guest", "all_apps", 1));
        assertEquals(
                value.hashCode(), new LauncherAppsBucketKey("guest", "all_apps", 0).hashCode());
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsBucketKey("guest", null, 0);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsBucketKey("guest", "", 0);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        new LauncherAppsBucketKey("guest", "all_apps", -1);
                    }
                });
    }

    private static LauncherAppsInstalledAppDescriptor descriptor(
            String packageName, String component, String label, long updated) {
        return new LauncherAppsInstalledAppDescriptor(packageName, component, label, updated);
    }

    private static void assertDescriptorRejected(
            final String packageName,
            final String component,
            final String label,
            final long updated) {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        descriptor(packageName, component, label, updated);
                    }
                });
    }
}
