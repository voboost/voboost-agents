package ru.voboost.ui.qinggan;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.ui.ButtonSpec;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/** Materializes the Outing action only on a proven live OEM drive-preference surface. */
final class HookVehicleSetting implements AutoCloseable {
    static final String SURFACE_VEHICLESETTING = "vehiclesetting";
    private static final String FRAGMENT =
            "com.qinggan.app.vehiclesetting.fragments.drivepreference.DrivePreferenceFragment";
    private final HookEngine hooker;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final List<View> actions = new ArrayList<>();
    private final List<IndividualHint> hints = new ArrayList<>();

    private static final class IndividualHint {
        final TextView view;
        final CharSequence individual;
        CharSequence original;

        IndividualHint(TextView view, CharSequence individual) {
            this.view = view;
            this.individual = individual;
            original = view.getText();
        }

        void apply() {
            if (TextUtils.equals(view.getText(), individual)) return;
            original = view.getText();
            view.setText(individual);
        }

        void restore() {
            if (TextUtils.equals(view.getText(), individual)
                    && !TextUtils.equals(original, individual)) view.setText(original);
        }
    }

    private Handler main;
    private volatile boolean running;
    private volatile Object fragment;
    private Registration state;
    private ScreenHost.Session editor;
    private Mount editorMount;
    private Mount attached;
    private View root;
    private View observedRoot;
    private final java.util.function.BooleanSupplier layoutPending =
            new java.util.function.BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    return observedRoot != null && observedRoot.isLayoutRequested();
                }
            };
    private final ViewTreeObserver.OnPreDrawListener beforeDraw =
            new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    // OEM data binding may restore its tip after the mode callback.
                    // Reconcile after that binding, before this frame is submitted.
                    return allowFrame(refresh, layoutPending);
                }
            };
    private final java.util.Map<View, Integer> hiddenTipIcons = new java.util.LinkedHashMap<>();
    private String language;
    private final Runnable refresh =
            new Runnable() {
                @Override
                public void run() {
                    if (!running) return;
                    try {
                        reconcile();
                    } catch (RuntimeException unavailable) {
                        detach();
                        closeEditor();
                        AgentDiagnostics.error(
                                "ui-qinggan",
                                "outing.surface",
                                "unavailable",
                                "exception",
                                AgentDiagnostics.failureClass(unavailable));
                    }
                }
            };

    private HookVehicleSetting(HookEngine hooker) {
        this.hooker = hooker;
    }

    static HookVehicleSetting open(AgentContext context) {
        return new HookVehicleSetting(context.hooker());
    }

    boolean start() {
        try {
            main = new Handler(Looper.getMainLooper());
            hooks.add(
                    hooker.hook(
                            hooker.method(FRAGMENT, "initFinishCallback"),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    fragment = param.thiz();
                                    postRefresh();
                                }
                            }));
            hooks.add(
                    hooker.hook(
                            hooker.method(FRAGMENT, "setDriveMode", int.class),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    fragment = param.thiz();
                                    postRefresh();
                                }
                            }));
            hooks.add(
                    hooker.hook(
                            hooker.method(FRAGMENT, "onDestroyView"),
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    if (fragment != param.thiz()) return;
                                    fragment = null;
                                    // Do not rediscover a fragment whose getView() is still live
                                    // inside this before-onDestroyView callback.
                                    observeFrames(null);
                                    detach();
                                    closeEditor();
                                }
                            }));
            for (HookHandle hook : hooks) {
                if (!hook.installed()) {
                    close();
                    return false;
                }
            }
            running = true;
            state =
                    State.get()
                            .observe(
                                    new java.util.function.Consumer<List<Mount>>() {
                                        @Override
                                        public void accept(List<Mount> mounts) {
                                            postRefresh();
                                        }
                                    });
            return true;
        } catch (Throwable failure) {
            close();
            return false;
        }
    }

    private void postRefresh() {
        if (main == null) return;
        main.removeCallbacks(refresh);
        if (Looper.myLooper() == main.getLooper()) refresh.run();
        else main.post(refresh);
    }

    /** Reads effective OEM data, including the speed-guard rejection of a selection. */
    static Integer driveMode(Object fragment) {
        if (fragment == null) return null;
        try {
            Field bindingField = null;
            for (Class<?> type = fragment.getClass(); type != null; type = type.getSuperclass()) {
                try {
                    bindingField = type.getDeclaredField("binding");
                    break;
                } catch (NoSuchFieldException absent) {
                    // The OEM may declare the binding in a base fragment.
                }
            }
            if (bindingField == null) return null;
            bindingField.setAccessible(true);
            Object binding = bindingField.get(fragment);
            Object data = binding.getClass().getMethod("getDriveData").invoke(binding);
            Object mode = data.getClass().getMethod("getDriveMode").invoke(data);
            return mode instanceof Integer ? (Integer) mode : null;
        } catch (Exception unavailable) {
            return null;
        }
    }

    static boolean allows(Integer mode, String condition) {
        return mode != null && mode.intValue() == 4 && "drive-mode==outing".equals(condition);
    }

    static Mount publication(List<Mount> mounts) {
        Mount result = null;
        for (Mount mount : mounts) {
            if (!"vehicle-drive-outing".equals(mount.owner())
                    || !SURFACE_VEHICLESETTING.equals(mount.surface())
                    || !"drive_mode_tip_container".equals(mount.anchor())
                    || mount.kind() != Mount.Kind.SCREEN
                    || mount.panel() == null
                    || !(mount.field() instanceof ButtonSpec)) continue;
            if (result != null) return null;
            result = mount;
        }
        return result;
    }

    private void reconcile() {
        if (fragment == null) {
            Activity activity = CurrentActivity.resolve();
            if (activity != null
                    && "com.qinggan.app.vehiclesetting.CarSettingActivity"
                            .equals(activity.getClass().getName())) {
                try {
                    fragment =
                            findFragment(
                                    activity.getClass()
                                            .getMethod("getSupportFragmentManager")
                                            .invoke(activity));
                } catch (Exception unavailable) {
                    // Late injection remains pending until an OEM fragment callback.
                }
            }
        }
        Mount mount = publication(State.get().latest());
        View live = fragmentView();
        observeFrames(live);
        if (mount == null || live == null || !allows(driveMode(fragment), mount.condition())) {
            detach();
            closeEditor();
            return;
        }
        String currentLanguage = QingganExecutor.effectiveLanguage();
        if (editor != null && (editorMount != mount || !currentLanguage.equals(language))) {
            editor.update(mount.panel());
            editorMount = mount;
        }
        if (attached == mount
                && root == live
                && currentLanguage.equals(language)
                && !actions.isEmpty()) {
            boolean stillMounted = true;
            for (View action : actions) {
                View ancestor = action;
                while (ancestor != live && ancestor.getParent() instanceof View)
                    ancestor = (View) ancestor.getParent();
                if (ancestor != live) stillMounted = false;
            }
            if (stillMounted) {
                for (IndividualHint hint : hints) hint.apply();
                for (View icon : hiddenTipIcons.keySet()) {
                    if (icon.getVisibility() != View.GONE) icon.setVisibility(View.GONE);
                }
                return;
            }
        }
        List<ViewGroup> anchors = new ArrayList<>();
        int id = Resource.id(live.getContext(), "id", "drive_mode_tip_container");
        if (id != 0) collect(live, id, anchors);
        boolean unchanged =
                attached == mount
                        && root == live
                        && currentLanguage.equals(language)
                        && actions.size() == anchors.size();
        if (unchanged) {
            for (int i = 0; i < actions.size(); i++) {
                if (actions.get(i).getParent() != anchors.get(i)) unchanged = false;
            }
        }
        if (unchanged) {
            for (IndividualHint hint : hints) hint.apply();
            for (View icon : hiddenTipIcons.keySet()) {
                if (icon.getVisibility() != View.GONE) icon.setVisibility(View.GONE);
            }
            return;
        }
        detach();
        // Compose every duplicate animation page before mutating any OEM parent.
        List<View> pending = new ArrayList<>();
        List<IndividualHint> pendingHints = new ArrayList<>();
        for (ViewGroup anchor : anchors) {
            if (!(anchor instanceof android.widget.LinearLayout)) return;
            int hintId = Resource.id(anchor.getContext(), "id", "drive_mode_tips");
            int textId = Resource.id(anchor.getContext(), "string", "drive_mode_personal_tip");
            View hint = hintId == 0 ? null : anchor.findViewById(hintId);
            if (!(hint instanceof TextView) || hint.getParent() != anchor || textId == 0) return;
            pendingHints.add(
                    new IndividualHint((TextView) hint, anchor.getContext().getText(textId)));
            final Mount target = mount;
            View action =
                    OutingAction.compose(
                            anchor.getContext(),
                            new Runnable() {
                                @Override
                                public void run() {
                                    if (running
                                            && publication(State.get().latest()) == target
                                            && allows(driveMode(fragment), target.condition())) {
                                        openEditor(target);
                                    }
                                }
                            });
            if (action == null) return;
            pending.add(action);
        }
        for (int i = 0; i < anchors.size(); i++) {
            ViewGroup anchor = anchors.get(i);
            View icon = anchor.getChildCount() == 0 ? null : anchor.getChildAt(0);
            if (icon instanceof android.widget.ImageView) {
                hiddenTipIcons.put(icon, icon.getVisibility());
                icon.setVisibility(View.GONE);
            }
            anchors.get(i).addView(pending.get(i), Math.min(1, anchors.get(i).getChildCount()));
            actions.add(pending.get(i));
            IndividualHint hint = pendingHints.get(i);
            hints.add(hint);
            hint.apply();
        }
        attached = mount;
        root = live;
        language = currentLanguage;
    }

    static boolean allowFrame(
            Runnable reconcile, java.util.function.BooleanSupplier layoutRequested) {
        reconcile.run();
        return !layoutRequested.getAsBoolean();
    }

    private void observeFrames(View live) {
        if (observedRoot == live) return;
        if (observedRoot != null && observedRoot.getViewTreeObserver().isAlive())
            observedRoot.getViewTreeObserver().removeOnPreDrawListener(beforeDraw);
        observedRoot = live;
        if (live != null) live.getViewTreeObserver().addOnPreDrawListener(beforeDraw);
    }

    private static Object findFragment(Object manager) throws Exception {
        Object fragments = manager.getClass().getMethod("getFragments").invoke(manager);
        if (!(fragments instanceof List)) return null;
        for (Object candidate : (List<?>) fragments) {
            if (candidate == null) continue;
            if (FRAGMENT.equals(candidate.getClass().getName())) return candidate;
            Object children =
                    candidate.getClass().getMethod("getChildFragmentManager").invoke(candidate);
            Object found = findFragment(children);
            if (found != null) return found;
        }
        return null;
    }

    private View fragmentView() {
        try {
            return fragment == null
                    ? null
                    : (View) fragment.getClass().getMethod("getView").invoke(fragment);
        } catch (Exception unavailable) {
            return null;
        }
    }

    private static void collect(View view, int id, List<ViewGroup> matches) {
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        if (view.getId() == id) matches.add(group);
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), id, matches);
    }

    private void openEditor(Mount mount) {
        Activity activity = CurrentActivity.resolve();
        if (activity == null
                || !"com.qinggan.app.vehiclesetting.CarSettingActivity"
                        .equals(activity.getClass().getName())) return;
        closeEditor();
        editorMount = mount;
        try {
            editor =
                    ScreenHost.open(
                            activity,
                            mount.owner(),
                            mount.panel(),
                            new Runnable() {
                                @Override
                                public void run() {
                                    editor = null;
                                    editorMount = null;
                                }
                            });
        } catch (RuntimeException unavailable) {
            editorMount = null;
            AgentDiagnostics.error(
                    "ui-qinggan",
                    "outing.editor",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(unavailable));
        }
    }

    private void closeEditor() {
        Registration opened = editor;
        editor = null;
        editorMount = null;
        if (opened != null) opened.close();
    }

    private void detach() {
        for (View action : actions) {
            if (action.getParent() instanceof ViewGroup)
                ((ViewGroup) action.getParent()).removeView(action);
        }
        actions.clear();
        if (Integer.valueOf(4).equals(driveMode(fragment))) {
            for (IndividualHint hint : hints) hint.restore();
        }
        hints.clear();
        for (java.util.Map.Entry<View, Integer> icon : hiddenTipIcons.entrySet()) {
            icon.getKey().setVisibility(icon.getValue());
        }
        hiddenTipIcons.clear();
        attached = null;
        root = null;
    }

    @Override
    public void close() {
        running = false;
        if (main != null) main.removeCallbacks(refresh);
        if (state != null) {
            state.close();
            state = null;
        }
        RuntimeException cleanupFailure = null;
        try {
            AgentCleanup.unhookAllReverse(hooks);
        } catch (RuntimeException failure) {
            cleanupFailure = failure;
        }
        fragment = null;
        if (main != null)
            main.post(
                    new Runnable() {
                        @Override
                        public void run() {
                            observeFrames(null);
                            detach();
                            closeEditor();
                        }
                    });
        if (cleanupFailure != null) throw cleanupFailure;
    }
}
