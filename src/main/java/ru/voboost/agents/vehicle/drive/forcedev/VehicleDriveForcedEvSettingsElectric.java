package ru.voboost.agents.vehicle.drive.forcedev;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.View;

import org.json.JSONObject;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Drv pref user callback; native IPC and receipt polling stay off the UI thread. */
final class VehicleDriveForcedEvSettingsElectric implements AutoCloseable {
    private final AgentContext context;
    private final AgentContractBinding binding;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("voboost-fev-electric");
    private final ThreadLocal<Boolean> replaying = new ThreadLocal<>();
    private Handler worker;
    private HookHandle hook;
    private HookHandle forceHook;
    private Object projectedData;
    private long projectionEpoch;
    private volatile boolean closed;
    private boolean busy;
    private volatile long generation;
    private volatile Gesture current;

    VehicleDriveForcedEvSettingsElectric(AgentContext context, AgentContractBinding binding) {
        this.context = context;
        this.binding = binding;
    }

    void install() throws Throwable {
        thread.start();
        worker = new Handler(thread.getLooper());
        forceHook =
                context.hooker()
                        .hook(
                                binding.method("electric-force"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam param) {
                                        Object[] args = param.args();
                                        if (args.length != 2 || !(args[1] instanceof Boolean))
                                            return;
                                        synchronized (VehicleDriveForcedEvSettingsElectric.this) {
                                            if (args[0] != projectedData) return;
                                            if (Boolean.FALSE.equals(args[1]))
                                                param.setResult(null);
                                            else clearProjection();
                                        }
                                    }
                                });
        if (!forceHook.installed())
            throw new IllegalStateException("forced-ev-electric-projection-hook");
        hook =
                context.hooker()
                        .hook(
                                binding.method("electric-callback"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam param) throws Throwable {
                                        if (Boolean.TRUE.equals(replaying.get())) return;
                                        synchronized (VehicleDriveForcedEvSettingsElectric.this) {
                                            Object[] args = param.args();
                                            if (args.length != 3 || !(args[2] instanceof View))
                                                return;
                                            Object target = args[0];
                                            View view = (View) args[2];
                                            boolean electric =
                                                    binding.field("electric-view-electric")
                                                                    .get(target)
                                                            == view;
                                            boolean other =
                                                    binding.field("electric-view-fuel").get(target)
                                                                    == view
                                                            || binding.field(
                                                                                    "electric-view-intelligence")
                                                                            .get(target)
                                                                    == view
                                                            || binding.field("electric-view-save")
                                                                            .get(target)
                                                                    == view;
                                            if (other && !busy) clearProjection();
                                            if (!electric && !(busy && other)) return;
                                            if (closed && !busy) return;
                                            if (busy) {
                                                if (electric && !closed && !current.detached) {
                                                    final Gesture gesture = current;
                                                    param.setResult(null);
                                                    worker.post(
                                                            new Runnable() {
                                                                public void run() {
                                                                    gesture.resumePolling();
                                                                }
                                                            });
                                                    return;
                                                }
                                                final Gesture gesture = current;
                                                long next = ++generation;
                                                gesture.newer =
                                                        new Call(
                                                                target,
                                                                ((Integer) args[1]).intValue(),
                                                                view,
                                                                next);
                                                param.setResult(null);
                                                worker.post(
                                                        new Runnable() {
                                                            public void run() {
                                                                gesture.session.newer();
                                                                gesture.resumePolling();
                                                            }
                                                        });
                                                return;
                                            }
                                            if (!view.isAttachedToWindow()
                                                    || binding.field("electric-tool").get(null)
                                                            == null
                                                    || binding.method("electric-data")
                                                                    .invoke(target)
                                                            == null
                                                    || binding.method("electric-fragment")
                                                                    .invoke(target)
                                                            == null) return;
                                            long next = ++generation;
                                            final Gesture gesture =
                                                    new Gesture(
                                                            new Call(
                                                                    target,
                                                                    ((Integer) args[1]).intValue(),
                                                                    view,
                                                                    next),
                                                            next);
                                            current = gesture;
                                            busy = true;
                                            view.addOnAttachStateChangeListener(gesture.detach);
                                            param.setResult(null);
                                            worker.post(
                                                    new Runnable() {
                                                        public void run() {
                                                            gesture.start();
                                                        }
                                                    });
                                        }
                                    }
                                });
        if (!hook.installed()) throw new IllegalStateException("forced-ev-electric-hook");
    }

    private final class Call {
        final Object target;
        final int index;
        final View view;
        final long token;
        boolean invoked;

        Call(Object target, int index, View view, long token) {
            this.target = target;
            this.index = index;
            this.view = view;
            this.token = token;
        }

        void invoke() throws Exception {
            replaying.set(Boolean.TRUE);
            try {
                binding.method("electric-callback").invoke(target, index, view);
            } finally {
                replaying.remove();
            }
        }
    }

    private final class Gesture
            implements VehicleDriveForcedEvElectricClick.Owner,
                    VehicleDriveForcedEvElectricClick.Effects {
        final Call electric;
        final long token;
        volatile Call newer;
        long request;
        volatile boolean done;
        volatile boolean detached;
        boolean readbackRequested;
        final VehicleDriveForcedEvElectricClick session =
                new VehicleDriveForcedEvElectricClick(this, this);
        final Runnable pollTask =
                new Runnable() {
                    public void run() {
                        pump();
                    }
                };
        final View.OnAttachStateChangeListener detach =
                new View.OnAttachStateChangeListener() {
                    public void onViewAttachedToWindow(View view) {}

                    public void onViewDetachedFromWindow(View view) {
                        abandon(Gesture.this);
                    }
                };

        Gesture(Call electric, long token) {
            this.electric = electric;
            this.token = token;
        }

        void start() {
            if (done) return;
            session.start();
            if (request <= 0) {
                done = true;
                return;
            }
            final long id = request;
            worker.postDelayed(
                    new Runnable() {
                        public void run() {
                            if (!done) session.timeout(id);
                        }
                    },
                    3000L);
            resumePolling();
        }

        void resumePolling() {
            pump();
        }

        public long request() {
            request = AgentEvents.requestElectricClick();
            return request;
        }

        public void poll(long id) {
            AgentEvents.pollElectricClick(id);
        }

        public void cancel(long id) {
            AgentEvents.cancelElectricClick(id);
        }

        void pump() {
            if (done) return;
            String ack = AgentEvents.pollMutationAck(request);
            if (ack != null) {
                try {
                    String value = new JSONObject(ack).optString("electricClick", "");
                    VehicleDriveForcedEvElectricClick.Result result = null;
                    if ("not-submitted".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED;
                    else if ("accepted".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.ACCEPTED;
                    else if ("pending".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.PENDING;
                    else if ("draining".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.DRAINING;
                    else if ("drained".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.DRAINED;
                    else if ("unknown".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.UNKNOWN;
                    else if ("busy".equals(value))
                        result = VehicleDriveForcedEvElectricClick.Result.BUSY;
                    if (result != null) {
                        if (result == VehicleDriveForcedEvElectricClick.Result.ACCEPTED
                                || result == VehicleDriveForcedEvElectricClick.Result.NOT_SUBMITTED
                                || result == VehicleDriveForcedEvElectricClick.Result.DRAINED)
                            done = true;
                        if ((result != VehicleDriveForcedEvElectricClick.Result.UNKNOWN
                                        && result != VehicleDriveForcedEvElectricClick.Result.BUSY)
                                || !readbackRequested) {
                            session.result(request, result);
                            if (result == VehicleDriveForcedEvElectricClick.Result.UNKNOWN
                                    || result == VehicleDriveForcedEvElectricClick.Result.BUSY)
                                readbackRequested = true;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            if (done && (detached || closed)) {
                main.post(
                        new Runnable() {
                            public void run() {
                                finish(Gesture.this);
                            }
                        });
            }
            if (!done) {
                session.poll();
                worker.removeCallbacks(pollTask);
                worker.postDelayed(pollTask, 200L);
            }
        }

        public void replayElectric() {
            postCall(electric, token, false);
        }

        public void replayNewer() {
            Call call = newer;
            if (call != null) postCall(call, call.token, true);
        }

        private void postCall(final Call call, final long expected, final boolean userChoice) {
            main.post(
                    new Runnable() {
                        public void run() {
                            synchronized (VehicleDriveForcedEvSettingsElectric.this) {
                                if (userChoice) {
                                    if (call != newer || !validUserChoice(expected, call)) return;
                                } else if (!valid(expected, call)) return;
                                if (call.invoked) return;
                                call.invoked = true;
                                finish(Gesture.this);
                                try {
                                    call.invoke();
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    AgentDiagnostics.error(
                                            "vehicle-drive-forced-ev",
                                            "electric.replay",
                                            "unavailable");
                                }
                            }
                        }
                    });
        }

        public void projectPending() {
            main.post(
                    new Runnable() {
                        public void run() {
                            synchronized (VehicleDriveForcedEvSettingsElectric.this) {
                                if (!valid(token, electric)) return;
                                try {
                                    Object fragment =
                                            binding.method("electric-fragment")
                                                    .invoke(electric.target);
                                    Object data =
                                            binding.method("electric-data").invoke(electric.target);
                                    binding.method("electric-picture").invoke(fragment, 2);
                                    binding.method("electric-force").invoke(data, true);
                                    binding.method("electric-mode").invoke(data, 2);
                                    binding.method("electric-show")
                                            .invoke(
                                                    fragment,
                                                    binding.field("electric-image")
                                                            .get(electric.target));
                                    projectedData = data;
                                    final long epoch = ++projectionEpoch;
                                    main.postDelayed(
                                            new Runnable() {
                                                public void run() {
                                                    synchronized (
                                                            VehicleDriveForcedEvSettingsElectric
                                                                    .this) {
                                                        if (projectionEpoch == epoch)
                                                            clearProjection();
                                                    }
                                                }
                                            },
                                            3000L);
                                    scheduleReadback(electric);
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    clearProjection();
                                    AgentDiagnostics.error(
                                            "vehicle-drive-forced-ev",
                                            "electric.projection",
                                            "unavailable");
                                    try {
                                        scheduleReadback(electric);
                                    } catch (Throwable readFailure) {
                                        AgentContractFailures.rethrowIfFatal(readFailure);
                                        AgentDiagnostics.error(
                                                "vehicle-drive-forced-ev",
                                                "electric.readback",
                                                "unavailable");
                                    }
                                }
                                finish(Gesture.this);
                            }
                        }
                    });
        }

        public void readback() {
            main.post(
                    new Runnable() {
                        public void run() {
                            synchronized (VehicleDriveForcedEvSettingsElectric.this) {
                                if (!valid(token, electric)) return;
                                try {
                                    scheduleReadback(electric);
                                } catch (Throwable failure) {
                                    AgentContractFailures.rethrowIfFatal(failure);
                                    AgentDiagnostics.error(
                                            "vehicle-drive-forced-ev",
                                            "electric.readback",
                                            "unavailable");
                                }
                                if (done) finish(Gesture.this);
                            }
                        }
                    });
        }
    }

    synchronized void cancelForOff() {
        generation++;
        clearProjection();
        if (current != null && !current.done) abandon(current);
        else if (current != null) finish(current);
    }

    synchronized void clearProjection() {
        projectedData = null;
        projectionEpoch++;
    }

    private synchronized boolean valid(long expected, Call call) {
        return !closed && validUserChoice(expected, call);
    }

    private synchronized boolean validUserChoice(long expected, Call call) {
        return call != null && generation == expected && call.view.isAttachedToWindow();
    }

    private void scheduleReadback(Call call) throws Exception {
        Object tool = binding.field("electric-tool").get(null);
        if (tool == null) throw new IllegalStateException("forced-ev-readback-unavailable");
        binding.method("electric-readback").invoke(tool, binding.field("intent-state").get(null));
    }

    private synchronized void finish(Gesture gesture) {
        gesture.electric.view.removeOnAttachStateChangeListener(gesture.detach);
        if (current == gesture) {
            busy = false;
            current = null;
        }
    }

    private synchronized void abandon(final Gesture gesture) {
        if (current != gesture || gesture.detached) return;
        gesture.detached = true;
        if (gesture.newer == null) generation++;
        worker.post(
                new Runnable() {
                    public void run() {
                        if (!gesture.done && gesture.request > 0) {
                            gesture.cancel(gesture.request);
                            gesture.resumePolling();
                        } else if (gesture.done) {
                            main.post(
                                    new Runnable() {
                                        public void run() {
                                            finish(gesture);
                                        }
                                    });
                        }
                    }
                });
    }

    @Override
    public synchronized void close() {
        closed = true;
        clearProjection();
        final Gesture gesture = current;
        if (gesture != null && !gesture.done) {
            abandon(gesture);
            throw new IllegalStateException("forced-ev-electric-cancellation-pending");
        }
        if (gesture != null) {
            if (gesture.newer == null) generation++;
            current = null;
            busy = false;
            main.post(
                    new Runnable() {
                        public void run() {
                            gesture.electric.view.removeOnAttachStateChangeListener(gesture.detach);
                        }
                    });
        }
        if (hook != null) {
            hook.unhook();
            hook = null;
        }
        if (forceHook != null) {
            forceHook.unhook();
            forceHook = null;
        }
        if (worker != null)
            worker.post(
                    new Runnable() {
                        public void run() {
                            thread.quitSafely();
                        }
                    });
    }
}
