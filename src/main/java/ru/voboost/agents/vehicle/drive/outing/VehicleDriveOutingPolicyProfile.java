package ru.voboost.agents.vehicle.drive.outing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import ru.voboost.agents.*;

/** Exact VehicleAir capability contract for the delayed Outing speed fallback. */
final class VehicleDriveOutingPolicyProfile {
    static final String PROFILE_ID = "vehicleair-outing-capability";
    static final String ADAPTER_ID = "registered-outing-speed-fallback";
    static final String PROCESS = "com.qinggan.app.vehicle";
    static final String LISTENER_CLASS = "com.qinggan.app.vehiclebase.ui97.VoiceListenerService$5";
    static final String FALLBACK_CLASS = LISTENER_CLASS + "$1";
    static final String SERVICE_CLASS = "com.qinggan.app.vehiclebase.ui97.VoiceListenerService";
    static final String ALTERNATE_SERVICE_CLASS =
            "com.qinggan.app.vehiclebase.ui.VoiceListenerService";
    static final String DRIVE_MANAGER_CLASS =
            "com.qinggan.app.vehiclebase.ui97.DriveModeViewManager";

    private VehicleDriveOutingPolicyProfile() {}

    static Capabilities resolve(ClassLoader loader) throws Exception {
        Class<?> fallback = Class.forName(FALLBACK_CLASS, false, loader);
        Class<?> listener = Class.forName(LISTENER_CLASS, false, loader);
        Class<?> service = Class.forName(SERVICE_CLASS, false, loader);
        Class<?> manager = Class.forName(DRIVE_MANAGER_CLASS, false, loader);
        Class<?> canBusListener = Class.forName("com.qinggan.canbus.CanBusListener", false, loader);
        Class<?> canBusManager = Class.forName("com.qinggan.canbus.CanBusManager", false, loader);
        Class<?> vehicleState = Class.forName("com.qinggan.canbus.VehicleState", false, loader);
        Class<?> dfState = Class.forName("com.qinggan.canbus.DFVehicleState", false, loader);

        Method fallbackRun = requirePublicInstance(fallback, "run", void.class);
        Method feedback =
                requirePublicInstance(
                        listener, "onVehicleStateChanged", void.class, vehicleState, int.class);
        Method acc =
                requirePublicInstance(canBusListener, "onAccStateChanged", void.class, int.class);
        Method getInstance = requirePublicStatic(canBusManager, "getInstance", canBusManager);
        Method getVehicleState =
                requirePublicInstance(canBusManager, "getVehicleState", int.class, vehicleState);
        Method getAccStatus = requirePublicInstance(canBusManager, "getAccStatus", int.class);
        Method setDriveMode = requirePublicInstance(manager, "setDriveMode", void.class, int.class);

        Field runnableOwner = requireField(fallback, "this$1", listener, true);
        Field listenerService = requireField(listener, "this$0", service, true);
        Field driveManager = requireField(service, "driveModeViewManager", manager, false);
        Field drivingModeSet = requireStaticField(dfState, "DRIVING_MODE_SET", vehicleState);
        Field modeChanged = requireStaticField(dfState, "BCM_DRIVEMODE_CHANGE", vehicleState);
        return new Capabilities(
                fallback,
                listener,
                fallbackRun,
                feedback,
                acc,
                getInstance,
                getVehicleState,
                getAccStatus,
                setDriveMode,
                runnableOwner,
                listenerService,
                driveManager,
                drivingModeSet.get(null),
                modeChanged.get(null));
    }

    private static Method requirePublicInstance(
            Class<?> owner, String name, Class<?> returns, Class<?>... parameters)
            throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        int modifiers = method.getModifiers();
        if (!Modifier.isPublic(modifiers)
                || Modifier.isStatic(modifiers)
                || method.getReturnType() != returns) {
            throw new NoSuchMethodException(owner.getName() + "#" + name + " shape");
        }
        method.setAccessible(true);
        return method;
    }

    private static Method requirePublicStatic(
            Class<?> owner, String name, Class<?> returns, Class<?>... parameters)
            throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        int modifiers = method.getModifiers();
        if (!Modifier.isPublic(modifiers)
                || !Modifier.isStatic(modifiers)
                || method.getReturnType() != returns) {
            throw new NoSuchMethodException(owner.getName() + "#" + name + " shape");
        }
        method.setAccessible(true);
        return method;
    }

    private static Field requireField(
            Class<?> owner, String name, Class<?> type, boolean requireFinal) throws Exception {
        Field field = owner.getDeclaredField(name);
        int modifiers = field.getModifiers();
        if (field.getType() != type
                || Modifier.isStatic(modifiers)
                || (requireFinal && !Modifier.isFinal(modifiers))) {
            throw new NoSuchFieldException(owner.getName() + "#" + name + " shape");
        }
        field.setAccessible(true);
        return field;
    }

    private static Field requireStaticField(Class<?> owner, String name, Class<?> type)
            throws Exception {
        Field field = owner.getDeclaredField(name);
        int modifiers = field.getModifiers();
        if (field.getType() != type
                || !Modifier.isPublic(modifiers)
                || !Modifier.isStatic(modifiers)) {
            throw new NoSuchFieldException(owner.getName() + "#" + name + " shape");
        }
        field.setAccessible(true);
        return field;
    }

    static final class Capabilities {
        final Class<?> fallbackClass;
        final Class<?> listenerClass;
        final Method fallbackRun;
        final Method feedback;
        final Method acc;
        final Method canBusGetInstance;
        final Method getVehicleState;
        final Method getAccStatus;
        final Method setDriveMode;
        final Field runnableOwner;
        final Field listenerService;
        final Field driveManager;
        final Object drivingModeSet;
        final Object modeChanged;

        Capabilities(
                Class<?> fallbackClass,
                Class<?> listenerClass,
                Method fallbackRun,
                Method feedback,
                Method acc,
                Method canBusGetInstance,
                Method getVehicleState,
                Method getAccStatus,
                Method setDriveMode,
                Field runnableOwner,
                Field listenerService,
                Field driveManager,
                Object drivingModeSet,
                Object modeChanged) {
            this.fallbackClass = fallbackClass;
            this.listenerClass = listenerClass;
            this.fallbackRun = fallbackRun;
            this.feedback = feedback;
            this.acc = acc;
            this.canBusGetInstance = canBusGetInstance;
            this.getVehicleState = getVehicleState;
            this.getAccStatus = getAccStatus;
            this.setDriveMode = setDriveMode;
            this.runnableOwner = runnableOwner;
            this.listenerService = listenerService;
            this.driveManager = driveManager;
            this.drivingModeSet = drivingModeSet;
            this.modeChanged = modeChanged;
        }
    }
}
