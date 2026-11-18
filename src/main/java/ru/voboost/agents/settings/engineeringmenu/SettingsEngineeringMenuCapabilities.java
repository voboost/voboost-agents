package ru.voboost.agents.settings.engineeringmenu;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Complete exact reflective surface required before the validation hook is installed. */
final class SettingsEngineeringMenuCapabilities {
    static final String VALIDATION_VIEW = "com.qinggan.app.setting.widget.ValidationView";
    static final String MAIN_ACTIVITY = "com.qinggan.app.setting.activity.MainActivity";
    private static final String ANDROID_ACTIVITY = "android.app.Activity";

    final Class<?> validationViewClass;
    final Method showValidationView;
    final Field validationViewType;
    final Method goEngActivity;
    final Method goClientEngActivity;
    final Field activity;
    final Method isFinishing;
    final Method isDestroyed;

    private SettingsEngineeringMenuCapabilities(
            Class<?> validationViewClass,
            Method showValidationView,
            Field validationViewType,
            Method goEngActivity,
            Method goClientEngActivity,
            Field activity,
            Method isFinishing,
            Method isDestroyed) {
        this.validationViewClass = validationViewClass;
        this.showValidationView = showValidationView;
        this.validationViewType = validationViewType;
        this.goEngActivity = goEngActivity;
        this.goClientEngActivity = goClientEngActivity;
        this.activity = activity;
        this.isFinishing = isFinishing;
        this.isDestroyed = isDestroyed;
    }

    static SettingsEngineeringMenuCapabilities resolve(ClassLoader loader) throws Exception {
        Class<?> validationView = Class.forName(VALIDATION_VIEW, false, loader);
        Class<?> mainActivity = Class.forName(MAIN_ACTIVITY, false, loader);
        Class<?> androidActivity = Class.forName(ANDROID_ACTIVITY, false, loader);
        return resolve(validationView, mainActivity, androidActivity);
    }

    static SettingsEngineeringMenuCapabilities resolveForTesting(
            Class<?> validationView, Class<?> mainActivity, Class<?> activityBase)
            throws Exception {
        return resolve(validationView, mainActivity, activityBase);
    }

    private static SettingsEngineeringMenuCapabilities resolve(
            Class<?> validationView, Class<?> mainActivity, Class<?> activityBase)
            throws Exception {
        if (validationView == null || mainActivity == null || activityBase == null) {
            throw new NoSuchMethodException("engineering-class-missing");
        }
        if (!activityBase.isAssignableFrom(mainActivity)) {
            throw new NoSuchFieldException("engineering-main-activity-type-mismatch");
        }

        Method show = validationView.getDeclaredMethod("showValidationView");
        Field type = validationView.getDeclaredField("VALIDATIONVIEWTYPE");
        Method hardware = validationView.getDeclaredMethod("goEngActivity");
        Method client = validationView.getDeclaredMethod("goClientEngActivity");
        Field currentActivity = validationView.getDeclaredField("activity");
        Method finishing = activityBase.getMethod("isFinishing");
        Method destroyed = activityBase.getMethod("isDestroyed");

        requireMethod(show, Modifier.PUBLIC);
        requireField(type, Modifier.PUBLIC | Modifier.STATIC, int.class);
        requireMethod(hardware, Modifier.PRIVATE);
        requireMethod(client, Modifier.PRIVATE);
        requireField(currentActivity, Modifier.PRIVATE, mainActivity);
        requireBooleanInstance(finishing);
        requireBooleanInstance(destroyed);

        type.setAccessible(true);
        hardware.setAccessible(true);
        client.setAccessible(true);
        currentActivity.setAccessible(true);
        return new SettingsEngineeringMenuCapabilities(
                validationView,
                show,
                type,
                hardware,
                client,
                currentActivity,
                finishing,
                destroyed);
    }

    private static void requireMethod(Method method, int exactModifiers)
            throws NoSuchMethodException {
        if (method.getModifiers() != exactModifiers
                || method.getReturnType() != void.class
                || method.getParameterTypes().length != 0) {
            throw new NoSuchMethodException(
                    "engineering-method-shape-mismatch:" + method.getName());
        }
    }

    private static void requireBooleanInstance(Method method) throws NoSuchMethodException {
        if (Modifier.isStatic(method.getModifiers())
                || !Modifier.isPublic(method.getModifiers())
                || method.getReturnType() != boolean.class
                || method.getParameterTypes().length != 0) {
            throw new NoSuchMethodException("activity-state-method-shape-mismatch");
        }
    }

    private static void requireField(Field field, int exactModifiers, Class<?> exactType)
            throws NoSuchFieldException {
        if (field.getModifiers() != exactModifiers || field.getType() != exactType) {
            throw new NoSuchFieldException("engineering-field-shape-mismatch:" + field.getName());
        }
    }

    int validationType() throws Exception {
        return validationViewType.getInt(null);
    }

    Object currentActivity(Object receiver) throws Exception {
        return activity.get(receiver);
    }

    boolean usableActivity(Object candidate) throws Exception {
        if (candidate == null || activity.getType() != candidate.getClass()) return false;
        return !((Boolean) isFinishing.invoke(candidate)).booleanValue()
                && !((Boolean) isDestroyed.invoke(candidate)).booleanValue();
    }

    void openHardware(Object receiver) throws Exception {
        goEngActivity.invoke(receiver);
    }

    void openClient(Object receiver) throws Exception {
        goClientEngActivity.invoke(receiver);
    }
}
