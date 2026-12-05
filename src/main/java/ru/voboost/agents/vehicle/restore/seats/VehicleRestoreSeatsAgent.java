package ru.voboost.agents.vehicle.restore.seats;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentGuestAccount;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Opens the existing local Driving position save for a confirmed guest. */
public final class VehicleRestoreSeatsAgent implements Agent {
    private static final String NXP = "com.qinggan.app.vehicle";
    private static final String QUALCOMM = "com.qinggan.app.vehiclebase";

    private final List<HookHandle> hooks = new ArrayList<>();
    private final ThreadLocal<Object> savingGuestSlot = new ThreadLocal<>();
    private volatile boolean active;
    private AgentGuestAccount guest;
    private AgentContext context;
    private VehicleRestoreSeatsPanel panel;

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    @Override
    public void start(final AgentContext context) throws Throwable {
        this.context = context;
        ClassLoader loader = context.targetClassLoader();
        Object chip = context.runtimeFacts().fact("chip").value();
        if (!"nxp".equals(chip) && !"8155".equals(chip)) {
            throw new IllegalStateException("Unsupported seat memory hardware");
        }
        String root = "nxp".equals(chip) ? NXP : QUALCOMM;
        Class<?> manager = Class.forName(root + ".model.SeatMemoryManager", false, loader);
        Class<?> surface =
                Class.forName(
                        root + ".vehicle.fragments.air_and_seat.MirrorMainView", false, loader);
        Class<?> support = Class.forName(root + ".vehicle.fragments.SupportUtils", false, loader);
        guest = new AgentGuestAccount(loader);
        final Method supportsMemory = support.getMethod("isSupportMemory");
        if (!Modifier.isStatic(supportsMemory.getModifiers())
                || supportsMemory.getReturnType() != boolean.class) {
            throw new NoSuchMethodException("Unsupported seat memory capability");
        }
        Method display = instanceVoid(surface, "initFirstStatusView");
        instanceVoid(surface, "saveSeatPosition", int.class);
        Method completed = instanceVoid(manager, "saveSeatPositionResult", int.class);
        Method upload = instanceVoid(manager, "upLoadMirrorState");
        panel = new VehicleRestoreSeatsPanel(surface);

        try {
            install(
                    upload,
                    new HookMethod() {
                        @Override
                        protected void before(HookParam call) {
                            if (savingGuestSlot.get() == call.thiz()) call.setResult(null);
                        }
                    });
            install(
                    completed,
                    new HookMethod() {
                        @Override
                        protected void before(HookParam call) {
                            if (active && call.<Integer>arg(0) == 1 && isGuest()) {
                                savingGuestSlot.set(call.thiz());
                            }
                        }

                        @Override
                        protected void after(HookParam call) {
                            savingGuestSlot.remove();
                        }
                    });
            install(
                    display,
                    new HookMethod() {
                        @Override
                        protected void before(HookParam call) throws IllegalAccessException {
                            panel.restore(call.thiz());
                        }

                        @Override
                        protected void after(HookParam call) throws ReflectiveOperationException {
                            if (active
                                    && call.throwable() == null
                                    && isGuest()
                                    && Boolean.TRUE.equals(supportsMemory.invoke(null))) {
                                panel.showDriving(call.thiz());
                            }
                        }
                    });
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

    private static Method instanceVoid(Class<?> type, String name, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = type.getDeclaredMethod(name, parameters);
        if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class) {
            throw new NoSuchMethodException(name);
        }
        return method;
    }

    private boolean isGuest() {
        try {
            return guest.confirmed();
        } catch (ReflectiveOperationException failure) {
            return false;
        }
    }

    private void install(Method target, HookMethod callback) {
        HookHandle handle = context.hooker().hook(target, callback);
        if (!handle.installed()) throw new IllegalStateException("Guest position hook unavailable");
        hooks.add(handle);
    }

    @Override
    public void stop() {
        active = false;
        AgentCleanup.unhookAllReverse(hooks);
        if (panel != null) {
            context.scheduler()
                    .runOnMainThreadAndWait(
                            new Runnable() {
                                @Override
                                public void run() {
                                    panel.restoreAll();
                                }
                            });
        }
    }
}
