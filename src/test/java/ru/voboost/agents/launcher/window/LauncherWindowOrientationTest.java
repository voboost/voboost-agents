package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;

import org.junit.jupiter.api.Test;

class LauncherWindowOrientationTest {
    public static final class Info {
        public int screenOrientation;
        public String label;

        public Info(int orientation, String label) {
            screenOrientation = orientation;
            this.label = label;
        }

        public Info(Info source) {
            screenOrientation = source.screenOrientation;
            label = source.label;
        }
    }

    @Test
    void constructorArgumentCopyNeverMutatesSharedPackageManagerInfo() throws Exception {
        Info source = new Info(1, "unchanged application metadata");
        Info copy =
                (Info)
                        LauncherWindowAgent.landscapeCopy(
                                source,
                                Info.class.getConstructor(Info.class),
                                Info.class.getField("screenOrientation"));
        assertNotSame(source, copy);
        assertEquals(1, source.screenOrientation);
        assertEquals(0, copy.screenOrientation);
        assertEquals(source.label, copy.label);
    }

    @Test
    void coldStartOwnershipRestoresEvenBeforeFirstConfigurationCallback() {
        LauncherWindowAgent.Orientation state =
                new LauncherWindowAgent.Orientation(1, new Object());
        assertTrue(state.mayRestore(0));
        assertEquals(1, state.latestRequest);
        assertFalse(state.mayRestore(1));
    }

    @Test
    void dynamicRequestsRestoreLatestAppIntentAndRespectForeignOrientation() {
        LauncherWindowAgent.Orientation state = new LauncherWindowAgent.Orientation(1, null);
        assertFalse(state.mayRestore(0));
        state.requested(2);
        state.requested(8);
        assertEquals(8, state.latestRequest);
        assertTrue(state.mayRestore(0));
        assertFalse(state.mayRestore(2));
        assertFalse(state.mayRestore(8));
    }

    @Test
    void stopRestoresOnlyOwnPrivateInfoProperty() throws Exception {
        Info original = new Info(1, "original");
        Info copy = new Info(0, "copy");
        Field orientation = Info.class.getField("screenOrientation");
        LauncherWindowAgent.Orientation state = new LauncherWindowAgent.Orientation(1, copy);
        LauncherWindowAgent.restoreInfo(original, state, orientation);
        assertEquals(0, copy.screenOrientation);
        LauncherWindowAgent.restoreInfo(copy, state, orientation);
        assertEquals(1, copy.screenOrientation);
        assertEquals(1, original.screenOrientation);
        copy.screenOrientation = 8;
        LauncherWindowAgent.restoreInfo(copy, state, orientation);
        assertEquals(8, copy.screenOrientation);
    }
}
