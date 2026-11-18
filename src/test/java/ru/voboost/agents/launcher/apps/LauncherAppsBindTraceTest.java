package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import ru.voboost.agents.AgentCallbackFence;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

class LauncherAppsBindTraceTest {
    private static LauncherAppsBindTrace.Sink sink(final List<LauncherAppsBindTrace.Frame> events) {
        return new LauncherAppsBindTrace.Sink() {
            @Override
            public void zeroResource(LauncherAppsBindTrace.Frame frame) {
                events.add(frame);
            }
        };
    }

    private static void expectFailure(
            HookCallback callback, Object receiver, int argument, RuntimeException expected)
            throws Throwable {
        try {
            callback.invoke(new Object[] {receiver, argument});
            fail("OEM failure missing");
        } catch (RuntimeException actual) {
            assertSame(expected, actual);
        }
    }

    public static final class Oem {
        HookCallback child;
        Oem childReceiver;
        final LauncherAppsBindTrace trace;
        final LauncherAppsBindTrace.Sink sink;
        final Object bean = new Object();
        final RuntimeException failure;
        final int icon;
        int calls;

        Oem(
                LauncherAppsBindTrace trace,
                LauncherAppsBindTrace.Sink sink,
                int icon,
                RuntimeException failure) {
            this.trace = trace;
            this.sink = sink;
            this.icon = icon;
            this.failure = failure;
        }

        public void bind(int position) throws Throwable {
            calls++;
            if (child != null) child.invoke(new Object[] {childReceiver, position});
            else {
                trace.report(icon, sink);
                if (failure != null) throw failure;
            }
        }
    }

    private static HookCallback hooked(final Oem oem, final List<Object> entries) throws Exception {
        Constructor<HookCallback> constructor =
                HookCallback.class.getDeclaredConstructor(HookMethod.class);
        constructor.setAccessible(true);
        HookCallback callback =
                constructor.newInstance(
                        new HookMethod() {
                            @Override
                            protected void before(HookParam param) {
                                entries.add(param);
                                oem.trace.enter(
                                        param,
                                        oem,
                                        entries,
                                        oem.bean,
                                        ((Integer) param.arg(0)).intValue(),
                                        oem.icon,
                                        2);
                            }

                            @Override
                            protected void after(HookParam param) {
                                oem.trace.exit(param);
                            }
                        });
        callback.setBackup(Oem.class.getMethod("bind", int.class));
        return callback;
    }

    @Test
    void actualNestedCallbacksObserveOriginalZeroAndCleanupOnOriginalThrow() throws Throwable {
        LauncherAppsBindTrace trace = new LauncherAppsBindTrace();
        List<LauncherAppsBindTrace.Frame> events = new ArrayList<>();
        List<Object> entries = new ArrayList<>();
        RuntimeException failure = new IllegalStateException("resource-zero");
        Oem oem = new Oem(trace, sink(events), 0, failure);
        HookCallback inner = hooked(oem, entries);
        // The outer backup delegates to a separate inner receiver, like an OEM bridge.
        Oem outer = new Oem(trace, sink(events), 123, null);
        Oem bridge = new Oem(trace, sink(events), 123, null);
        bridge.child = inner;
        bridge.childReceiver = oem;
        Oem payload = new Oem(trace, sink(events), 123, null);
        payload.child = hooked(bridge, entries);
        payload.childReceiver = bridge;
        outer.child = hooked(payload, entries);
        outer.childReceiver = payload;
        HookCallback callback = hooked(outer, entries);
        expectFailure(callback, outer, 8, failure);
        assertEquals(1, events.size());
        LauncherAppsBindTrace.Frame event = events.get(0);
        assertSame(oem, event.adapter);
        assertSame(oem.bean, event.bean);
        assertSame(entries, event.list);
        assertEquals(8, event.position);
        assertEquals(0, event.icon);
        assertEquals(1, outer.calls);
        assertEquals(1, payload.calls);
        assertEquals(1, bridge.calls);
        assertEquals(1, oem.calls);
        trace.report(0, sink(events));
        assertNull(events.get(1), "all four real HookCallback after paths cleared their contexts");
    }

    public static final class Resources {
        int calls;
        final RuntimeException failure = new IllegalStateException("resource-zero");

        public Object getDrawableObject(Object resource) {
            calls++;
            return resource;
        }

        public Object getDrawable(int resource) {
            calls++;
            throw failure;
        }
    }

    @Test
    void actualResourceHookStillObservesZeroOutsideClosedFenceAndSinkCannotMaskOriginal()
            throws Throwable {
        LauncherAppsBindTrace trace = new LauncherAppsBindTrace();
        AgentCallbackFence fence = new AgentCallbackFence();
        fence.close();
        List<LauncherAppsBindTrace.Frame> events = new ArrayList<>();
        HookMethod fenced =
                new HookMethod() {
                    @Override
                    protected void before(HookParam param) {
                        AgentCallbackFence.Ticket ticket = fence.enter();
                        if (ticket != null) {
                            ticket.close();
                            fail("closed fence admitted callback");
                        }
                    }
                };
        HookMethod diagnostic =
                trace.diagnosticHook(
                        fenced,
                        new LauncherAppsBindTrace.Sink() {
                            @Override
                            public void zeroResource(LauncherAppsBindTrace.Frame frame) {
                                events.add(frame);
                                throw new IllegalStateException("logcat-unavailable");
                            }
                        });
        Constructor<HookCallback> constructor =
                HookCallback.class.getDeclaredConstructor(HookMethod.class);
        constructor.setAccessible(true);
        HookCallback callback = constructor.newInstance(diagnostic);
        callback.setBackup(Resources.class.getMethod("getDrawable", int.class));
        Resources resources = new Resources();
        expectFailure(callback, resources, 0, resources.failure);
        assertEquals(1, resources.calls);
        assertEquals(1, events.size());
        assertNull(events.get(0));
    }

