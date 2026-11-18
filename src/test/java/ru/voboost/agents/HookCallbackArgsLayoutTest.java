package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

/**
 * The LSPlant raw-args layout differs for static targets across builds: some
 * prepend a null this-slot, some pass arguments directly. HookCallback must
 * normalize both into the documented [this, args...] shape, or the backup
 * invocation throws "Wrong number of arguments" (observed on the 6.0.3
 * vehicle: static generateApp(String,int) reached the hook as a 2-element
 * array, the unconditional this-strip left 1 argument, and the whole
 * launcher bootstrap failed).
 */
final class HookCallbackArgsLayoutTest {
    private static void feed(HookCallback callback, Object[] raw) throws Throwable {
        callback.invoke(raw);
    }

    private static class Recorder extends HookMethod {
        Object seenThis;
        Object[] seenArgs;
        Object[] passedBack;

        @Override
        protected void before(HookParam param) {
            seenThis = param.thiz();
            seenArgs = param.args().clone();
        }

        @Override
        protected void after(HookParam param) {
            try {
                passedBack = param.args().clone();
            } catch (Throwable ignored) {
                passedBack = null;
            }
        }
    }

    static Object staticTwoArgs(String a, Integer b) {
        return a + b;
    }

    Object instanceOneArg(String a) {
        return a;
    }

    @Test
    void staticHookWithoutThisSlotGetsNormalizedReceiver() throws Throwable {
        Method target =
                HookCallbackArgsLayoutTest.class.getDeclaredMethod(
                        "staticTwoArgs", String.class, Integer.class);
        HookCallback callback = new HookCallback(new HookMethod() {});
        callback.setBackup(target);

        Object result = feedAndReturn(callback, new Object[] {"pkg", 7});

        assertEquals("pkg7", result);
    }

    @Test
    void staticHookWithNullThisSlotStillWorks() throws Throwable {
        Method target =
                HookCallbackArgsLayoutTest.class.getDeclaredMethod(
                        "staticTwoArgs", String.class, Integer.class);
        HookCallback callback = new HookCallback(new HookMethod() {});
        callback.setBackup(target);

        Object result = feedAndReturn(callback, new Object[] {null, "pkg", 7});

        assertEquals("pkg7", result);
    }

    @Test
    void instanceHookKeepsReceiverAndArgs() throws Throwable {
        Method target =
                HookCallbackArgsLayoutTest.class.getDeclaredMethod("instanceOneArg", String.class);
        HookCallback callback = new HookCallback(new HookMethod() {});
        callback.setBackup(target);
        HookCallbackArgsLayoutTest receiver = new HookCallbackArgsLayoutTest();

        Object result = callback.invoke(new Object[] {receiver, "x"});

        assertEquals("x", result);
    }

    @Test
    void beforeSeesNormalizedShapeForStaticWithoutThisSlot() throws Throwable {
        Method target =
                HookCallbackArgsLayoutTest.class.getDeclaredMethod(
                        "staticTwoArgs", String.class, Integer.class);
        Recorder recorder = new Recorder();
        HookCallback callback = new HookCallback(recorder);
        callback.setBackup(target);

        feedAndReturn(callback, new Object[] {"pkg", 7});

        assertNull(recorder.seenThis);
        assertArrayEquals(new Object[] {null, "pkg", 7}, recorder.seenArgs);
    }

    private static Object feedAndReturn(HookCallback callback, Object[] raw) throws Throwable {
        return callback.invoke(raw);
    }
}
