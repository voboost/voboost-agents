package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LauncherAppsAgentDetailsFatalTest {
    @Test
    void detailsFatalRemainsPrimaryAfterCleanupFailure() {
        ThreadDeath detailsFatal = new ThreadDeath();
        IllegalStateException cleanupFailure =
                new IllegalStateException("synthetic-cleanup-failure");

        ThreadDeath escaped =
                assertThrows(
                        ThreadDeath.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() {
                                LauncherAppsAgent.rethrowDetailsFatalAfterCleanup(
                                        detailsFatal, cleanupFailure);
                            }
                        });

        assertSame(detailsFatal, escaped);
        assertSame(cleanupFailure, escaped.getSuppressed()[0]);
    }
}
