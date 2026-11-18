package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class LauncherAppsInitialOrderCaptureTest {
    @Test
    void existingPersistedOrderIsUsedByteForByteWithoutProbe() throws Throwable {
        final AtomicInteger probes = new AtomicInteger();
        LauncherAppsOrder result =
                new LauncherAppsInitialOrderCapture()
                        .capture(
                                "A,A,B",
                                new LauncherAppsInitialOrderCapture.PassthroughProbe() {
                                    @Override
                                    public List<String> loadPassthroughAndReadObservedTokens() {
                                        probes.incrementAndGet();
                                        return Arrays.asList("wrong");
                                    }
                                });

        assertEquals("A,A,B", result.csv());
        assertEquals(0, probes.get());
    }

    @Test
    void absentOrderComesOnlyFromObservedPassthroughOemLoad() throws Throwable {
        LauncherAppsOrder result =
                new LauncherAppsInitialOrderCapture()
                        .capture(
                                null,
                                new LauncherAppsInitialOrderCapture.PassthroughProbe() {
                                    @Override
                                    public List<String> loadPassthroughAndReadObservedTokens() {
                                        return Arrays.asList("OEM-Z", "OEM-A", "OEM-A");
                                    }
                                });

        assertEquals(Arrays.asList("OEM-Z", "OEM-A", "OEM-A"), result.tokens());
    }
}
