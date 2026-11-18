package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.HookHandle;

class LauncherWindowStopTest {
    public static final class Info {
        public int screenOrientation;
    }

    public static final class Activity {
        public final Info info = new Info();
        public final Object mWindowContainerController = new Object();
        int requested;
        int restores;
        boolean rejectRestore;

        public int getRequestedOrientation() {
            return requested;
        }

        public void setRequestedOrientation(int value) {
            if (rejectRestore) throw new IllegalStateException("restore rejected");
            requested = value;
            restores++;
        }
    }

    @Test
    void silentUnhookFailureRetainsHandleAndStillUndoesOrientation() throws Exception {
        Fixture fixture = new Fixture();
        fixture.handle.silentFailure = true;
        assertThrows(IllegalStateException.class, stopping(fixture.agent));
        assertEquals(1, fixture.handles.size());
        assertEquals(1, fixture.activity.requested);
        assertEquals(1, fixture.activity.info.screenOrientation);
        assertTrue(fixture.orientations.isEmpty());
        fixture.handle.silentFailure = false;
        fixture.agent.stop();
        assertTrue(fixture.handles.isEmpty());
        assertEquals(1, fixture.activity.restores);
        assertEquals(2, fixture.handle.calls);
    }

    @Test
    void throwingUnhookDoesNotSkipOwnedUndoOrRemainingHandles() throws Exception {
        Fixture fixture = new Fixture();
        fixture.handle.throwFailure = true;
        Handle removable = new Handle();
        fixture.handles.add(0, removable);
        assertThrows(IllegalStateException.class, stopping(fixture.agent));
        assertFalse(removable.installed());
        assertEquals(1, fixture.handles.size());
        assertSame(fixture.handle, fixture.handles.get(0));
        assertEquals(1, fixture.activity.requested);
        fixture.handle.throwFailure = false;
        fixture.agent.stop();
        assertTrue(fixture.handles.isEmpty());
    }

    @Test
    void failedUndoRetainsStateForRetryAfterHooksHaveBeenRemoved() throws Exception {
        Fixture fixture = new Fixture();
        fixture.activity.rejectRestore = true;
        assertThrows(IllegalStateException.class, stopping(fixture.agent));
        assertTrue(fixture.handles.isEmpty());
        assertEquals(1, fixture.orientations.size());
        fixture.activity.rejectRestore = false;
        fixture.agent.stop();
        assertEquals(1, fixture.activity.requested);
        assertTrue(fixture.orientations.isEmpty());
    }

    @Test
    void cleanupWithoutAnyActivityCannotReportSuccessForInstalledHandle() throws Exception {
        LauncherWindowAgent agent = new LauncherWindowAgent();
        Handle handle = new Handle();
        handle.silentFailure = true;
        handles(agent).add(handle);
        assertThrows(IllegalStateException.class, stopping(agent));
        assertSame(handle, handles(agent).get(0));
        handle.silentFailure = false;
        agent.stop();
        assertTrue(handles(agent).isEmpty());
    }

    @Test
    void foreignOrientationIsNotOverwrittenOnDisable() throws Exception {
        Fixture fixture = new Fixture();
        fixture.activity.requested = 8;
        fixture.activity.info.screenOrientation = 8;
        fixture.agent.stop();
        assertEquals(8, fixture.activity.requested);
        assertEquals(8, fixture.activity.info.screenOrientation);
        assertEquals(0, fixture.activity.restores);
    }

    private static Executable stopping(final LauncherWindowAgent agent) {
        return new Executable() {
            @Override
            public void execute() {
                agent.stop();
            }
        };
    }

    private static final class Handle implements HookHandle {
        boolean installed = true;
        boolean silentFailure;
        boolean throwFailure;
        int calls;

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            calls++;
            if (throwFailure) throw new IllegalStateException("native unhook rejected");
            if (!silentFailure) installed = false;
        }
    }

    private static final class Fixture {
        final LauncherWindowAgent agent = new LauncherWindowAgent();
        final Activity activity = new Activity();
        final Handle handle = new Handle();
        final List<HookHandle> handles;
        final Map<Object, LauncherWindowAgent.Orientation> orientations;

        @SuppressWarnings("unchecked")
        Fixture() throws Exception {
            handles = handles(agent);
            handles.add(handle);
            orientations =
                    (Map<Object, LauncherWindowAgent.Orientation>) get(agent, "orientations");
            orientations.put(activity, new LauncherWindowAgent.Orientation(1, activity.info));
            set(agent, "contract", LauncherWindowContract.forSdk(28));
            set(agent, "amOwner", new Object());
            set(agent, "activityInfo", Activity.class.getField("info"));
            set(agent, "infoOrientation", Info.class.getField("screenOrientation"));
            set(agent, "windowController", Activity.class.getField("mWindowContainerController"));
            set(
                    agent,
                    "getRequestedOrientation",
                    Activity.class.getMethod("getRequestedOrientation"));
            set(
                    agent,
                    "setRequestedOrientation",
                    Activity.class.getMethod("setRequestedOrientation", int.class));
        }
    }

    @SuppressWarnings("unchecked")
    private static List<HookHandle> handles(LauncherWindowAgent agent) throws Exception {
        return (List<HookHandle>) get(agent, "hooks");
    }

    private static Object get(Object owner, String name) throws Exception {
        Field field = LauncherWindowAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void set(Object owner, String name, Object value) throws Exception {
        Field field = LauncherWindowAgent.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }
}
