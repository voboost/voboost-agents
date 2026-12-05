package ru.voboost.agents.vehicle.drive.forcedev;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import android.os.Bundle;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

final class VehicleDriveForcedEvMemory implements AutoCloseable {
    private static final String ACCOUNT = "com.qinggan.app.vehiclesetting.accountdata.";
    private final List<HookHandle> hooks = new ArrayList<>();
    private final ThreadLocal<Boolean> restoring = new ThreadLocal<>();

    static int savedMode(int encoded, int actual, boolean enabled) {
        return enabled && actual == 5 && encoded == 2 ? 5 : encoded;
    }

    static int outgoingMode(int mode, boolean restoreForcedEv) {
        return restoreForcedEv && mode == 2 ? 5 : mode;
    }

    void install(AgentContext context, Object state, BooleanSupplier active, BooleanSupplier on)
            throws ReflectiveOperationException {
        ClassLoader loader = context.targetClassLoader();
        Class<?> memory = Class.forName(ACCOUNT + "VehicleMemoryManager", false, loader);
        Class<?> bean = Class.forName(ACCOUNT + "VehicleSettingBean", false, loader);
        Class<?> manager = Class.forName("com.qinggan.canbus.CanBusManager", false, loader);
        Class<?> stateType = Class.forName("com.qinggan.canbus.VehicleState", false, loader);
        Method parse = memory.getDeclaredMethod("parseVehicleData", boolean.class);
        Method sync = memory.getDeclaredMethod("syncCacheToCan", bean, boolean.class);
        Method write =
                manager.getMethod(
                        "setVehicleAndAirConditionBundleState", Bundle.class, Bundle.class);
        Method read = manager.getMethod("getVehicleState", stateType);
        Method unsupported = memory.getMethod("shouldRejectForNotSupport", stateType);
        Field bus = memory.getDeclaredField("mCanBusManager");
        Field changed = memory.getField("mVehicleStateMap");
        Field socMode = bean.getField("socMode");
        if (parse.getReturnType() != bean
                || sync.getReturnType() != void.class
                || write.getReturnType() != int.class
                || read.getReturnType() != int.class
                || unsupported.getReturnType() != boolean.class
                || bus.getType() != manager
                || !java.lang.reflect.Modifier.isStatic(changed.getModifiers())
                || !Map.class.isAssignableFrom(changed.getType())
                || socMode.getType() != int.class
                || !stateType.isInstance(state)) {
            throw new NoSuchMethodException("forced-ev-profile-contract");
        }
        bus.setAccessible(true);
        String key = state.toString();
        if (!"IVI_SOC_MODESET".equals(key)) throw new NoSuchFieldException("forced-ev-profile-key");
        add(
                context.hooker()
                        .hook(
                                write,
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam call) {
                                        if (!Boolean.TRUE.equals(restoring.get())
                                                || !on.getAsBoolean()) return;
                                        Bundle payload = call.arg(1);
                                        if (payload == null || payload.getInt(key, -1) != 2) return;
                                        Bundle updated = new Bundle(payload);
                                        updated.putInt(key, outgoingMode(2, true));
                                        call.args()[2] = updated;
                                    }
                                }));
        add(
                context.hooker()
                        .hook(
                                sync,
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam call) throws Throwable {
                                        Boolean previous = restoring.get();
                                        restoring.set(true);
                                        try {
                                            call.setResult(call.invokeOriginal(call.args()));
                                        } finally {
                                            if (previous == null) restoring.remove();
                                            else restoring.set(previous);
                                        }
                                    }
                                }));
        add(
                context.hooker()
                        .hook(
                                parse,
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam call) throws Throwable {
                                        boolean saveMode = false;
                                        try {
                                            saveMode =
                                                    active.getAsBoolean()
                                                            && (Boolean.TRUE.equals(call.arg(0))
                                                                    || ((Map<?, ?>)
                                                                                    changed.get(
                                                                                            null))
                                                                            .containsKey(state))
                                                            && !Boolean.TRUE.equals(
                                                                    unsupported.invoke(
                                                                            call.thiz(), state));
                                        } catch (ReflectiveOperationException failure) {
                                            profileReadUnavailable();
                                        }
                                        Object result = call.invokeOriginal(call.args());
                                        if (saveMode && result != null && active.getAsBoolean()) {
                                            try {
                                                int actual =
                                                        (Integer)
                                                                read.invoke(
                                                                        bus.get(call.thiz()),
                                                                        state);
                                                int encoded = socMode.getInt(result);
                                                socMode.setInt(
                                                        result, savedMode(encoded, actual, true));
                                            } catch (ReflectiveOperationException failure) {
                                                profileReadUnavailable();
                                            }
                                        }
                                        call.setResult(result);
                                    }
                                }));
    }

    private static void profileReadUnavailable() {
        AgentDiagnostics.debug("vehicle-drive-forced-ev", "profile.save", "read-unavailable");
    }

    private void add(HookHandle hook) {
        if (!hook.installed()) throw new IllegalStateException("forced-ev-profile-hook");
        hooks.add(hook);
    }

    @Override
    public void close() {
        for (int i = hooks.size() - 1; i >= 0; i--) hooks.get(i).unhook();
        hooks.clear();
    }
}
