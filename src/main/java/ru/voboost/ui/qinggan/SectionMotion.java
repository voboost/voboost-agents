package ru.voboost.ui.qinggan;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import android.animation.LayoutTransition;
import android.view.View;
import android.view.ViewGroup;

import ru.voboost.agents.AgentContractFailures;

/** Per-section access to the host's native height animation. */
final class SectionMotion implements View.OnAttachStateChangeListener {
    interface Animation {
        boolean show(boolean visible);

        boolean cancel(boolean visible);
    }

    interface Fallback {
        void activate(boolean visible);

        void show(boolean visible);

        void cancel(boolean visible);
    }

    private final Animation animation;
    private final Fallback fallback;
    private boolean visible;
    private boolean nativeEnabled = true;

    SectionMotion(Animation animation, Fallback fallback, boolean visible) {
        this.animation = animation;
        this.fallback = fallback;
        this.visible = visible;
    }

    void update(boolean next) {
        if (visible == next) return;
        boolean previous = visible;
        visible = next;
        if (nativeEnabled && !animation.cancel(previous)) {
            disable();
            return;
        }
        if (nativeEnabled) {
            if (!animation.show(next)) {
                animation.cancel(next);
                disable();
            }
        } else {
            fallback.show(next);
        }
    }

    private void disable() {
        nativeEnabled = false;
        fallback.activate(visible);
    }

    @Override
    public void onViewAttachedToWindow(View view) {}

    @Override
    public void onViewDetachedFromWindow(View view) {
        if (nativeEnabled) {
            if (!animation.cancel(visible)) disable();
        } else {
            fallback.cancel(visible);
        }
    }

    static SectionMotion create(final ViewGroup module, final View content, boolean visible) {
        try {
            Class<?> type =
                    Class.forName(
                            "com.qinggan.setting.netlib.utils.AnimUtil",
                            false,
                            content.getContext().getClassLoader());
            Constructor<?> constructor = type.getConstructor();
            Method expand = method(type, "expand", View.class);
            Method collapse = method(type, "collapse", View.class);
            Method cancelExpand = method(type, "cancelExpand");
            Method cancelCollapse = method(type, "cancelCollapse");
            Object instance = constructor.newInstance();
            SectionMotion motion =
                    new SectionMotion(
                            new NativeAnimation(
                                    content,
                                    instance,
                                    expand,
                                    collapse,
                                    cancelExpand,
                                    cancelCollapse),
                            new Fallback() {
                                @Override
                                public void activate(boolean value) {
                                    settle(content, value);
                                    LayoutTransition transition = new LayoutTransition();
                                    transition.enableTransitionType(LayoutTransition.CHANGING);
                                    module.setLayoutTransition(transition);
                                }

                                @Override
                                public void show(boolean value) {
                                    content.setVisibility(value ? View.VISIBLE : View.GONE);
                                }

                                @Override
                                public void cancel(boolean value) {
                                    settle(content, value);
                                }
                            },
                            visible);
            content.addOnAttachStateChangeListener(motion);
            return motion;
        } catch (InvocationTargetException e) {
            AgentContractFailures.rethrowIfFatal(e.getCause());
            return null;
        } catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            return null;
        }
    }

    static Method method(Class<?> type, String name, Class<?>... arguments)
            throws NoSuchMethodException {
        Method method = type.getMethod(name, arguments);
        if (method.getReturnType() != Void.TYPE || Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException(name);
        return method;
    }

    static boolean invoke(Object instance, Method method, Object... arguments) {
        try {
            method.invoke(instance, arguments);
            return true;
        } catch (InvocationTargetException e) {
            AgentContractFailures.rethrowIfFatal(e.getCause());
            return false;
        } catch (ReflectiveOperationException | IllegalArgumentException | SecurityException e) {
            return false;
        }
    }

    private static void settle(View content, boolean visible) {
        content.clearAnimation();
        ViewGroup.LayoutParams params = content.getLayoutParams();
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        content.setLayoutParams(params);
        content.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private static final class NativeAnimation implements Animation {
        private final View content;
        private final Object instance;
        private final Method expand, collapse, cancelExpand, cancelCollapse;

        NativeAnimation(
                View content,
                Object instance,
                Method expand,
                Method collapse,
                Method cancelExpand,
                Method cancelCollapse) {
            this.content = content;
            this.instance = instance;
            this.expand = expand;
            this.collapse = collapse;
            this.cancelExpand = cancelExpand;
            this.cancelCollapse = cancelCollapse;
        }

        @Override
        public boolean cancel(boolean visible) {
            boolean first = invoke(instance, cancelExpand);
            boolean second = invoke(instance, cancelCollapse);
            settle(content, visible);
            return first && second;
        }

        @Override
        public boolean show(boolean visible) {
            return invoke(instance, visible ? expand : collapse, content);
        }
    }
}
