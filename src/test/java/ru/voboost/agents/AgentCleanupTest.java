package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class AgentCleanupTest {
    public static String target(String value) {
        return value;
    }

    @Test
    void failedHandlesRemainOwnedWhileSuccessfulHandlesAreRemoved() {
        RetryHook retry = new RetryHook(true);
        RetryHook success = new RetryHook(false);
        final List<HookHandle> handles = new ArrayList<>(Arrays.asList(retry, success));

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentCleanup.unhookAllReverse(handles);
                    }
                });

        assertEquals(1, handles.size());
        assertTrue(handles.get(0) == retry);
        AgentCleanup.unhookAllReverse(handles);
        assertTrue(handles.isEmpty());
        assertEquals(2, retry.attempts);
    }

    @Test
    void nativeFalseRetainsInstalledHandleUntilAProvenRetry() throws Exception {
        final boolean[] allowUnhook = {false};
        final int[] attempts = {0};
        final Method target = AgentCleanupTest.class.getMethod("target", String.class);
        HookEngine.NativeBridge bridge =
                new HookEngine.NativeBridge() {
                    @Override
                    public Method hook(Member ignored, Object callback, Method callbackMethod) {
                        return target;
                    }

                    @Override
                    public boolean unhook(Member ignored) {
                        attempts[0]++;
                        return allowUnhook[0];
                    }
                };
        HookHandle handle = new HookEngine("test", bridge).hook(target, new HookMethod() {});
        List<HookHandle> handles = new ArrayList<>(Arrays.asList(handle));

        assertTrue(handle.installed());
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        AgentCleanup.unhookAllReverse(handles);
                    }
                });
        assertTrue(handle.installed());
        assertEquals(1, handles.size());

        allowUnhook[0] = true;
        AgentCleanup.unhookAllReverse(handles);
        assertTrue(!handle.installed());
        assertTrue(handles.isEmpty());
        assertEquals(2, attempts[0]);
    }

    private static final class RetryHook implements HookHandle {
        boolean installed = true;
        boolean failFirst;
        int attempts;

        RetryHook(boolean failFirst) {
            this.failFirst = failFirst;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            attempts++;
            if (failFirst) {
                failFirst = false;
                throw new IllegalStateException("synthetic-cleanup-failure");
            }
            installed = false;
        }
    }
}
