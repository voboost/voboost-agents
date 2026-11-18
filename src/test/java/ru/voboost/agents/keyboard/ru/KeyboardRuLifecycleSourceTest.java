package ru.voboost.agents.keyboard.ru;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

class KeyboardRuLifecycleSourceTest {
    @Test
    void temporarilyAbsentLifecycleOwnerRetriesWithoutTerminalFailure() throws Exception {
        String source = source();
        int retry = source.indexOf("ctx.scheduler()");
        int pending =
                source.indexOf("KeyboardContractRuntime.ReadinessUnavailableException", retry);
        int decision = source.indexOf("AgentScheduler.Decision.RETRY", pending);
        int terminal = source.indexOf("keyboard-ru-contract-selection-failed", pending);
        assertTrue(retry >= 0 && pending > retry && decision > pending);
        assertTrue(
                terminal > decision, "temporary readiness must be handled before terminal faults");
    }

    @Test
    void everyInstalledHookIsGenerationFencedBeforeStateRelease() throws Exception {
        String source = source();
        int install = source.indexOf("hooker.hook((Method) method, fenced(callback))");
        int close = source.indexOf("callbackFence.close();", source.indexOf("public void stop()"));
        int drain = source.indexOf("callbackFence.drain();", close);
        int unhook = source.indexOf("AgentCleanup.unhookAllReverse(hooks);", drain);
        int release = source.indexOf("releaseResolvedState();", unhook);
        assertTrue(install >= 0);
        assertTrue(close >= 0 && drain > close && unhook > drain && release > unhook);
    }

    @Test
    void activationPublishesRunningOnlyAfterOpeningFullyInstalledFence() throws Exception {
        String source = source();
        int activation = source.indexOf("private void activate()");
        int install = source.indexOf("installHooks();", activation);
        int open = source.indexOf("callbackFence.open();", install);
        int running = source.indexOf("running = true;", open);
        assertTrue(activation >= 0 && install > activation && open > install && running > open);
    }

    @Test
    void delegateInternalTerminalFaultRevokesAdmissionBeforePublication() throws Exception {
        String source = source();
        int terminal = source.indexOf("private void failTerminalCallback");
        int claim = source.indexOf("if (!running || stopped) return;", terminal);
        int close = source.indexOf("callbackFence.close();", claim);
        int publish = source.indexOf("owner.reportTerminalFault", close);
        assertTrue(terminal >= 0 && claim > terminal && close > claim && publish > close);
    }

    private static String source() throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents/keyboard/ru/KeyboardRuAgent.java");
        if (!Files.isRegularFile(path)) path = Paths.get("agents").resolve(path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
