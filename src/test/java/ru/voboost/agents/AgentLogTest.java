package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link AgentLog}'s level constants and "never throws" contract.
 *
 * <p>{@link AgentLog#log(long, int, String, String)} is a {@code native} method
 * registered by the implant's JNI bridge at injection time (before
 * {@code AgentEntry.init}). On a plain JVM with no implant the native binding is
 * absent, so the underlying call raises {@link UnsatisfiedLinkError}. The public
 * sugar methods ({@link AgentLog#error}/{@link AgentLog#info}/{@link AgentLog#debug}) wrap the
 * call in {@code try { log(...) } catch (Throwable ignored) {}}, so logging
 * never crashes an agent. These tests pin both halves:
 *
 * <ul>
 *   <li>The four level constants match the whole stack (Kotlin Logger, JS logger,
 *       Rust log.rs): NONE=0, ERROR=1, INFO=2, DEBUG=3 (higher int = more verbose).
 *   <li>The sugar methods do not propagate any {@link Throwable}, including the
 *       {@link UnsatisfiedLinkError} seen on a plain JVM, and accept null/empty
 *       source strings without crashing.
 * </ul>
 *
 * <p>No lambdas: the android.jar bootstrap / java-8 target convention used
 * across :agents and :reflect forbids them in Java sources.
 */
class AgentLogTest {

    @Test
    void noneLevelIsZero() {
        assertEquals(0, AgentLog.NONE);
    }

    @Test
    void errorLevelIsOne() {
        assertEquals(1, AgentLog.ERROR);
    }

    @Test
    void infoLevelIsTwo() {
        assertEquals(2, AgentLog.INFO);
    }

    @Test
    void debugLevelIsThree() {
        assertEquals(3, AgentLog.DEBUG);
    }

    @Test
    void levelsAreOrderedByVerbosity() {
        // Higher int = more verbose (NONE < ERROR < INFO < DEBUG). This ordering
        // is what the daemon's level gating relies on.
        assertTrue(AgentLog.NONE < AgentLog.ERROR);
        assertTrue(AgentLog.ERROR < AgentLog.INFO);
        assertTrue(AgentLog.INFO < AgentLog.DEBUG);
    }

    @Test
    void errorDoesNotThrowWithoutNativeBinding() {
        // On a plain JVM log() raises UnsatisfiedLinkError; the sugar method
        // must swallow it. If it propagated, this test would error out.
        AgentLog.error("test-source", "error message");
    }

    @Test
    void infoDoesNotThrowWithoutNativeBinding() {
        AgentLog.info("test-source", "info message");
    }

    @Test
    void debugDoesNotThrowWithoutNativeBinding() {
        AgentLog.debug("test-source", "debug message");
    }

    @Test
    void errorAcceptsNullSource() {
        AgentLog.error(null, "message with null source");
    }

    @Test
    void infoAcceptsEmptySource() {
        AgentLog.info("", "message with empty source");
    }

    @Test
    void debugAcceptsNullMessage() {
        AgentLog.debug("test-source", null);
    }

    @Test
    void allLevelsAcceptNullSourceAndMessage() {
        // Belt-and-suspenders: the native binding would forward these verbatim;
        // here we only assert the sugar path does not throw on nulls.
        AgentLog.error(null, null);
        AgentLog.info(null, null);
        AgentLog.debug(null, null);
    }
}
