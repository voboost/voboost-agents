package ru.voboost.agents.vehicle.restore.drive;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import android.app.Application;
import android.os.Bundle;
import android.os.SystemClock;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentGuestAccount;
import ru.voboost.agents.AgentScheduler;
import ru.voboost.agents.AgentState;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

public final class VehicleRestoreDriveAgent implements Agent {
    static final String ID = "vehicle-restore-drive";
    static final String STATE = "guest-mode";
    private static final String SETTINGS =
            "com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceFragment";
    private static final String CAN = "com.qinggan.canbus.service.protocol.";
    private static final String A9 = CAN + "dongfeng.DongfengCanBusComponentImpl";
    private static final String A11 = CAN + "dongfeng_h97c.DongfengH97CCanBusComponentImpl";
    private static final String AMBIENT = "VEHICLE_AMBIENT_LIGHT_COLOR";
    private static final String FEEDBACK = "DRIVING_MODE_SET_FB";
    private final List<HookHandle> hooks = new ArrayList<>();
    private final ThreadLocal<VehicleRestoreDriveStartup> transition = new ThreadLocal<>();
    private final VehicleRestoreDriveSelection selection = new VehicleRestoreDriveSelection();
    // P12: observes the OEM restore path before its guards act; changes nothing and asks the
    // OEM only what the guard itself asks.
    private final VehicleRestoreDriveProbe probe = new VehicleRestoreDriveProbe(ID);
    private volatile VehicleRestoreDrivePreset saved;
    private volatile boolean active;
    private AgentContext context;
    private AgentGuestAccount guest;

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    @Override
    public void start(AgentContext context) throws Throwable {
        this.context = context;
        ClassLoader loader = context.targetClassLoader();
        guest = new AgentGuestAccount(loader);
        Class<?> state = Class.forName("com.qinggan.canbus.VehicleState", false, loader);
        try {
            String process = Application.getProcessName();
            if ("com.qinggan.canbus.service".equals(process)) {
                Object platform = context.runtimeFacts().fact("android").value();
                int version = platform instanceof Number ? ((Number) platform).intValue() : 0;
                if (version != 9 && version != 11) {
                    throw new IllegalStateException("Unsupported guest startup interface");
                }
                bindStartup(
                        Class.forName(version == 9 ? A9 : A11, false, loader),
                        state,
                        version == 11);
            } else if ("com.qinggan.app.vehiclesetting".equals(process)) {
                bindSelection(Class.forName(SETTINGS, false, loader), state);
            } else {
                throw new IllegalStateException("Unsupported guest drive process");
            }
            active = true;
        } catch (Throwable failure) {
            try {
                stop();
            } catch (Throwable cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private void bindStartup(final Class<?> component, Class<?> state, boolean publishes)
            throws ReflectiveOperationException {
        Method power =
                component.getDeclaredMethod("onBCM_PEPSChangeData", int[].class, boolean.class);
        final Method acc = component.getMethod("getAccStatus");
        Method send =
                component.getDeclaredMethod(
                        "setVehicleAndAirConditionBundleState", Bundle.class, Bundle.class);
        requireReturn(power, void.class);
        requireReturn(acc, int.class);
        requireReturn(send, int.class);
        final Object drive = symbol(state, VehicleRestoreDriveStartup.DRIVE_MODE);
        final Object ambient = publishes ? symbol(state, AMBIENT) : null;
        saved = VehicleRestoreDrivePreset.fromState(AgentState.get(ID, STATE));
        install(
                send,
                new HookMethod() {
                    @Override
                    protected void before(HookParam call) {
                        VehicleRestoreDriveStartup startup = transition.get();
                        Bundle stock = call.arg(1);
                        // P12: observed before the guards; the Bundle is only read here.
                        probe.bundle(
                                startup != null,
                                call.arg(0) == null,
                                driveValues(stock),
                                SystemClock.elapsedRealtime());
                        if (!active || startup == null || call.arg(0) != null || stock == null)
                            return;
                        Bundle changed = prepareFirstBundle(startup, stock);
                        if (changed != stock) {
                            call.args()[2] = changed;
                            AgentDiagnostics.debug(
                                    ID,
                                    "guest-drive.startup",
                                    "first-bundle",
                                    "mode",
                                    changed.getInt(VehicleRestoreDriveStartup.DRIVE_MODE));
                        }
                    }
                });
        if (publishes) {
            Method publish = component.getMethod("onVehicleStateChanged", state, int.class);
            Method set = component.getDeclaredMethod("setVehicleState", state, int.class);
            requireReturn(publish, void.class);
            requireReturn(set, void.class);
            install(
                    publish,
                    new HookMethod() {
                        @Override
                        protected void before(HookParam call) {
                            VehicleRestoreDriveStartup startup = transition.get();
                            if (startup != null
                                    && component.isInstance(call.thiz())
                                    && call.arg(0) == drive) {
                                call.args()[2] = startup.publishedMode(call.<Integer>arg(1));
                            }
                        }
                    });
            install(
                    set,
                    new HookMethod() {
                        @Override
                        protected void before(HookParam call) {
                            VehicleRestoreDriveStartup startup = transition.get();
                            if (startup != null && call.arg(0) == ambient) {
                                call.args()[2] = startup.ambientColor(call.<Integer>arg(1));
                            }
                        }
                    });
        }
        install(
                power,
                new HookMethod() {
                    @Override
                    protected void before(HookParam call) {
                        // P12: observed first; the OEM is asked only where the guard needs it.
                        VehicleRestoreDriveStartup startup =
                                observePeps(
                                        probe,
                                        active,
                                        saved,
                                        transition.get() != null,
                                        call.<int[]>arg(0),
                                        SystemClock.elapsedRealtime(),
                                        oem(acc, call.thiz()));
                        if (startup != null) transition.set(startup);
                    }

                    @Override
                    protected void after(HookParam call) {
                        transition.remove();
                        int current = readAcc(acc, call.thiz());
                        if (active && current != lastAcc && current == 0) {
                            context.scheduler()
                                    .submit(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (active)
                                                        saved =
                                                                VehicleRestoreDrivePreset.fromState(
                                                                        AgentState.get(ID, STATE));
                                                }
                                            });
                        }
                        lastAcc = current;
                    }
                });
    }

    private int lastAcc = -1;

    /** The two OEM answers of one power frame; a host test counts the calls. */
    interface Oem {
        /** The ACC status, {@code -1} when the getter refused. */
        int acc();

        /** The account answer, {@code null} when its interface refused. */
        Boolean guest();
    }

    /**
     * P12: one power frame. Records the decision and returns the startup to begin, or {@code
     * null}. The OEM is asked only while the guard runs: an active agent, a preset and no
     * transition. Every suppressed path asks nothing, as before the probe; without a preset the
     * decision is constant, so once its records are out the probe emits nothing more either.
     */
    static VehicleRestoreDriveStartup observePeps(
            VehicleRestoreDriveProbe probe,
            boolean active,
            VehicleRestoreDrivePreset saved,
            boolean inTransition,
            int[] frame,
            long bootMs,
            Oem oem) {
        boolean preset = saved != null;
        int accNow = -1;
        Boolean guest = null;
        boolean restore = false;
        if (active && preset && !inTransition) {
            accNow = oem.acc();
            guest = oem.guest();
            restore = guest == Boolean.TRUE && accNow != 2;
        }
        String decision =
                !active
                        ? "inactive"
                        : !preset
                                ? "no-preset"
                                : inTransition ? "in-transition" : restore ? "restore" : "skip";
        probe.peps(guest, preset, decision, accNow, frame, bootMs);
        return restore ? new VehicleRestoreDriveStartup(saved) : null;
    }

    static Bundle prepareFirstBundle(VehicleRestoreDriveStartup startup, Bundle stock) {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (String key : DRIVE_KEYS) {
            if (stock.containsKey(key)) values.put(key, stock.getInt(key, Integer.MIN_VALUE));
        }
        Map<String, Integer> projected = startup.firstBundle(values);
        if (projected == values) return stock;
        Bundle updated = new Bundle(stock);
        for (Map.Entry<String, Integer> field : projected.entrySet()) {
            updated.putInt(field.getKey(), field.getValue());
        }
        return updated;
    }

    private static final String[] DRIVE_KEYS = {
        VehicleRestoreDriveStartup.DRIVE_MODE,
        VehicleRestoreDriveStartup.STEERING,
        VehicleRestoreDriveStartup.PROPULSION,
        VehicleRestoreDriveStartup.REGENERATION
    };

    /** The four drive integers of a Bundle in {@link #DRIVE_KEYS} order, absent ones marked. */
    private static int[] driveValues(Bundle stock) {
        int[] values = new int[DRIVE_KEYS.length];
        for (int index = 0; index < DRIVE_KEYS.length; index++) {
            values[index] =
                    stock != null && stock.containsKey(DRIVE_KEYS[index])
                            ? stock.getInt(DRIVE_KEYS[index], VehicleRestoreDriveProbe.ABSENT)
                            : VehicleRestoreDriveProbe.ABSENT;
        }
        return values;
    }

    private void bindSelection(Class<?> page, Class<?> state) throws ReflectiveOperationException {
        final Field manager = page.getDeclaredField("canBusManager");
        manager.setAccessible(true);
        final Method read = manager.getType().getMethod("getVehicleState", state);
        requireReturn(read, int.class);
        final Object feedback = symbol(state, FEEDBACK);
        Method select = page.getDeclaredMethod("setDriveMode", int.class);
        requireReturn(select, void.class);
        install(
                select,
                new HookMethod() {
                    private final ThreadLocal<VehicleRestoreDriveSelection.Request> pending =
                            new ThreadLocal<>();

                    @Override
                    protected void before(HookParam call) throws Throwable {
                        if (!active) return;
                        selection.invalidate();
                        int mode = call.arg(0);
                        Object bus = manager.get(call.thiz());
                        if (isGuest()
                                && bus != null
                                && VehicleRestoreDrivePreset.fromMode(mode) != null) {
                            int before = ((Number) read.invoke(bus, feedback)).intValue();
                            pending.set(
                                    selection.begin(mode, before, SystemClock.elapsedRealtime()));
                        }
                    }

                    @Override
                    protected void after(HookParam call) throws Throwable {
                        final VehicleRestoreDriveSelection.Request request = pending.get();
                        pending.remove();
                        if (request == null || call.throwable() != null) return;
                        final Object bus = manager.get(call.thiz());
                        context.scheduler()
                                .retry(
                                        new AgentScheduler.RetryPolicy(16, 100),
                                        new AgentScheduler.RetryStep() {
                                            @Override
                                            public AgentScheduler.Decision step() throws Throwable {
                                                if (!active
                                                        || !isGuest()
                                                        || !selection.current(
                                                                request,
                                                                SystemClock.elapsedRealtime())) {
                                                    return AgentScheduler.Decision.STOP;
                                                }
                                                int actual =
                                                        ((Number) read.invoke(bus, feedback))
                                                                .intValue();
                                                synchronized (selection) {
                                                    if (!selection.confirm(
                                                            request,
                                                            actual,
                                                            SystemClock.elapsedRealtime())) {
                                                        return AgentScheduler.Decision.RETRY;
                                                    }
                                                    if (AgentState.setConfirmed(
                                                            ID,
                                                            STATE,
                                                            Integer.toString(actual),
                                                            1)) {
                                                        AgentDiagnostics.debug(
                                                                ID,
                                                                "guest-drive.save",
                                                                "confirmed",
                                                                "mode",
                                                                actual);
                                                    } else {
                                                        AgentDiagnostics.error(
                                                                ID,
                                                                "guest-drive.save",
                                                                "not-saved");
                                                    }
                                                }
                                                return AgentScheduler.Decision.STOP;
                                            }
                                        });
                    }
                });
    }

    private static Object symbol(Class<?> type, String name) throws ReflectiveOperationException {
        Object constant = type.getField(name).get(null);
        if (!name.equals(constant.toString())) {
            throw new NoSuchFieldException(name);
        }
        return constant;
    }

    private static void requireReturn(Method method, Class<?> result) throws NoSuchMethodException {
        if (method.getReturnType() != result) throw new NoSuchMethodException(method.getName());
    }

    private static int readAcc(Method method, Object receiver) {
        try {
            return ((Number) method.invoke(receiver)).intValue();
        } catch (ReflectiveOperationException failure) {
            return -1;
        }
    }

    /** The OEM account answer, or {@code null} when its interface refused. */
    private Boolean guestState() {
        try {
            return guest.confirmed();
        } catch (ReflectiveOperationException failure) {
            return null;
        }
    }

    private boolean isGuest() {
        return Boolean.TRUE.equals(guestState());
    }

    /** The live OEM answers for one receiver of the power-frame handler. */
    private Oem oem(final Method method, final Object receiver) {
        return new Oem() {
            @Override
            public int acc() {
                return readAcc(method, receiver);
            }

            @Override
            public Boolean guest() {
                return guestState();
            }
        };
    }

    private void install(Method target, HookMethod callback) {
        HookHandle handle = context.hooker().hook(target, callback);
        if (!handle.installed()) throw new IllegalStateException("Guest drive hook unavailable");
        hooks.add(handle);
    }

    @Override
    public void stop() {
        active = false;
        selection.invalidate();
        AgentCleanup.unhookAllReverse(hooks);
    }
}
