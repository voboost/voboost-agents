package ru.voboost.agents;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import android.os.Looper;

/** One process-local, read-only main-thread diagnostic on an independent worker. */
final class AgentMainThreadSnapshot {
    static final int MAX_FRAMES = 24;

    interface Source {
        Thread mainThread();

        StackTraceElement[] stack(Thread thread);

        default int pid() {
            return 0;
        }
    }

    interface Sink {
        void emit(String outcome, Object... fields);
    }

    private final AgentScheduler scheduler;
    private final Source source;
    private final Sink sink;
    private final AtomicReference<Probe> current = new AtomicReference<>();

    AgentMainThreadSnapshot() {
        this(
                new AgentScheduler("runtime"),
                new Source() {
                    public Thread mainThread() {
                        Looper looper = Looper.getMainLooper();
                        return looper == null ? null : looper.getThread();
                    }

                    public StackTraceElement[] stack(Thread thread) {
                        return thread.getStackTrace();
                    }

                    public int pid() {
                        return android.os.Process.myPid();
                    }
                },
                new Sink() {
                    public void emit(String outcome, Object... fields) {
                        AgentDiagnostics.debug("runtime", "main-thread.snapshot", outcome, fields);
                    }
                });
    }

    AgentMainThreadSnapshot(AgentScheduler scheduler, Source source, Sink sink) {
        this.scheduler = scheduler;
        this.source = source;
        this.sink = sink;
    }

    private volatile long delayMillis;

    AgentMainThreadSnapshot preInit(long delayMillis) {
        this.delayMillis = delayMillis;
        return this;
    }

    void finished() {
        Probe probe = current.get();
        if (probe != null) probe.finished.set(true);
    }

    void activate(long generation) {
        Probe previous = current.getAndSet(new Probe(generation));
        if (previous != null) previous.cancelled.set(true);
    }

    static boolean observes(String process) {
        return "com.qinggan.app.launcher".equals(process)
                || "com.qinggan.app.setting".equals(process);
    }

    void schedule(String process) {
        if (!observes(process)) return;
        final Probe probe = current.get();
        if (probe == null || probe.cancelled.get() || !probe.scheduled.compareAndSet(false, true))
            return;
        probe.process = process;
        try {
            scheduler.submit(
                    new Runnable() {
                        public void run() {
                            try {
                                if (delayMillis > 0) Thread.sleep(delayMillis);
                                if (!owned(probe)) return;
                                if (delayMillis > 0 && probe.finished.get()) {
                                    safeEmit(
                                            probe,
                                            "dropped",
                                            "reason",
                                            "init-finished-before-delay",
                                            "capture_point",
                                            "pre-init-delayed-worker");
                                    return;
                                }
                                capture(probe);
                            } catch (Throwable failure) {
                                safeEmit(
                                        probe,
                                        "unavailable",
                                        "exception",
                                        AgentDiagnostics.failureClass(failure));
                            }
                        }
                    },
                    new AgentScheduler.TaskRegistration() {
                        public void registered(AgentScheduler.Task task) {
                            probe.task = task;
                        }
                    },
                    new AgentScheduler.RetryCompletion() {
                        public void completed(
                                AgentScheduler.Task task, AgentScheduler.CompletionReason reason) {
                            if (probe.task == task) probe.task = null;
                        }
                    });
        } catch (Throwable failure) {
            if (owned(probe))
                safeEmit(
                        probe,
                        "unavailable",
                        "process",
                        process,
                        "exception",
                        AgentDiagnostics.failureClass(failure));
        }
    }

    /** Atomic cancellation only: no join, Java monitor, native interrupt or logger on the caller. */
    void cancel() {
        Probe probe = current.get();
        if (probe != null) probe.cancelled.set(true);
    }

    private void capture(Probe probe) {
        if (!owned(probe)) return;
        safeEmit(
                probe,
                "begin",
                "process",
                probe.process,
                "runtime_generation",
                probe.generation,
                "capture_point",
                delayMillis > 0 ? "pre-init-delayed-worker" : "post-init-worker",
                "delay_ms",
                delayMillis,
                "may_precede_ptrace_release",
                true,
                "task_registered",
                probe.task != null);
        try {
            Thread main = source.mainThread();
            if (!owned(probe)) return;
            if (main == null) {
                safeEmit(
                        probe,
                        "unavailable",
                        "process",
                        probe.process,
                        "reason",
                        "main-looper-absent");
                return;
            }
            safeEmit(
                    probe,
                    "identified",
                    "process",
                    probe.process,
                    "pid",
                    source.pid(),
                    "java_thread_id",
                    main.getId(),
                    "state",
                    main.getState().name());
            StackTraceElement[] frames = source.stack(main);
            if (!owned(probe)) return;
            if (frames == null) {
                safeEmit(probe, "unavailable", "process", probe.process, "reason", "stack-absent");
                return;
            }
            int count = Math.min(MAX_FRAMES, frames.length);
            for (int index = 0; index < count; index++) {
                if (!owned(probe)) return;
                StackTraceElement frame = frames[index];
                if (frame == null) continue;
                safeEmit(
                        probe,
                        "frame",
                        "process",
                        probe.process,
                        "index",
                        index,
                        "class",
                        frame.getClassName(),
                        "method",
                        frame.getMethodName(),
                        "line",
                        frame.getLineNumber(),
                        "native",
                        frame.isNativeMethod());
            }
            if (owned(probe))
                safeEmit(
                        probe,
                        "complete",
                        "process",
                        probe.process,
                        "frames",
                        count,
                        "truncated",
                        frames.length > count);
        } catch (Throwable failure) {
            if (owned(probe))
                safeEmit(
                        probe,
                        "unavailable",
                        "process",
                        probe.process,
                        "exception",
                        AgentDiagnostics.failureClass(failure));
        }
    }

    private boolean owned(Probe probe) {
        return current.get() == probe && !probe.cancelled.get();
    }

    private void safeEmit(Probe probe, String outcome, Object... fields) {
        if (!owned(probe)) return;
        Object[] scoped = new Object[fields.length + 2];
        System.arraycopy(fields, 0, scoped, 0, fields.length);
        scoped[fields.length] = "runtime_generation";
        scoped[fields.length + 1] = probe.generation;
        try {
            sink.emit(outcome, scoped);
        } catch (Throwable ignored) {
        }
    }

    private static final class Probe {
        volatile String process;
        final long generation;
        final AtomicBoolean cancelled = new AtomicBoolean();
        final AtomicBoolean scheduled = new AtomicBoolean();
        final AtomicBoolean finished = new AtomicBoolean();
        volatile AgentScheduler.Task task;

        Probe(long generation) {
            this.generation = generation;
        }
    }
}
