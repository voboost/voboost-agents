package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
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
 * review-0901 F3 negative boundary, mirror leaf of
 * {@link KeyboardRuSecondTargetIdentityBoundaryTest}: the DEFAULT
 * (primary-application) Robolectric Application driven with the SECOND
 * process name. The package (primary) and the process (second) disagree,
 * so neither anyOf node of the real production catalog matches and the
 * public lifecycle fails CLOSED with exactly one terminal outcome, the
 * exact production reason and zero hook installs — through the real
 * selection path only.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuPrimaryTargetIdentityBoundaryTest {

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

    @Test
    public void primaryApplicationWithSecondProcessNameFailsClosedWithZeroHooks()
            throws Exception {
        String applicationPackage = RuntimeEnvironment.getApplication().getPackageName();
        assertNotEquals("the negative pair must actually disagree",
                applicationPackage, SecondImeIdentity.SECOND_APPLICATION_ID);

        RecordingHooks hooks = new RecordingHooks();
        TerminalReadiness readiness = new TerminalReadiness();
        KeyboardRuAgent agent = new KeyboardRuAgent();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardRuPrimaryTargetIdentityBoundaryTest.class.getClassLoader(),
                SecondImeIdentity.SECOND_APPLICATION_ID,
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
}
