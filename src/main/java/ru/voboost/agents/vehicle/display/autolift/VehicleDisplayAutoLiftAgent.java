package ru.voboost.agents.vehicle.display.autolift;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.TextView;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentStopMode;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.ui.Lang;

/** Uses the OEM Drive Preferences row with the A9 CAN command and feedback. */
public final class VehicleDisplayAutoLiftAgent implements Agent {
    private static final String ID = "vehicle-display-auto-lift";
    private static final String CAN_WRITE = "com.qinggan.permission.WRITE_CANBUS";
    static final int ON = 1;
    static final int OFF = 2;
    private static final long READBACK_MS = 3000;

    private final List<HookHandle> hooks = new ArrayList<>();
    private AgentContext context;
    private VehicleDisplayAutoLiftContract contract;
    private volatile boolean running, enabled;

    // View ownership is confined to the main thread.
    private Object currentBinding;
    private Surface owned;

    static final class Choice {
        int selected;
        boolean waiting;

        void begin(int requested) {
            selected = requested;
            waiting = true;
        }

        boolean holdsSelection() {
            return validState(selected);
        }

        boolean blocksStockChecked(boolean checked) {
            return holdsSelection() && checked != (selected == ON);
        }

        boolean complete(int feedback) {
            waiting = false;
            if (feedback != selected) return false;
            selected = 0;
            return true;
        }
    }

    private final class Surface implements InvocationHandler, View.OnAttachStateChangeListener {
        final Object binding, fragment, manager;
        final View module, switcher;
        final CompoundButton button;
        final Object original, replacement;
        final Handler handler = new Handler(Looper.getMainLooper());
        boolean stockChecked;
        TextView modifiedTitle;
        CharSequence originalTitle, appliedTitle;
        final Choice choice = new Choice();
        boolean wasEnabled;
        final Runnable refresh =
                new Runnable() {
                    @Override
                    public void run() {
                        readBack(Surface.this);
                    }
                };

        Surface(
                Object binding,
                Object fragment,
                Object manager,
                View module,
                View switcher,
                CompoundButton button,
                Object original) {
            this.binding = binding;
            this.fragment = fragment;
            this.manager = manager;
            this.module = module;
            this.switcher = switcher;
            this.button = button;
            this.original = original;
            stockChecked = button.isChecked();
            replacement =
                    Proxy.newProxyInstance(
                            contract.listenerType.getClassLoader(),
                            new Class<?>[] {contract.listenerType},
                            this);
        }

        @Override
        public void onViewAttachedToWindow(View view) {}

