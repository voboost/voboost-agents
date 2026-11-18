package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentKeyboardResolvedProfileHarness;
import ru.voboost.agents.HookParam;
import ru.voboost.agents.keyboard.KeyboardConstants;
import ru.voboost.reflect.Reflect;

class KeyboardRuKeyDecisionTest {
    private static final Map<Integer, String> MAPPING = Collections.singletonMap(29, "й");

    @Test
    void keyDownIsHandledWithoutCommitOrLastKeyMutation() {
        KeyboardRuKeyDecision.Result result =
                KeyboardRuKeyDecision.resolve(MAPPING, 29, true, false, 0, false);

        assertTrue(result.handled);
        assertNull(result.commitText);
        assertFalse(result.updateLastKeyCode);
    }

    @Test
    void keyUpCommitsExactCaseAndUpdatesLastKey() {
        KeyboardRuKeyDecision.Result lower =
                KeyboardRuKeyDecision.resolve(MAPPING, 29, true, false, 0, true);
        KeyboardRuKeyDecision.Result upper =
                KeyboardRuKeyDecision.resolve(MAPPING, 29, true, true, 0, true);

        assertEquals("й", lower.commitText);
        assertEquals("Й", upper.commitText);
        assertTrue(lower.updateLastKeyCode);
        assertTrue(upper.updateLastKeyCode);
    }

    @Test
    void unmappedKeyPassesThroughStock() {
        KeyboardRuKeyDecision.Result result =
                KeyboardRuKeyDecision.resolve(MAPPING, 62, true, false, 0, true);

        assertFalse(result.handled);
        assertNull(result.commitText);
        assertFalse(result.updateLastKeyCode);
    }

    @Test
    void missingInputConnectionPassesThroughStock() {
        KeyboardRuKeyDecision.Result result =
                KeyboardRuKeyDecision.resolve(MAPPING, 29, false, false, 0, true);

        assertFalse(result.handled);
        assertNull(result.commitText);
        assertFalse(result.updateLastKeyCode);
    }

    @Test
    void precedingHardwareShiftUppercasesMappedLetter() {
        KeyboardRuKeyDecision.Result result =
                KeyboardRuKeyDecision.resolve(MAPPING, 29, true, false, 59, true);

        assertEquals("Й", result.commitText);
        assertTrue(result.updateLastKeyCode);
    }

    @Test
    void exactCallbackLeavesNullInputConnectionToStockMethod() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        FixtureProcessor processor = new FixtureProcessor();
        FixtureParam param =
                new FixtureParam(processor, null, new FixtureKeyEvent(29), false, true);

        agent.handleProcessKey(param);

        assertEquals(0, param.setResultCalls);
        assertEquals(0, processor.mLastKeyCode);
    }

    @Test
    void exactCallbackPreservesKeyDownAndKeyUpMutationBoundaries() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        FixtureProcessor processor = new FixtureProcessor();
        FixtureInputConnection connection = new FixtureInputConnection();
        FixtureParam keyDown =
                new FixtureParam(processor, connection, new FixtureKeyEvent(29), false, false);

        agent.handleProcessKey(keyDown);

        assertEquals(Boolean.TRUE, keyDown.result);
        assertEquals(1, connection.beforeCursorCalls);
        assertEquals(0, connection.commitCalls);
        assertEquals(0, processor.mLastKeyCode);

        FixtureParam keyUp =
                new FixtureParam(processor, connection, new FixtureKeyEvent(29), false, true);
        agent.handleProcessKey(keyUp);

        assertEquals(Boolean.TRUE, keyUp.result);
        assertEquals(2, connection.beforeCursorCalls);
        assertEquals(1, connection.commitCalls);
        assertEquals("й", connection.committed);
        assertEquals(1, connection.cursorAdvance);
        assertEquals(29, processor.mLastKeyCode);
    }

    @Test
    void exactCallbackCombinesSoftAndPriorHardwareShiftState() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        FixtureProcessor processor = new FixtureProcessor();
        FixtureInputConnection connection = new FixtureInputConnection();
        processor.mLastKeyCode = 59;

        agent.handleProcessKey(
                new FixtureParam(processor, connection, new FixtureKeyEvent(29), false, true));

        assertEquals("Й", connection.committed);
        assertEquals(29, processor.mLastKeyCode);

        connection.committed = null;
        agent.handleProcessKey(
                new FixtureParam(processor, connection, new FixtureKeyEvent(29), true, true));

        assertEquals("Й", connection.committed);
    }

    @Test
    void exactCallbackDoesNotQueryCursorForUnmappedStockPassThrough() throws Exception {
        KeyboardRuAgent agent = configuredAgent();
        FixtureProcessor processor = new FixtureProcessor();
        FixtureInputConnection connection = new FixtureInputConnection();
        FixtureParam param =
                new FixtureParam(processor, connection, new FixtureKeyEvent(62), false, true);

        agent.handleProcessKey(param);

        assertEquals(0, connection.beforeCursorCalls);
        assertEquals(0, connection.commitCalls);
        assertEquals(0, param.setResultCalls);
        assertEquals(0, processor.mLastKeyCode);
    }

    private static KeyboardRuAgent configuredAgent() throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        setAgentField(agent, "reflect", new Reflect());
        setAgentField(agent, "running", Boolean.TRUE);
        setAgentField(agent, "currentLayout", KeyboardConstants.LAYOUT_RU);
        setAgentField(agent, "qwertyToJcuken", MAPPING);
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put(
                "processor-last-key-code",
                AgentKeyboardResolvedProfileHarness.field(FixtureProcessor.class, "mLastKeyCode"));
        setAgentField(agent, "oemProfile", AgentKeyboardResolvedProfileHarness.russian(handles));
        return agent;
    }

    private static void setAgentField(KeyboardRuAgent agent, String name, Object value)
            throws Exception {
        java.lang.reflect.Field field = KeyboardRuAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(agent, value);
    }

    static final class FixtureProcessor {
        private int mLastKeyCode;
    }

    static final class FixtureInputConnection {
        String committed;
        int cursorAdvance;
        int commitCalls;
        int beforeCursorCalls;

        public CharSequence getTextBeforeCursor(int characters, int flags) {
            assertEquals(2, characters);
            assertEquals(0, flags);
            beforeCursorCalls++;
            return "";
        }

        public boolean commitText(CharSequence text, int advance) {
            committed = text.toString();
            cursorAdvance = advance;
            commitCalls++;
            return true;
        }
    }

    static final class FixtureKeyEvent {
        private final int keyCode;

        FixtureKeyEvent(int keyCode) {
            this.keyCode = keyCode;
        }

        public int getKeyCode() {
            return keyCode;
        }
    }

    static final class FixtureParam implements HookParam {
        private final Object receiver;
        private final Object[] arguments;
        Object result;
        int setResultCalls;
        Throwable throwable;

        FixtureParam(
                Object receiver,
                Object inputConnection,
                Object event,
                boolean upper,
                boolean commit) {
            this.receiver = receiver;
            this.arguments =
                    new Object[] {
                        receiver,
                        inputConnection,
                        event,
                        Boolean.valueOf(upper),
                        Boolean.valueOf(commit)
                    };
        }

        @Override
        public Object thiz() {
            return receiver;
        }

        @Override
        public Object[] args() {
            return arguments;
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object result) {
            this.result = result;
            setResultCalls++;
        }

        @Override
        public Throwable throwable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
        }

        @Override
        public Object invokeOriginal(Object... ignored) {
            throw new AssertionError("original invocation is not expected in the callback");
        }
    }
}
