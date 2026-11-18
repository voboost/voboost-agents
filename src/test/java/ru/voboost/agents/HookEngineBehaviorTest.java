package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Member;
import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class HookEngineBehaviorTest {
    @Test
    void nativeBridgeReceivesAnAlreadyPreparedCallableCallbackAndOwnsTheReturnedBackup()
            throws Exception {
        final Method target = Fixture.class.getDeclaredMethod("value", int.class);
        final int[] calls = {0};
        HookEngine engine =
                new HookEngine(
                        "frontier-test",
                        new HookEngine.NativeBridge() {
                            @Override
                            public Method hook(
                                    Member member, Object callback, Method callbackMethod) {
                                calls[0]++;
                                assertEquals(target, member);
                                assertTrue(callback instanceof HookCallback);
                                assertEquals("invoke", callbackMethod.getName());
                                assertEquals(Object[].class, callbackMethod.getParameterTypes()[0]);
                                try {
                                    Object result =
                                            callbackMethod.invoke(
                                                    callback,
                                                    new Object[] {
                                                        new Object[] {
                                                            new Fixture(), Integer.valueOf(7)
                                                        }
                                                    });
                                    assertEquals("prepared", result);
                                } catch (ReflectiveOperationException failure) {
                                    throw new AssertionError(failure);
                                }
                                return target;
                            }

                            @Override
                            public boolean unhook(Member member) {
                                return true;
                            }
                        });
        HookHandle handle =
                engine.hook(
                        target,
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                param.setResult("prepared");
                            }
                        });
        assertTrue(handle.installed());
        assertEquals(1, calls[0]);
        handle.unhook();
        assertFalse(handle.installed());
    }

    @Test
    void successfulHookOwnsRetryableIdempotentNativeUnhook() throws Exception {
        RecordingBridge bridge = new RecordingBridge();
        HookEngine engine = new HookEngine("test", bridge);
        Method target = Fixture.class.getDeclaredMethod("value", int.class);

        HookHandle handle = engine.hook(target, new HookMethod() {});
        assertTrue(handle.installed());
        assertEquals(1, bridge.hooks);

        bridge.unhookAccepted = false;
        assertThrows(IllegalStateException.class, unhook(handle));
        assertTrue(handle.installed());
        bridge.unhookAccepted = true;
        handle.unhook();
        handle.unhook();
        assertFalse(handle.installed());
        assertEquals(2, bridge.unhooks);
    }

    @Test
    void missingTargetNullBackupAndBridgeFailureReturnUninstalledHandles() throws Exception {
        RecordingBridge bridge = new RecordingBridge();
        HookEngine engine = new HookEngine("test", bridge);
        Method target = Fixture.class.getDeclaredMethod("value", int.class);

        assertFalse(engine.hook(null, new HookMethod() {}).installed());
        bridge.returnBackup = false;
        assertFalse(engine.hook(target, new HookMethod() {}).installed());
        bridge.returnBackup = true;
        bridge.hookFailure = new IllegalStateException("native-hook-failure");
        assertFalse(engine.hook(target, new HookMethod() {}).installed());
    }

    @Test
    void replaceShortCircuitsTheOriginalThroughTheRealHookCallback() throws Throwable {
        RecordingBridge bridge = new RecordingBridge();
        HookEngine engine = new HookEngine("test", bridge);
        Method target = Fixture.class.getDeclaredMethod("value", int.class);
        HookHandle handle =
                engine.replace(
                        target,
                        new HookReplacer() {
                            @Override
                            public Object replace(HookParam param) {
                                return Integer.valueOf(param.<Integer>arg(0).intValue() + 10);
                            }
                        });

        Object result = bridge.callback.invoke(new Object[] {new Fixture(), Integer.valueOf(5)});

        assertEquals(Integer.valueOf(15), result);
        handle.unhook();
    }

    @Test
    void nativeUnhookExceptionRetainsInstalledAuthorityForRetry() throws Exception {
        RecordingBridge bridge = new RecordingBridge();
        HookEngine engine = new HookEngine("test", bridge);
        HookHandle handle =
                engine.hook(
                        Fixture.class.getDeclaredMethod("value", int.class), new HookMethod() {});
        bridge.unhookFailure = new AssertionError("native-unhook-failure");

        assertThrows(AssertionError.class, unhook(handle));
        assertTrue(handle.installed());
        bridge.unhookFailure = null;
        handle.unhook();
        assertFalse(handle.installed());
    }

    @Test
    void hostResolutionCoversPrimitiveReferenceArrayInheritedAndFailurePaths() throws Exception {
        HookEngine engine = new HookEngine("resolution-test", new RecordingBridge());
        assertNotNull(engine.method("java.lang.String", "substring", "int"));
        assertNotNull(engine.method("java.util.ArrayList", "wait", "long"));
        assertNull(engine.method("missing.Type", "method"));
        assertNull(engine.method("java.lang.String", "missingMethod"));
        assertNull(engine.method("java.lang.String", "substring", "missing.Type"));

        Method resolver =
                HookEngine.class.getDeclaredMethod(
                        "resolveParameterType", String.class, ClassLoader.class);
        resolver.setAccessible(true);
        String[] names = {
            "boolean", "byte", "char", "short", "int", "long", "float", "double", "void"
        };
        Class<?>[] types = {
            boolean.class,
            byte.class,
            char.class,
            short.class,
            int.class,
            long.class,
            float.class,
            double.class,
            void.class
        };
        for (int index = 0; index < names.length; index++) {
            assertEquals(
                    types[index],
                    resolver.invoke(null, names[index], ClassLoader.getSystemClassLoader()));
        }
        assertEquals(
                String.class,
                resolver.invoke(null, "java.lang.String", ClassLoader.getSystemClassLoader()));
        assertEquals(
                String[].class,
                resolver.invoke(null, "java.lang.String[]", ClassLoader.getSystemClassLoader()));
        assertEquals(
                int[].class, resolver.invoke(null, "int[]", ClassLoader.getSystemClassLoader()));

        Method descriptor = HookEngine.class.getDeclaredMethod("descriptorFor", Class.class);
        descriptor.setAccessible(true);
        assertEquals("Z", descriptor.invoke(null, boolean.class));
        assertEquals("B", descriptor.invoke(null, byte.class));
        assertEquals("C", descriptor.invoke(null, char.class));
        assertEquals("S", descriptor.invoke(null, short.class));
        assertEquals("I", descriptor.invoke(null, int.class));
        assertEquals("J", descriptor.invoke(null, long.class));
        assertEquals("F", descriptor.invoke(null, float.class));
        assertEquals("D", descriptor.invoke(null, double.class));
        assertEquals("Ljava/lang/String;", descriptor.invoke(null, String.class));
    }

    private static final class RecordingBridge implements HookEngine.NativeBridge {
        int hooks;
        int unhooks;
        boolean returnBackup = true;
        boolean unhookAccepted = true;
        RuntimeException hookFailure;
        Error unhookFailure;
        HookCallback callback;

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            hooks++;
            if (hookFailure != null) throw hookFailure;
            this.callback = (HookCallback) callback;
            return returnBackup ? (Method) target : null;
        }

        @Override
        public boolean unhook(Member target) {
            unhooks++;
            if (unhookFailure != null) throw unhookFailure;
            return unhookAccepted;
        }
    }

    private static Executable unhook(final HookHandle handle) {
        return new Executable() {
            @Override
            public void execute() {
                handle.unhook();
            }
        };
    }

    public static final class Fixture {
        public int value(int value) {
            return value;
        }
    }
}
