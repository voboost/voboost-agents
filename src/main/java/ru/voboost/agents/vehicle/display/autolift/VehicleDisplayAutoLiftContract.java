package ru.voboost.agents.vehicle.display.autolift;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.content.Context;
import android.view.View;

final class VehicleDisplayAutoLiftContract {
    private static final String APP = "com.qinggan.app.vehiclesetting.";
    private static final String APP_BASE = "com.qinggan.app.basevehiclesetting.";
    private static final String OEM_WIDGET = APP_BASE + "widgets.";

    final Method bind, resume, retire, getFragment, getRoot, getConfigs, getDriveData;
    final Method isResumed, isHidden;
    final Class<?> fragmentType;
    final Method isFree, isH97c, setListener, click, info, setChecked, getControl, getOn, getOff;
    final Method read, write;
    private final Method makeToast, showToast;
    final Field currentBinding, manager, module, switcher, listener;
    final Class<?> listenerType;
    final Object stockState, a9State;

    private VehicleDisplayAutoLiftContract(ClassLoader loader) throws ReflectiveOperationException {
        String drive = APP + "fragments.drivepreference.";
        Class<?> fragment = load(loader, drive + "DrivePreferenceFragment");
        fragmentType = fragment;
        Class<?> config = load(loader, drive + "DrivePreferenceConfigs");
        Class<?> binding = load(loader, APP + "databinding.FragmentDrivePreferenceBinding");
        Class<?> impl = load(loader, APP + "databinding.FragmentDrivePreferenceBindingImpl");
        Class<?> widget = load(loader, OEM_WIDGET + "HintSwitch");
        Class<?> canBus = load(loader, "com.qinggan.canbus.CanBusManager");
        Class<?> state = load(loader, "com.qinggan.canbus.VehicleState");
        Class<?> states = load(loader, "com.qinggan.canbus.DFVehicleState");
        listenerType = load(loader, OEM_WIDGET + "HintSwitchClickListener");
        if (!binding.isAssignableFrom(impl)
                || !View.class.isAssignableFrom(widget)
                || !listenerType.isInterface()
                || !listenerType.isAssignableFrom(fragment)) {
            throw new NoSuchMethodException("drive-preference-types");
        }

        bind = method(impl, "executeBindings", void.class);
        resume = fragment.getMethod("onResume");
        if (resume.getReturnType() != void.class) throw new NoSuchMethodException("onResume");
        retire = method(fragment, "clearFragmentData", void.class);
        getFragment = method(binding, "getFragment", fragment);
        getRoot = binding.getMethod("getRoot");
        isResumed = fragment.getMethod("isResumed");
        isHidden = fragment.getMethod("isHidden");
        if (isHidden.getReturnType() != boolean.class) throw new NoSuchMethodException("isHidden");
        if (isResumed.getReturnType() != boolean.class)
            throw new NoSuchMethodException("isResumed");
        if (getRoot.getReturnType() != View.class) throw new NoSuchMethodException("getRoot");
        getConfigs = method(binding, "getConfigs", config);
        getDriveData = method(binding, "getDriveData", load(loader, drive + "DrivePreferenceData"));
        isFree = method(config, "isDoFengH97acd", boolean.class);
        isH97c = method(config, "isDoFengH97c", boolean.class);
        setListener = method(widget, "setSwitchClickListener", void.class, listenerType);
        click = method(listenerType, "onHintSwitchClick", void.class, state, int.class);
        info = method(listenerType, "onHintInfoBookClick", void.class, state);
        setChecked = method(widget, "setChecked", void.class, boolean.class);
        getControl = method(widget, "getControlVehicle", state);
        getOn = method(widget, "getOnValue", int.class);
        getOff = method(widget, "getOffValue", int.class);
        read = method(canBus, "getVehicleState", int.class, state);
        write = method(canBus, "setVehicleState", int.class, state, int.class);
        Class<?> toastFactory = load(loader, "com.pateo.material.dialog.QGToast");
        Class<?> toastDialog = load(loader, "com.pateo.material.dialog.DelayDialog");
        makeToast =
                toastFactory.getDeclaredMethod(
                        "makeText", Context.class, CharSequence.class, long.class);
        showToast = toastDialog.getDeclaredMethod("show");
        if (!Modifier.isPublic(makeToast.getModifiers())
                || !Modifier.isStatic(makeToast.getModifiers())
                || makeToast.getReturnType() != toastDialog
                || !Modifier.isPublic(showToast.getModifiers())
                || Modifier.isStatic(showToast.getModifiers())
                || showToast.getReturnType() != void.class) {
            throw new NoSuchMethodException("display-auto-lift-toast-contract");
        }
        currentBinding = field(fragment, "binding", binding);
        manager = field(fragment, "canBusManager", canBus);
        module = field(binding, "fragmentAutoScreenModule", View.class);
        switcher = field(binding, "fragmentAutoScreenSwitch", widget);
        listener = field(widget, "switchClickListener", listenerType);
        stockState = state.cast(states.getField("SCREEN_AUTO_LIFT_SWITCH").get(null));
        a9State = state.cast(states.getField("SCREEN_AUTO_LIFT_CTRL").get(null));
        if (stockState == null || a9State == null || stockState == a9State) {
            throw new NoSuchFieldException("display-auto-lift-state");
        }
    }

