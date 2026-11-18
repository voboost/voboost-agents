package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import com.qinggan.app.qgime.SecondImeIdentity;

import ru.voboost.agents.keyboard.KeyboardHostWait;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;

/**
 * review-0901 F3 negative boundary: the process/package identity pair is
 * load-bearing on the real production selector — a context whose process
 * name and application package DISAGREE with each other matches NEITHER
 * anyOf node of the keyboard catalog (each node requires package AND
 * process of the same build), so the public lifecycle must fail CLOSED
 * with exactly one terminal outcome and zero hook installs. Two leaves:
 *
 * <ol>
 *   <li>second-process Application (packageName com.qinggan.app.qgime.second)
 *       + PRIMARY process name override — as if the second package's code
 *       were driven from the primary process's socket;</li>
 *   <li>default primary Application + SECOND process name override — as if
 *       the primary package's code were driven with the second process's
 *       name.</li>
 * </ol>
 *
 * Both are real production paths (KeyboardRuAgent.startAsync →
 * KeyboardContractRuntime.select), no fake resolver, no private state.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = KeyboardRuSecondImeProcessApplication.class)
public class KeyboardRuSecondTargetIdentityBoundaryTest {

    /** Records install attempts; a fail-closed selection installs none. */
    private static final class RecordingHooks implements AgentFixtureContexts.Hooks {
        final AtomicInteger installAttempts = new AtomicInteger();

        @Override
        public java.lang.reflect.Method hook(
                java.lang.reflect.Member target,
                Object callback,
                java.lang.reflect.Method callbackMethod) {
            installAttempts.incrementAndGet();
            throw new IllegalStateException("hook-install-must-not-happen");
        }

        @Override
        public boolean unhook(java.lang.reflect.Member target) {
            return true;
        }
    }

    private static final class TerminalReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        volatile int readyCalls;
        volatile int failedCalls;
        volatile String reason;

        @Override
        public void ready(JSONObject d) {
            readyCalls++;
            terminal.countDown();
        }

        @Override
        public void failed(String why, JSONObject d) {
            failedCalls++;
            reason = why;
            terminal.countDown();
        }
    }

    private void assertFailsClosedOn(ProcessNameStrategy strategy) throws Exception {
        // Sanity of the discriminating identity under this application.
        String applicationPackage = RuntimeEnvironment.getApplication().getPackageName();
        String processName = strategy.processName();
        assertTrue("the negative pair must actually disagree",
                !applicationPackage.equals(processName));

        RecordingHooks hooks = new RecordingHooks();
        TerminalReadiness readiness = new TerminalReadiness();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardRuSecondTargetIdentityBoundaryTest.class.getClassLoader(),
                processName,
                hooks);
        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        assertTrue("public startAsync did not publish a terminal outcome",
                KeyboardHostWait.await(readiness.terminal, 20, TimeUnit.SECONDS));
        assertEquals(0, readiness.readyCalls);
        assertEquals(1, readiness.failedCalls);
        assertEquals("the exact production fail-closed reason",
                "keyboard-ru-contract-selection-failed", readiness.reason);
        assertEquals("a fail-closed selection installs no hooks", 0,
                hooks.installAttempts.get());
        handle.cancel();
    }

    private interface ProcessNameStrategy {
        String processName();
    }

    @Test
    public void secondApplicationWithPrimaryProcessNameFailsClosedWithZeroHooks()
            throws Exception {
        assertEquals(SecondImeIdentity.SECOND_APPLICATION_ID,
                RuntimeEnvironment.getApplication().getPackageName());
        assertFailsClosedOn(
                new ProcessNameStrategy() {
                    @Override
                    public String processName() {
                        return SecondImeIdentity.PRIMARY_APPLICATION_ID;
                    }
                });
    }

}
