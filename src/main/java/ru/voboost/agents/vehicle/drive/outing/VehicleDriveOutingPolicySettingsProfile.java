package ru.voboost.agents.vehicle.drive.outing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.content.Context;

import ru.voboost.agents.*;

/** Exact VehicleSetting capability contract for the stock Drv pref Settings button. */
final class VehicleDriveOutingPolicySettingsProfile {
    static final String PROFILE_ID = "vehiclesetting-outing-ui-capability";
    static final String ADAPTER_ID = "drive-preference-outing-editor";
    static final String PROCESS = "com.qinggan.app.vehiclesetting";
    static final String FRAGMENT_CLASS =
            "com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceFragment";

    private VehicleDriveOutingPolicySettingsProfile() {}

    static Capabilities resolve(ClassLoader loader) throws Exception {
        Class<?> fragment = Class.forName(FRAGMENT_CLASS, false, loader);
        Class<?> binding =
                Class.forName(
                        "com.qinggan.app.vehiclesetting.databinding.FragmentDrivePreferenceBinding",
                        false,
                        loader);
        Class<?> data =
                Class.forName(
                        "com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceData",
                        false,
                        loader);
        requireSurfaceMethods(fragment);
        Method getContext = fragment.getMethod("getContext");
        if (Modifier.isStatic(getContext.getModifiers())
                || !Context.class.isAssignableFrom(getContext.getReturnType())) {
            throw new NoSuchMethodException(FRAGMENT_CLASS + "#getContext shape");
        }
        Field bindingField = fragment.getDeclaredField("binding");
        if (bindingField.getType() != binding || Modifier.isStatic(bindingField.getModifiers())) {
            throw new NoSuchFieldException(FRAGMENT_CLASS + "#binding shape");
        }
        Method getDriveData = binding.getMethod("getDriveData");
        if (Modifier.isStatic(getDriveData.getModifiers())
                || getDriveData.getReturnType() != data) {
            throw new NoSuchMethodException(binding.getName() + "#getDriveData shape");
        }
        Method getDriveMode = data.getDeclaredMethod("getDriveMode");
        if (!Modifier.isPublic(getDriveMode.getModifiers())
                || Modifier.isStatic(getDriveMode.getModifiers())
                || getDriveMode.getReturnType() != int.class) {
            throw new NoSuchMethodException(data.getName() + "#getDriveMode shape");
        }
        getContext.setAccessible(true);
        bindingField.setAccessible(true);
        getDriveData.setAccessible(true);
        getDriveMode.setAccessible(true);
        return new Capabilities(fragment, getContext, bindingField, getDriveData, getDriveMode);
    }

    static void requireSurfaceMethods(Class<?> fragment) throws Exception {
        Method initialized = fragment.getDeclaredMethod("initFinishCallback");
        int initializedModifiers = initialized.getModifiers();
        if (Modifier.isStatic(initializedModifiers)
                || (!Modifier.isPublic(initializedModifiers)
                        && !Modifier.isProtected(initializedModifiers))
                || initialized.getReturnType() != void.class) {
            throw new NoSuchMethodException(fragment.getName() + "#initFinishCallback shape");
        }
        requirePublicVoid(fragment.getMethod("setDriveMode", int.class));
        requirePublicVoid(fragment.getMethod("onDestroyView"));
    }

    private static void requirePublicVoid(Method method) throws NoSuchMethodException {
        if (!Modifier.isPublic(method.getModifiers())
                || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != void.class) {
            throw new NoSuchMethodException(method.toString() + " shape");
        }
    }

    static final class Capabilities {
        final Class<?> fragmentClass;
        final Method getContext;
        final Field binding;
        final Method getDriveData;
        final Method getDriveMode;

        Capabilities(
                Class<?> fragmentClass,
                Method getContext,
                Field binding,
                Method getDriveData,
                Method getDriveMode) {
            this.fragmentClass = fragmentClass;
            this.getContext = getContext;
            this.binding = binding;
            this.getDriveData = getDriveData;
            this.getDriveMode = getDriveMode;
        }
    }
}