    static VehicleDisplayAutoLiftContract probe(ClassLoader loader)
            throws ReflectiveOperationException {
        return new VehicleDisplayAutoLiftContract(loader);
    }

    Object findCurrentCachedBinding() {
        try {
            Class<?> cache = load(fragmentType.getClassLoader(), APP_BASE + "CacheBinding");
            Method getBinding = cache.getDeclaredMethod("getBinding", String.class);
            Method getView = fragmentType.getMethod("getView");
            if (!Modifier.isPublic(getBinding.getModifiers())
                    || !Modifier.isStatic(getBinding.getModifiers())
                    || getBinding.getReturnType() != getRoot.getDeclaringClass()
                    || Modifier.isStatic(getView.getModifiers())
                    || getView.getReturnType() != View.class) return null;
            Object binding = getBinding.invoke(null, fragmentType.getSimpleName());
            if (binding == null || binding.getClass() != bind.getDeclaringClass()) return null;
            Object fragment = getFragment.invoke(binding);
            if (fragment == null
                    || currentBinding.get(fragment) != binding
                    || !(Boolean) isResumed.invoke(fragment)
                    || (Boolean) isHidden.invoke(fragment)) return null;
            View root = (View) getRoot.invoke(binding);
            return root != null && root == getView.invoke(fragment) && root.isAttachedToWindow()
                    ? binding
                    : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // OEM may bind directly without a cached entry. The normal hooks still cover it.
            return null;
        }
    }

    int readState(Object manager) throws ReflectiveOperationException {
        return (Integer) read.invoke(manager, a9State);
    }

    boolean sendState(Object manager, int value) throws ReflectiveOperationException {
        return (Integer) write.invoke(manager, a9State, value) == 0;
    }

    void showFailureToast(Context context, CharSequence text) throws ReflectiveOperationException {
        Object toast = makeToast.invoke(null, context, text, 3000L);
        showToast.invoke(toast);
    }

    private static Class<?> load(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... types)
            throws ReflectiveOperationException {
        Method value = owner.getDeclaredMethod(name, types);
        if (value.getReturnType() != result) throw new NoSuchMethodException(name + "-result");
        value.setAccessible(true);
        return value;
    }

    private static Field field(Class<?> owner, String name, Class<?> expected)
            throws ReflectiveOperationException {
        Field value = owner.getDeclaredField(name);
        if (!expected.isAssignableFrom(value.getType())) {
            throw new NoSuchFieldException(name + "-type");
        }
        value.setAccessible(true);
        return value;
    }
}