    @Test
    void preparedProductionSelectionRecordsNonzeroArgumentAndOriginalFailureWithBounds()
            throws Throwable {
        final List<LauncherAppsBindTrace.Observation> entries = new ArrayList<>();
        final List<LauncherAppsBindTrace.Observation> failures = new ArrayList<>();
        final List<String> throwableClasses = new ArrayList<>();
        final List<LauncherAppsBindTrace.Frame> zeroes = new ArrayList<>();
        LauncherAppsBindTrace trace = new LauncherAppsBindTrace();
        HookMethod prepared =
                trace.diagnosticHook(
                        new HookMethod() {},
                        new LauncherAppsBindTrace.Sink() {
                            @Override
                            public void zeroResource(LauncherAppsBindTrace.Frame frame) {
                                zeroes.add(frame);
                            }

                            @Override
                            public void entry(LauncherAppsBindTrace.Observation observation) {
                                entries.add(observation);
                            }

                            @Override
                            public void originalThrow(
                                    LauncherAppsBindTrace.Observation observation,
                                    String throwableClass) {
                                failures.add(observation);
                                throwableClasses.add(throwableClass);
                                throw new IllegalArgumentException("sink-failure");
                            }
                        });
        HookMethod unrelated = new HookMethod() {};
        assertSame(prepared, LauncherAppsBindTrace.installationCallback(prepared, unrelated));
        assertSame(
                unrelated,
                LauncherAppsBindTrace.installationCallback(new HookMethod() {}, unrelated));
        assertTrue(LauncherAppsBindTrace.prepared(prepared));
        Constructor<HookCallback> constructor =
                HookCallback.class.getDeclaredConstructor(HookMethod.class);
        constructor.setAccessible(true);
        HookCallback callback =
                constructor.newInstance(
                        LauncherAppsBindTrace.installationCallback(prepared, unrelated));
        callback.setBackup(Resources.class.getMethod("getDrawable", int.class));
        Resources resources = new Resources();
        for (int i = 0; i < 20; i++) expectFailure(callback, resources, 123, resources.failure);
        assertEquals(20, resources.calls);
        assertEquals(4, entries.size());
        assertEquals(16, failures.size());
        assertTrue(zeroes.isEmpty());
        assertEquals(IllegalStateException.class.getName(), throwableClasses.get(0));
        assertEquals(Integer.valueOf(123), failures.get(0).value);
        assertEquals(Integer.class.getName(), failures.get(0).argumentClass);
        assertEquals(2, failures.get(0).argumentCount);
        assertEquals(entries.get(0).sequence, failures.get(0).sequence);
        assertNull(failures.get(0).frame);
    }

    @Test
    void actualUnknownArgumentIsNotCoercedToZeroAndOriginalResultSurvives() throws Throwable {
        final List<LauncherAppsBindTrace.Observation> entries = new ArrayList<>();
        final List<LauncherAppsBindTrace.Frame> zeroes = new ArrayList<>();
        LauncherAppsBindTrace trace = new LauncherAppsBindTrace();
        HookMethod prepared =
                trace.diagnosticHook(
                        new HookMethod() {},
                        new LauncherAppsBindTrace.Sink() {
                            @Override
                            public void zeroResource(LauncherAppsBindTrace.Frame frame) {
                                zeroes.add(frame);
                            }

                            @Override
                            public void entry(LauncherAppsBindTrace.Observation observation) {
                                entries.add(observation);
                            }
                        });
        Constructor<HookCallback> constructor =
                HookCallback.class.getDeclaredConstructor(HookMethod.class);
        constructor.setAccessible(true);
        HookCallback callback =
                constructor.newInstance(
                        LauncherAppsBindTrace.installationCallback(prepared, new HookMethod() {}));
        callback.setBackup(Resources.class.getMethod("getDrawableObject", Object.class));
        Resources resources = new Resources();
        Object input = "unknown";
        assertSame(input, callback.invoke(new Object[] {resources, input}));
        assertEquals(1, resources.calls);
        assertTrue(zeroes.isEmpty());
        assertEquals(1, entries.size());
        assertEquals(String.class.getName(), entries.get(0).argumentClass);
        assertNull(entries.get(0).value);
    }

    @Test
    void restoringOuterContextAndNoContextAreBothObservableAndBounded() {
        LauncherAppsBindTrace trace = new LauncherAppsBindTrace();
        Object outer = new Object(), inner = new Object();
        List<LauncherAppsBindTrace.Frame> events = new ArrayList<>();
        trace.report(7, sink(events));
        assertTrue(events.isEmpty());
        trace.enter(outer, outer, outer, outer, 1, 99, 2);
        trace.enter(inner, inner, inner, inner, 3, 0, 2);
        trace.exit(inner);
        trace.report(0, sink(events));
        assertSame(outer, events.get(0).bean);
        trace.exit(outer);
        for (int i = 0; i < 30; i++) trace.report(0, sink(events));
        assertEquals(16, events.size());
        assertNull(events.get(1));
    }
}
