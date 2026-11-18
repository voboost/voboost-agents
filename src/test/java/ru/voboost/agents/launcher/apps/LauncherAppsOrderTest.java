package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherAppsOrderTest {
    @Test
    void parseVisibleAndDefensiveCopyPreserveExactOrderAndDuplicateTokens() {
        LauncherAppsOrder parsed = LauncherAppsOrder.parse("A,A,B");
        assertEquals(Arrays.asList("A", "A", "B"), parsed.tokens());
        assertEquals("A,A,B", parsed.csv());
        assertTrue(LauncherAppsOrder.visible(Collections.<String>emptyList()).tokens().isEmpty());
        ArrayList<String> mutable = new ArrayList<>(Arrays.asList("X", "Y"));
        LauncherAppsOrder copied = LauncherAppsOrder.of(mutable);
        mutable.clear();
        assertEquals("X,Y", copied.csv());
        assertThrows(
                UnsupportedOperationException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        copied.tokens().clear();
                    }
                });
    }

    @Test
    void everyMalformedBaseVisibleAndTokenShapeIsRejected() {
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsOrder.parse(null);
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsOrder.parse("");
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsOrder.of(null);
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsOrder.of(Collections.<String>emptyList());
                    }
                });
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsOrder.visible(null);
                    }
                });
        for (String token : new String[] {null, "", "bad,token", "bad\ncontrol"}) {
            assertRejected(
                    new Executable() {
                        @Override
                        public void execute() {
                            LauncherAppsOrder.of(Collections.singletonList(token));
                        }
                    });
        }
        assertRejected(
                new Executable() {
                    @Override
                    public void execute() {
                        LauncherAppsOrder.parse("A,");
                    }
                });
    }

    private static void assertRejected(Executable executable) {
        assertThrows(IllegalArgumentException.class, executable);
    }
}
