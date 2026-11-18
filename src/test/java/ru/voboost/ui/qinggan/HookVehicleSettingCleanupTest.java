package ru.voboost.ui.qinggan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;

final class HookVehicleSettingCleanupTest {
    @Test
    void failedNativeUnhookRemainsOwnedAndIsRetriedByTheNextClose() throws Exception {
        Constructor<HookVehicleSetting> constructor =
                HookVehicleSetting.class.getDeclaredConstructor(HookEngine.class);
        constructor.setAccessible(true);
        final HookVehicleSetting surface = constructor.newInstance((Object) null);
        Field field = HookVehicleSetting.class.getDeclaredField("hooks");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<HookHandle> handles = (List<HookHandle>) field.get(surface);
        RetryHook failed = new RetryHook(true);
        RetryHook healthy = new RetryHook(false);
        handles.add(failed);
        handles.add(healthy);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        surface.close();
                    }
                });
        assertEquals(1, handles.size());
        assertEquals(failed, handles.get(0));
        surface.close();
        assertEquals(0, handles.size());
        assertEquals(2, failed.attempts);
        assertEquals(1, healthy.attempts);
    }

    private static final class RetryHook implements HookHandle {
        private boolean installed = true;
        private final boolean failFirst;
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
            if (failFirst && attempts == 1) {
                throw new IllegalStateException("native-unhook-rejected");
            }
            installed = false;
        }
    }
}
