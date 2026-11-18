package ru.voboost.agents.launcher.apps;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Iterator;

import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Thread-confined original-bind context; observing resource zero never changes dispatch. */
final class LauncherAppsBindTrace {
    interface Sink {
        void zeroResource(Frame frame);

        default void entry(Observation observation) {}

        default void originalThrow(Observation observation, String throwableClass) {}
    }

    static final class Observation {
        final long sequence, thread;
        final int argumentCount;
        final Integer value;
        final String argumentClass;
        final Frame frame;

        Observation(long sequence, HookParam param, Frame frame) {
            this.sequence = sequence;
            this.thread = Thread.currentThread().getId();
            Object[] args = param.args();
            argumentCount = args == null ? -1 : args.length;
            Object resource = args != null && args.length > 1 ? args[1] : null;
            value = resource instanceof Integer ? (Integer) resource : null;
            argumentClass = resource == null ? "null" : resource.getClass().getName();
            this.frame = frame;
        }
    }

    static final class Frame {
        final Object invocation, adapter, list, bean;
        final int position, icon;
        final long generation;

        Frame(
                Object invocation,
                Object adapter,
                Object list,
                Object bean,
                int position,
                int icon,
                long generation) {
            this.invocation = invocation;
            this.adapter = adapter;
            this.list = list;
            this.bean = bean;
            this.position = position;
            this.icon = icon;
            this.generation = generation;
        }
    }

    private final ThreadLocal<ArrayDeque<Frame>> frames = new ThreadLocal<>();
    private int reports;

    void enter(
            Object invocation,
            Object adapter,
            Object list,
            Object bean,
            int position,
            int icon,
            long generation) {
        ArrayDeque<Frame> stack = frames.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            frames.set(stack);
        }
        stack.push(new Frame(invocation, adapter, list, bean, position, icon, generation));
    }

    void exit(Object invocation) {
        ArrayDeque<Frame> stack = frames.get();
        if (stack == null) return;
        Iterator<Frame> iterator = stack.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().invocation == invocation) {
                iterator.remove();
                break;
            }
        }
        if (stack.isEmpty()) frames.remove();
    }

    private long sequence;
    private int entries, failures;
    private final IdentityHashMap<HookParam, Observation> pending = new IdentityHashMap<>();

    HookMethod diagnosticHook(final HookMethod delegate, final Sink sink) {
        return new PreparedHook(delegate, sink);
    }

    static HookMethod installationCallback(HookMethod callback, HookMethod fenced) {
        return callback instanceof PreparedHook ? callback : fenced;
    }

    static boolean prepared(HookMethod callback) {
        return callback instanceof PreparedHook;
    }

    private final class PreparedHook extends HookMethod {
        private final HookMethod delegate;
        private final Sink sink;

        PreparedHook(HookMethod delegate, Sink sink) {
            this.delegate = delegate;
            this.sink = sink;
        }

        @Override
        protected void before(HookParam param) throws Throwable {
            ArrayDeque<Frame> stack = frames.get();
            Observation observation;
            boolean emit;
            synchronized (LauncherAppsBindTrace.this) {
                observation =
                        new Observation(++sequence, param, stack == null ? null : stack.peek());
                pending.put(param, observation);
                emit = entries++ < 4;
            }
            if (emit) {
                try {
                    sink.entry(observation);
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                }
            }
            if (observation.value != null) report(observation.value.intValue(), sink);
            try {
                delegate.dispatchBefore(param);
            } catch (Throwable failure) {
                synchronized (LauncherAppsBindTrace.this) {
                    pending.remove(param);
                }
                throw failure;
            }
        }

        @Override
        protected void after(HookParam param) throws Throwable {
            Observation observation;
            boolean emit;
            synchronized (LauncherAppsBindTrace.this) {
                observation = pending.remove(param);
                emit = param.throwable() != null && failures++ < 16;
            }
            if (emit && observation != null) {
                try {
                    sink.originalThrow(observation, param.throwable().getClass().getName());
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                }
            }
            delegate.dispatchAfter(param);
        }
    }

    void report(int resource, Sink sink) {
        if (resource != 0) return;
        synchronized (this) {
            if (reports >= 16) return;
            reports++;
        }
        ArrayDeque<Frame> stack = frames.get();
        try {
            sink.zeroResource(stack == null ? null : stack.peek());
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
        }
    }
}
