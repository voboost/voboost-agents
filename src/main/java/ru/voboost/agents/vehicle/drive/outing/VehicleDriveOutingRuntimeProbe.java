package ru.voboost.agents.vehicle.drive.outing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

import android.app.Service;
import android.os.IBinder;

/** Process-local semantic probe. Firmware names, versions and hashes are deliberately absent. */
final class VehicleDriveOutingRuntimeProbe {
    interface Resolver<T> {
        T resolve() throws Exception;
    }

    private VehicleDriveOutingRuntimeProbe() {}

    static VehicleDriveOutingPolicyProfile.Capabilities requireVehicle(
            String process, String packageName, final ClassLoader loader) throws Exception {
        return require(
                VehicleDriveOutingPolicyProfile.PROCESS,
                process,
                packageName,
                new Resolver<VehicleDriveOutingPolicyProfile.Capabilities>() {
                    @Override
                    public VehicleDriveOutingPolicyProfile.Capabilities resolve() throws Exception {
                        return VehicleDriveOutingPolicyProfile.resolve(loader);
                    }
                });
    }

    /** Main-thread observer and snapshot of services created in this process. */
    static final class ServiceLifecycle {
        final Method create;
        final Method stop;
        final Resolver<Map<String, Object>> services;

        ServiceLifecycle(Method create, Method stop, Resolver<Map<String, Object>> services) {
            this.create = create;
            this.stop = stop;
            this.services = services;
        }

        static ServiceLifecycle resolve(ClassLoader loader) throws Exception {
            Class<?> thread = Class.forName("android.app.ActivityThread", false, loader);
            Class<?> createData =
                    Class.forName("android.app.ActivityThread$CreateServiceData", false, loader);
            final Method current = thread.getDeclaredMethod("currentActivityThread");
            final Field services = thread.getDeclaredField("mServices");
            Method create = thread.getDeclaredMethod("handleCreateService", createData);
            Method stop = thread.getDeclaredMethod("handleStopService", IBinder.class);
            if (current.getReturnType() != thread
                    || !Modifier.isStatic(current.getModifiers())
                    || !Map.class.isAssignableFrom(services.getType())
                    || Modifier.isStatic(services.getModifiers())
                    || !isInstanceVoid(create)
                    || !isInstanceVoid(stop)) {
                throw new IllegalStateException("outing-service-lifecycle-shape");
            }
            current.setAccessible(true);
            services.setAccessible(true);
            create.setAccessible(true);
            stop.setAccessible(true);
            return new ServiceLifecycle(
                    create,
                    stop,
                    new Resolver<Map<String, Object>>() {
                        @Override
                        public Map<String, Object> resolve() throws Exception {
                            Object owner = current.invoke(null);
                            if (owner == null) return null;
                            Map<?, ?> registered = (Map<?, ?>) services.get(owner);
                            if (registered == null) return null;
                            Map<String, Object> instances = new HashMap<>();
                            // AOSP 9/11 inserts after onCreate and removes on stop, on main.
                            for (Object value : registered.values()) {
                                if (!(value instanceof Service)) return null;
                                String name = value.getClass().getName();
                                if (instances.put(name, value) != null
                                        && VehicleDriveOutingPolicyProfile.SERVICE_CLASS.equals(
                                                name)) {
                                    return null;
                                }
                            }
                            return instances;
                        }
                    });
        }

        private static boolean isInstanceVoid(Method method) {
            return method.getReturnType() == void.class
                    && !Modifier.isStatic(method.getModifiers());
        }
    }

    static VehicleDriveOutingPolicySettingsProfile.Capabilities requireSettings(
            String process, String packageName, final ClassLoader loader) throws Exception {
        return require(
                VehicleDriveOutingPolicySettingsProfile.PROCESS,
                process,
                packageName,
                new Resolver<VehicleDriveOutingPolicySettingsProfile.Capabilities>() {
                    @Override
                    public VehicleDriveOutingPolicySettingsProfile.Capabilities resolve()
                            throws Exception {
                        return VehicleDriveOutingPolicySettingsProfile.resolve(loader);
                    }
                });
    }

    static <T> T require(
            String expectedProcess,
            String observedProcess,
            String observedPackage,
            Resolver<T> resolver)
            throws Exception {
        if (expectedProcess == null
                || !expectedProcess.equals(observedProcess)
                || !expectedProcess.equals(observedPackage)) {
            throw new IllegalStateException(
                    "outing-runtime-process-mismatch: expected="
                            + expectedProcess
                            + " observed="
                            + observedProcess
                            + " package="
                            + observedPackage);
        }
        if (resolver == null) throw new IllegalStateException("outing-runtime-resolver-missing");
        T capabilities = resolver.resolve();
        if (capabilities == null) {
            throw new IllegalStateException("outing-runtime-semantic-contract-incomplete");
        }
        return capabilities;
    }
}