        @Override
        public void onViewDetachedFromWindow(View view) {
            if (view == module && owned == this) {
                if (currentBinding == binding) currentBinding = null;
                release();
            }
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                if ("equals".equals(method.getName())) return proxy == args[0];
                if ("toString".equals(method.getName())) return "VoboostDrivePreferenceAutoLift";
            }
            if (!running || !enabled || owned != this || !switcher.isAttachedToWindow())
                return null;
            if (method.equals(contract.click) && args[0] == contract.stockState) {
                writeFromSwitch(this, (Integer) args[1]);
            } else if (method.equals(contract.info) && args[0] == contract.stockState) {
                method.invoke(original, args);
            }
            return null;
        }
    }

    @Override
    public AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    @Override
    public void start(AgentContext context) {
        this.context = context;
        enabled = isEnabled(context.config());
        try {
            contract = VehicleDisplayAutoLiftContract.probe(context.targetClassLoader());
            install(
                    contract.bind,
                    new HookMethod() {
                        @Override
                        protected void after(HookParam param) {
                            if (running && param.throwable() == null) afterBind(param.thiz());
                        }
                    });
            install(
                    contract.resume,
                    new HookMethod() {
                        @Override
                        protected void after(HookParam param) {
                            Object fragment = param.thiz();
                            if (!running
                                    || param.throwable() != null
                                    || !contract.fragmentType.isInstance(fragment)) return;
                            try {
                                Object binding = contract.currentBinding.get(fragment);
                                if (binding != null) afterBind(binding);
                            } catch (ReflectiveOperationException failure) {
                                log("screen.resume", failure);
                            }
                        }
                    });
            install(
                    contract.setChecked,
                    new HookMethod() {
                        @Override
                        protected void before(HookParam param) {
                            Surface surface = owned;
                            if (running
                                    && enabled
                                    && surface != null
                                    && param.thiz() == surface.switcher
                                    && surface.choice.blocksStockChecked(param.<Boolean>arg(0))) {
                                param.setResult(null);
                            }
                        }
                    });
            HookMethod release =
                    new HookMethod() {
                        @Override
                        protected void before(HookParam param) {
                            releaseFragment(param.thiz());
                        }
                    };
            install(contract.retire, release);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            AgentCleanup.unhookAllReverse(hooks);
            throw new IllegalStateException(
                    "drive-preference auto-lift contract unavailable", failure);
        }
        running = true;
        if (enabled) {
            final VehicleDisplayAutoLiftContract started = contract;
            context.scheduler()
                    .runOnMainThread(
                            new Runnable() {
                                @Override
                                public void run() {
                                    if (!running
                                            || !enabled
                                            || owned != null
                                            || contract != started) return;
                                    Object binding = started.findCurrentCachedBinding();
                                    if (binding != null) afterBind(binding);
                                }
                            });
        }
    }

    private void install(Method method, HookMethod callback) {
        HookHandle hook = context.hooker().hook(method, callback);
        if (!hook.installed()) throw new IllegalStateException("drive-preference hook unavailable");
        hooks.add(hook);
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        enabled = isEnabled(config);
        if (!running) return;
        context.scheduler()
                .runOnMainThread(
                        new Runnable() {
                            @Override
                            public void run() {
                                if (!running || !enabled) release();
                                else if (currentBinding != null) afterBind(currentBinding);
                            }
                        });
    }

    @Override
    public void stop() {
        running = false;
        try {
            if (context != null) {
                context.scheduler()
                        .runOnMainThreadAndWait(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        currentBinding = null;
                                        release();
                                    }
                                });
            }
        } finally {
            AgentCleanup.unhookAllReverse(hooks);
        }
    }

    private void afterBind(Object binding) {
        try {
            Object fragment = contract.getFragment.invoke(binding);
            if (!isActiveBinding(fragment, binding)) return;
            if (currentBinding != binding) {
                release();
                currentBinding = binding;
            }
            if (!enabled) return;
            if (owned != null) {
                if (contract.listener.get(owned.switcher) == owned.original) {
                    owned.stockChecked = owned.button.isChecked();
                }
                sync(owned);
                return;
            }
            Surface surface = resolve(binding, fragment);
            if (surface == null) return;
            int state = read(surface);
            if (!validState(state)) return;
            owned = surface;
            surface.module.addOnAttachStateChangeListener(surface);
            apply(surface, state);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            release();
            log("screen.bind", failure);
        }
    }

    private boolean isActiveBinding(Object fragment, Object binding)
            throws ReflectiveOperationException {
        return fragment != null
                && contract.currentBinding.get(fragment) == binding
                && (Boolean) contract.isResumed.invoke(fragment)
                && !(Boolean) contract.isHidden.invoke(fragment);
    }

    private Surface resolve(Object binding, Object fragment) throws ReflectiveOperationException {
        Object config = contract.getConfigs.invoke(binding);
        if (config == null
                || contract.getDriveData.invoke(binding) == null
                || !(Boolean) contract.isFree.invoke(config)
                || (Boolean) contract.isH97c.invoke(config)) {
            return null;
        }
        View root = (View) contract.getRoot.invoke(binding);
        View module = (View) contract.module.get(binding);
        View switcher = (View) contract.switcher.get(binding);
        Object manager = contract.manager.get(fragment);
        if (root == null
                || module == null
                || switcher == null
                || manager == null
                || root.getContext().checkSelfPermission(CAN_WRITE)
                        != PackageManager.PERMISSION_GRANTED
                || find(root, "fragment_auto_screen_module") != module
                || find(module, "fragment_auto_screen_switch") != switcher
                || module.getVisibility() != View.GONE
                || contract.listener.get(switcher) != fragment
                || contract.getControl.invoke(switcher) != contract.stockState
                || (Integer) contract.getOn.invoke(switcher) != ON
                || (Integer) contract.getOff.invoke(switcher) != OFF) {
            return null;
        }
        View sibling = find(module, "fragment_rearscreen_lock_switch");
        if (sibling == null || sibling.getVisibility() != View.GONE) return null;
        View button = find(switcher, "hint_switch_button");
        return button instanceof CompoundButton
                ? new Surface(
                        binding,
                        fragment,
                        manager,
                        module,
                        switcher,
                        (CompoundButton) button,
                        fragment)
                : null;
    }

    private int read(Surface surface) throws ReflectiveOperationException {
        return contract.readState(surface.manager);
    }

    private void apply(Surface surface, int state) throws ReflectiveOperationException {
        contract.setListener.invoke(surface.switcher, surface.replacement);
        contract.setChecked.invoke(surface.switcher, state == ON);
        View label = find(surface.switcher, "hint_switch_title");
        if (label instanceof TextView) {
            TextView title = (TextView) label;
            CharSequence original = title.getText();
            CharSequence corrected = capitalizeTitle(original);
            if (corrected != original) {
                surface.modifiedTitle = title;
                surface.originalTitle = original;
                surface.appliedTitle = corrected;
                title.setText(corrected);
            }
        }
        surface.module.setVisibility(View.VISIBLE);
    }

    private void sync(Surface surface) {
        if (owned != surface || !running || !enabled) return;
        try {
            Object listener = contract.listener.get(surface.switcher);
            if (!isActiveBinding(surface.fragment, surface.binding)
                    || (listener != surface.replacement && listener != surface.original)) {
                release();
                return;
            }
            if (surface.choice.holdsSelection()) {
                apply(surface, surface.choice.selected);
                return;
            }
            int state = read(surface);
            if (validState(state)) apply(surface, state);
            else release();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            release();
            log("screen.read", failure);
        }
    }

    private void writeFromSwitch(Surface surface, int requested) {
        if (surface.choice.waiting || !validState(requested)) return;
        try {
            if (contract.listener.get(surface.switcher) != surface.replacement
                    || !isActiveBinding(surface.fragment, surface.binding)) {
                release();
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            release();
            log("screen.admission", failure);
            return;
        }

        // HintSwitch dispatches after the OEM checkbox has moved to the user's choice.
        surface.choice.begin(requested);
        surface.wasEnabled = surface.button.isEnabled();
        surface.button.setEnabled(false);
        try {
            int state = read(surface);
            if (!shouldWrite(state, requested)) {
                finishChoice(surface, state);
            } else if (!contract.sendState(surface.manager, requested)
                    || !surface.handler.postDelayed(surface.refresh, READBACK_MS)) {
                finishChoice(surface, 0);
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            finishChoice(surface, 0);
            log("screen.write", failure);
        }
    }

    private void readBack(Surface surface) {
        if (!running || !enabled || owned != surface || !surface.choice.waiting) return;
        try {
            if (!isActiveBinding(surface.fragment, surface.binding)) {
                release();
                return;
            }
            finishChoice(surface, read(surface));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            finishChoice(surface, 0);
            log("screen.readback", failure);
        }
    }

    private void finishChoice(Surface surface, int feedback) {
        if (!surface.choice.waiting) return;
        boolean confirmed = surface.choice.complete(feedback);
        surface.button.setEnabled(surface.wasEnabled);
        if (confirmed) return;
        try {
            contract.showFailureToast(
                    surface.switcher.getContext(),
                    Lang.of(
                                    "en",
                                            "The vehicle did not confirm the automatic"
                                                    + " display lift setting.",
                                    "ru",
                                            "Машина не подтвердила настройку"
                                                    + " автоматического подъёма дисплеев.",
                                    "zh", "车辆未确认屏幕自动升降设置。")
                            .resolve(Locale.getDefault().getLanguage()));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            log("screen.notification", failure);
        }
    }

    static CharSequence capitalizeTitle(CharSequence text) {
        if (text == null || text.length() == 0 || text.charAt(0) != 'a') return text;
        return "A" + text.subSequence(1, text.length());
    }

    static boolean validState(int state) {
        return state == ON || state == OFF;
    }

    static boolean shouldWrite(int current, int requested) {
        return validState(current) && validState(requested) && current != requested;
    }

    private void releaseFragment(Object fragment) {
        try {
            if (currentBinding != null && contract.getFragment.invoke(currentBinding) == fragment) {
                currentBinding = null;
                release();
            }
        } catch (ReflectiveOperationException failure) {
            currentBinding = null;
            release();
            log("screen.release", failure);
        }
    }

    private void release() {
        Surface surface = owned;
        owned = null;
        if (surface == null) return;
        surface.module.removeOnAttachStateChangeListener(surface);
        surface.handler.removeCallbacks(surface.refresh);
        if (surface.choice.waiting) surface.button.setEnabled(surface.wasEnabled);
        if (surface.modifiedTitle != null
                && TextUtils.equals(surface.modifiedTitle.getText(), surface.appliedTitle)) {
            surface.modifiedTitle.setText(surface.originalTitle);
        }
        surface.module.setVisibility(View.GONE);
        try {
            Object listener = contract.listener.get(surface.switcher);
            if (listener == surface.replacement || listener == surface.original) {
                contract.setListener.invoke(surface.switcher, surface.original);
                contract.setChecked.invoke(surface.switcher, surface.stockChecked);
            }
        } catch (ReflectiveOperationException failure) {
            log("screen.restore", failure);
        }
    }

    private static View find(View root, String name) {
        int id = root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
        return id == 0 ? null : root.findViewById(id);
    }

    static boolean isEnabled(AgentConfig config) {
        return config != null && config.enabled();
    }

    private static void log(String operation, Exception failure) {
        AgentDiagnostics.error(ID, operation, "failed", "error", failure.toString());
    }
}
