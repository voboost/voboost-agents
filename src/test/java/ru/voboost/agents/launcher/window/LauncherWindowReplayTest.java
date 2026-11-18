package ru.voboost.agents.launcher.window;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LauncherWindowReplayTest {
    static final class Record {}

    static class Container {
        final List<Object> children;

        Container(Object... children) {
            this.children = Arrays.asList(children);
        }

        protected int getChildCount() {
            return children.size();
        }

        protected Object getChildAt(int index) {
            return children.get(index);
        }
    }

    static final class Displays {
        final Object[] displays;

        Displays(Object... displays) {
            this.displays = displays;
        }

        public int size() {
            return displays.length;
        }

        public Object valueAt(int index) {
            return displays[index];
        }
    }

    static final class Supervisor {
        final Displays mActivityDisplays;

        Supervisor(Object... displays) {
            mActivityDisplays = new Displays(displays);
        }
    }

    static final class Service9 {
        final Supervisor mStackSupervisor;

        Service9(Object... displays) {
            mStackSupervisor = new Supervisor(displays);
        }
    }

    static final class Service11 {
        final Container mRootWindowContainer;

        Service11(Container root) {
            mRootWindowContainer = root;
        }
    }

    @Test
    void android9SnapshotsPreexistingRecordsAcrossDisplaysAndBackStack() throws Exception {
        Record visible = new Record();
        Record background = new Record();
        Record secondDisplay = new Record();
        Service9 service =
                new Service9(
                        new Container(new Container(new Container(background, visible))),
                        new Container(new Container(new Container(secondDisplay))));
        List<Object> result = LauncherWindowAgent.existingActivities(service, 28, Record.class);
        assertEquals(Arrays.asList(background, visible, secondDisplay), result);
        service.mStackSupervisor.mActivityDisplays.displays[0] = new Container();
        assertEquals(Arrays.asList(background, visible, secondDisplay), result);
    }

    @Test
    void android11FindsNestedTasksWithoutTreatingRecordsAsContainers() throws Exception {
        Record record = new Record();
        Service11 service =
                new Service11(
                        new Container(
                                new Container(
                                        new Container(new Container(record)), new Container())));
        assertEquals(
                Arrays.asList(record),
                LauncherWindowAgent.existingActivities(service, 30, Record.class));
    }

    @Test
    void invalidOrUnboundedTreeFailsClosed() {
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherWindowAgent.existingActivities(
                                new Service11(new Container((Object) null)), 30, Record.class);
                    }
                });
        Container tree = new Container();
        for (int index = 0; index < 18; index++) tree = new Container(tree);
        final Container deep = tree;
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        LauncherWindowAgent.existingActivities(
                                new Service11(deep), 30, Record.class);
                    }
                });
    }
}
