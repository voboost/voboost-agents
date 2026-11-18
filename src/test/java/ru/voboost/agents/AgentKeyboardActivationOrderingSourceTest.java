package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

class AgentKeyboardActivationOrderingSourceTest {
    @Test
    void keyboardEnPublishesRunningOnlyAfterOpeningFullyInstalledFence() throws Exception {
        assertActivationOrdering("keyboard/en/KeyboardEnAgent.java", true);
    }

    @Test
    void keyboardRuPublishesRunningOnlyAfterOpeningFullyInstalledFence() throws Exception {
        assertActivationOrdering("keyboard/ru/KeyboardRuAgent.java", true);
    }

    @Test
    void keyboardRuDrainsCallbacksBeforeRemovingHooksOnStop() throws Exception {
        assertStopOrdering("keyboard/ru/KeyboardRuAgent.java");
    }

    @Test
    void keyboardEnDrainsCallbacksBeforeRemovingHooksOnStop() throws Exception {
        assertStopOrdering("keyboard/en/KeyboardEnAgent.java");
    }

    @Test
    void keyboardEnActivationRollbackPreservesPrimaryFailureAndCleanupAuthority() throws Exception {
        String source = source("keyboard/en/KeyboardEnAgent.java");
        int activation = source.indexOf("private void activate()");
        int failure = source.indexOf("} catch (Throwable failure)", activation);
        int cleanupFailure = source.indexOf("} catch (Throwable cleanupFailure)", failure);
        int aggregate =
                source.indexOf(
                        "failure = aggregateActivationFailure(failure, cleanupFailure);",
                        cleanupFailure);
        int incomplete = source.indexOf("cleanupComplete = false;", aggregate);
        int rethrow = source.indexOf("throw failure;", incomplete);

        assertTrue(
                activation >= 0
                        && failure > activation
                        && cleanupFailure > failure
                        && aggregate > cleanupFailure
                        && incomplete > aggregate
                        && rethrow > incomplete);
    }

    private static void assertStopOrdering(String relativePath) throws Exception {
        String source = source(relativePath);
        int stop = source.indexOf("public void stop()");
        int close = source.indexOf("callbackFence.close();", stop);
        int drain = source.indexOf("callbackFence.drain();", close);
        int unhook = source.indexOf("AgentCleanup.unhookAllReverse(hooks);", drain);

        assertTrue(stop >= 0 && close > stop && drain > close && unhook > drain);
    }

    private static void assertActivationOrdering(String relativePath, boolean drainBeforeUnhook)
            throws Exception {
        String source = source(relativePath);
        int activation = source.indexOf("private void activate()");
        int install = source.indexOf("installHooks();", activation);
        int open = source.indexOf("callbackFence.open();", install);
        int running = source.indexOf("running = true;", open);
        int failure = source.indexOf("} catch (Throwable failure)", running);
        int close = source.indexOf("callbackFence.close();", failure);
        int drain = source.indexOf("callbackFence.drain();", close);
        int unhook = source.indexOf("AgentCleanup.unhookAllReverse(hooks);", close);

        assertTrue(activation >= 0 && install > activation && open > install && running > open);
        assertTrue(failure > running && close > failure && drain > close && unhook > close);
        assertTrue(drainBeforeUnhook ? unhook > drain : drain > unhook);
    }

    private static String source(String relativePath) throws Exception {
        Path path = Paths.get("src/main/java/ru/voboost/agents").resolve(relativePath);
        if (!Files.isRegularFile(path)) {
            path = Paths.get("agents/src/main/java/ru/voboost/agents").resolve(relativePath);
        }
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
