package ru.voboost.ui.qinggan;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import org.xmlpull.v1.XmlPullParser;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEntry;
import ru.voboost.agents.AgentProfile;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.agents.AgentSettingsTabRegistry;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.ui.Mount;
import ru.voboost.ui.Registration;
import ru.voboost.ui.State;

/**
 * Setting surface binding for the {@code ui-qinggan} executor (bindings doc
 * 2.1). Hooks the stock lifecycle and menu seams:
 *
 * <ul>
 *   <li>{@code onCreate(Bundle)} before/after — retain owned restart data and publish tab buttons;
 *   <li>{@code Activity.onNewIntent(Intent)} before — retain owned data before OEM processing;
 *   <li>{@code onDestroy()} before — remove them;
 *   <li>{@code updateTheme()} after — re-run the theme pass over our subtree;
 *   <li>{@code createFragmentByTag(String)} before — our tags resolve to
 *       {@link PanelFragment}, everything else passes through.
 * </ul>
 *
 * <p>The tab button is a clone of a live sibling menu button: created through
 * the same native AttributeSet from the live {@code layout_menu_with_icon}
 * and laid out by the real radio group, so its geometry is identical to the
 * neighbouring stock tabs (same mechanism as the legacy settings host).
 */
public final class HookSetting implements AutoCloseable {

    private static final String TAG = "ui-qinggan-hook";
    private static final String MAIN_ACTIVITY = "com.qinggan.app.setting.activity.MainActivity";
    private static final String PANEL_FRAGMENT = "ru.voboost.ui.qinggan.PanelFragment";
    private static final String MENU_LAYOUT = "layout_menu_with_icon";
    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    private static final int ATTACH_RETRIES = 8;
    private static final long ATTACH_RETRY_DELAY_MS = 500L;

    private final HookEngine hooker;
    private final Handler main = new Handler(Looper.getMainLooper());
    // State observers run under the publication monitor; never acquire the
    // host monitor here because rendering reads State while holding it.
    private final Object refreshLock = new Object();
    private boolean refreshQueued;
    private boolean refreshReconcile;
    private boolean refreshRender;
    private boolean refreshTheme;
    private final Runnable refresh =
            new Runnable() {
                @Override
                public void run() {
                    final boolean reconcile;
                    final boolean render;
                    final boolean theme;
                    synchronized (refreshLock) {
                        refreshQueued = false;
                        reconcile = refreshReconcile;
                        render = refreshRender;
                        theme = refreshTheme;
                        refreshReconcile = refreshRender = refreshTheme = false;
                        if (!running) return;
                    }
                    long start = System.nanoTime();
                    AgentDiagnostics.debug(
                            TAG, "ui.refresh", "started", "reconcile", reconcile, "render", render);
                    if (reconcile) reconcileQuietly();
                    if (render) rerenderQuietly();
                    else if (theme) rethemeQuietly();
                    AgentDiagnostics.debug(
                            TAG,
                            "ui.refresh",
                            "complete",
                            "elapsed_ms",
                            (System.nanoTime() - start) / 1_000_000L,
                            "reconcile",
                            reconcile,
                            "render",
                            render);
                }
            };

    private Field radioGroupField;
    private Method changeFragmentMethod;
    private Field lastClickTabIdField;
    private Field currentMenuItemClickField;
    private HookHandle createFragmentHook;
    private HookHandle focusChangedHook;
    private HookHandle onCreateHook;
    private Object initialSelectionOwner;
    private Object initialSelectionQueuedOwner;
    private HookHandle onNewIntentHook;
    private HookHandle postResumeHook;
    private HookHandle onDestroyHook;
    private HookHandle updateThemeHook;
    private Registration stateRegistration;

    /** One activity at a time; cleared by onDestroy before. */
    private Object activity;

    /** Our cloned menu buttons keyed by tab tag. */
    private final Map<String, View> buttons = new HashMap<>();

    private static final Map<View, MarginOwner> MARGIN_OWNERS = new java.util.WeakHashMap<>();
    private StockMargin stockMargin;

    private static final class MarginOwner {
        final int original;
        final int applied;

        MarginOwner(int original, int applied) {
            this.original = original;
            this.applied = applied;
        }
    }

    private static final class StockMargin {
        final View view;
        final MarginOwner owner;

        StockMargin(View view, MarginOwner owner) {
            this.view = view;
            this.owner = owner;
        }
    }

    /** Fragment instances keyed by tab tag (the stock host keeps them alive). */
    private final Map<String, PanelFragment> fragments = new HashMap<>();

    private volatile boolean running;

    /** Tab tag currently shown through our click path; null for stock tabs. */
    private String currentTab;

    private Context appContext;
    private volatile RestartSelection restartSelection;
    private Object restartIntentOwner;
    private Intent restartIntent;
    private Object restartResumeOwner;
    private RestartSelection restartResumeSelection;

    private static final class RestartSelection {
        final ComponentName component;
        final String tag;

        RestartSelection(ComponentName component, String tag) {
            this.component = component;
            this.tag = tag;
        }
    }

    // Called under the core runtime monitor: never acquire this host's monitor here.
    Bundle captureRestartState(ComponentName target) {
        RestartSelection selected = restartSelection;
        AgentProfile profile = AgentProfileState.latest();
        if (!running || selected == null || !selected.component.equals(target) || profile == null)
            return null;
        return SettingsRestartSelection.capture(
                appContext, target, selected.tag, profile.startup(), AgentEntry.codeGenerationId());
    }

    private void rememberRestartIntent(Object owner, Intent incoming, String source) {
        if (!running || !(owner instanceof Activity) || incoming == null) return;
        try {
            if (!incoming.hasExtra(SettingsRestartSelection.KEY)) return;
            Bundle hint = incoming.getBundleExtra(SettingsRestartSelection.KEY);
            incoming.removeExtra(SettingsRestartSelection.KEY);
            restartIntentOwner = owner;
            restartIntent = new Intent().setComponent(incoming.getComponent());
            restartIntent.putExtra(SettingsRestartSelection.KEY, hint);
            AgentDiagnostics.debug(TAG, "ui.restart.intent", "transferred", "source", source);
        } catch (RuntimeException malformed) {
            AgentDiagnostics.debug(
                    TAG,
                    "ui.restart.intent",
                    "discarded",
                    "exception",
                    AgentDiagnostics.failureClass(malformed));
        }
    }

    private void rememberRestartRecord(Object record, Object candidate) {
        if (record == null || candidate == null) return;
        try {
            Field owner = record.getClass().getDeclaredField("activity");
            Field intent = record.getClass().getDeclaredField("intent");
            owner.setAccessible(true);
            intent.setAccessible(true);
            if (owner.get(record) != candidate) return;
            Object incoming = intent.get(record);
            if (incoming instanceof Intent)
                rememberRestartIntent(candidate, (Intent) incoming, "activity-record");
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            AgentDiagnostics.debug(
                    TAG,
                    "ui.restart.intent",
                    "record-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(unavailable));
        }
    }

    private void restoreRestartForeground(Activity host) {
        try {
            ActivityManager manager =
                    (ActivityManager) host.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null || host.getTaskId() < 0) return;
            List<ActivityManager.AppTask> tasks = manager.getAppTasks();
            ActivityManager.AppTask selected = null;
            if (tasks != null) {
                for (ActivityManager.AppTask task : tasks) {
                    ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                    if (info == null
                            || info.id != host.getTaskId()
                            || info.baseIntent == null
                            || !host.getComponentName().equals(info.baseIntent.getComponent())
                            || !host.getComponentName().equals(info.topActivity)) continue;
                    if (selected != null) {
                        AgentDiagnostics.debug(TAG, "ui.restart.foreground", "ambiguous");
                        return;
                    }
                    selected = task;
                }
            }
            if (selected == null) {
                AgentDiagnostics.debug(TAG, "ui.restart.foreground", "unavailable");
                return;
            }
            selected.moveToFront();
            AgentDiagnostics.info(TAG, "ui.restart.foreground", "restored");
        } catch (RuntimeException unavailable) {
            AgentDiagnostics.debug(
                    TAG,
                    "ui.restart.foreground",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(unavailable));
        }
    }

    private void scheduleRestartSelection(final Object owner) {
        final RestartSelection selected = restartResumeSelection;
        if (!running || selected == null || restartResumeOwner != owner) return;
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        finishRestartSelection(owner, selected);
                    }
                });
    }

    private synchronized void finishRestartSelection(Object owner, RestartSelection selected) {
        if (restartResumeOwner != owner || restartResumeSelection != selected) return;
        restartResumeOwner = null;
        restartResumeSelection = null;
        AgentProfile profile = AgentProfileState.latest();
        if (!running
                || activity != owner
                || profile == null
                || !"interface".equals(profile.startup())
                || !selected.tag.equals(currentTab)
                || !buttons.containsKey(selected.tag)
                || !Boolean.TRUE.equals(tabButtonChecked(selected.tag))) {
            AgentDiagnostics.debug(
                    TAG,
                    "ui.restart.selection",
                    "resume-cancelled",
                    "running",
                    running,
                    "owner_matches",
                    activity == owner,
                    "mode_interface",
                    profile != null && "interface".equals(profile.startup()),
                    "tag_matches",
                    selected.tag.equals(currentTab),
                    "button_published",
                    buttons.containsKey(selected.tag),
                    "native_selection_matches",
                    Boolean.TRUE.equals(tabButtonChecked(selected.tag)));
            return;
        }
        try {
            changeTab(selected.tag);
            restorePublishedSelection(selected.tag);
            AgentDiagnostics.debug(
                    TAG, "ui.restart.selection", "resume-reconciled", "tab", selected.tag);
        } catch (IllegalAccessException unavailable) {
            AgentDiagnostics.debug(
                    TAG,
                    "ui.restart.selection",
                    "resume-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(unavailable));
        }
    }

    private Object routeValue(Object target, String method) throws ReflectiveOperationException {
        Method member = target.getClass().getMethod(method);
        member.setAccessible(true);
        return member.invoke(target);
    }

    private void observeTabRoute(String tag) {
        try {
            Object manager = routeValue(activity, "getSupportFragmentManager");
            Object value = routeValue(manager, "getFragments");
            if (!(value instanceof List) || ((List<?>) value).size() > 16) {
                AgentDiagnostics.debug(TAG, "ui.route", "unavailable", "reason", "fragment-list");
                return;
            }
            Object target = null;
            int visibleOthers = 0;
            for (Object fragment : (List<?>) value) {
                if (fragment == null) continue;
                Object fragmentTag = routeValue(fragment, "getTag");
                boolean visible = Boolean.TRUE.equals(routeValue(fragment, "isVisible"));
                if (tag.equals(fragmentTag)) target = fragment;
                else if (visible) visibleOthers++;
            }
            boolean visible =
                    target != null && Boolean.TRUE.equals(routeValue(target, "isVisible"));
            AgentDiagnostics.debug(
                    TAG,
                    "ui.route",
                    "observed",
                    "tab",
                    tag,
                    "target_found",
                    target != null,
                    "target_visible",
                    visible,
                    "visible_others",
                    visibleOthers);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            AgentDiagnostics.debug(
                    TAG,
                    "ui.route",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(unavailable));
        }
    }

    private void restoreRestartSelection() throws IllegalAccessException {
        if (!running || !(activity instanceof Activity) || buttons.isEmpty()) return;
        AgentProfile profile = AgentProfileState.latest();
        if (profile == null) return;
        Activity host = (Activity) activity;
        Intent received = restartIntentOwner == host ? restartIntent : host.getIntent();
        restartIntentOwner = null;
        restartIntent = null;
        boolean hasHint = false;
        try {
            hasHint = received != null && received.hasExtra(SettingsRestartSelection.KEY);
        } catch (RuntimeException malformed) {
            /* The bounded decoder will discard it. */
        }
        AgentDiagnostics.debug(
                TAG,
                "ui.restart.selection",
                "observed",
                "has_hint",
                hasHint,
                "mode",
                profile.startup(),
                "code_generation_present",
                AgentEntry.codeGenerationId() != null);
        String tag =
                SettingsRestartSelection.take(
                        host,
                        received,
                        host.getComponentName(),
                        profile.startup(),
                        AgentEntry.codeGenerationId(),
                        new HashSet<String>(buttons.keySet()));
        if (tag == null) return;
        changeTab(tag);
        restorePublishedSelection(tag);
        AgentDiagnostics.info(TAG, "ui.restart.selection", "restored", "tab", tag);
        restartResumeOwner = host;
        restartResumeSelection = new RestartSelection(host.getComponentName(), tag);
        restoreRestartForeground(host);
        scheduleRestartSelection(host);
    }

    private HookSetting(HookEngine hooker) {
        this.hooker = hooker;
    }

    /** Opens the Setting binding; never null. {@link #start()} probes capabilities. */
    static HookSetting open(AgentContext context) {
        HookSetting hook = new HookSetting(context.hooker());
        hook.appContext = context.androidContext();
        return hook;
    }

    /** Installs hooks. Returns false (and cleans up) when the seams are absent. */
    synchronized boolean start() {
        try {
            Class<?> mainActivity =
                    Class.forName(MAIN_ACTIVITY, false, HookSetting.class.getClassLoader());
            radioGroupField = mainActivity.getDeclaredField("radioGroup");
            radioGroupField.setAccessible(true);
            changeFragmentMethod =
                    mainActivity.getDeclaredMethod("changeOrCreateFragment", String.class);
            changeFragmentMethod.setAccessible(true);
            // OEM tab-state fields (MainActivity.onWindowFocusChanged re-asserts
            // lastClickTabId on every focus gain; performMenuOpen/onCheckedChanged
            // compare against currentMenuItemClick). Both stay stock ids for our
            // tabs unless we write our button id into them — then the OEM focus
            // pass itself restores the Voboost tab with no Network flash. Best
            // effort: a renamed field only falls back to the delayed re-assert.
            lastClickTabIdField = mainActivity.getDeclaredField("lastClickTabId");
            lastClickTabIdField.setAccessible(true);
            currentMenuItemClickField = mainActivity.getDeclaredField("currentMenuItemClick");
            currentMenuItemClickField.setAccessible(true);

            createFragmentHook =
                    hooker.hook(
                            hooker.method(MAIN_ACTIVITY, "createFragmentByTag", String.class),
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    if (!running) return;
                                    String tag = param.<String>arg(0);
                                    Object fragment = fragmentFor(tag);
                                    if (fragment != null) {
                                        param.setResult(fragment);
                                    } else if (activity == param.thiz()) {
                                        restartSelection = null;
                                    }
                                }
                            });
            onCreateHook =
                    hooker.hook(
                            hooker.method(MAIN_ACTIVITY, "onCreate", Bundle.class),
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    if (param.thiz() instanceof Activity) {
                                        Intent intent = ((Activity) param.thiz()).getIntent();
                                        String action = intent == null ? null : intent.getAction();
                                        initialSelectionOwner =
                                                param.<Bundle>arg(0) == null
                                                                && (action == null
                                                                        || Intent.ACTION_MAIN
                                                                                .equals(action))
                                                        ? param.thiz()
                                                        : null;
                                        rememberRestartIntent(param.thiz(), intent, "on-create");
                                    }
                                }

                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    if (activity != param.thiz()) {
                                        // A new MainActivity instance replaced the
                                        // old one: our cached PanelFragment
                                        // instances belong to the previous
                                        // manager and would rerender/retheme
                                        // through dead views. The new manager
                                        // asks createFragmentByTag again, so
                                        // drop the cache to avoid two sources
                                        // of truth (restoration contract D3).
                                        fragments.clear();
                                    }
                                    activity = param.thiz();
                                    postReconcile();
                                }
                            });
            onNewIntentHook =
                    hooker.hook(
                            hooker.method("android.app.Activity", "onNewIntent", Intent.class),
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    if (!running
                                            || !MAIN_ACTIVITY.equals(
                                                    param.thiz().getClass().getName())) return;
                                    rememberRestartIntent(
                                            param.thiz(), param.<Intent>arg(0), "on-new-intent");
                                    postReconcile();
                                }
                            });
            postResumeHook =
                    hooker.hook(
                            hooker.method("android.app.Activity", "onPostResume"),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    scheduleRestartSelection(param.thiz());
                                }
                            });
            onDestroyHook =
                    hooker.hook(
                            hooker.method(MAIN_ACTIVITY, "onDestroy"),
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    if (!running) return;
                                    if (restartResumeOwner == param.thiz()) {
                                        restartResumeOwner = null;
                                        restartResumeSelection = null;
                                    }
                                    if (restartIntentOwner == param.thiz()) {
                                        restartIntent = null;
                                        restartIntentOwner = null;
                                    }
                                    if (activity == param.thiz()) {
                                        activity = null;
                                        restartSelection = null;
                                        postReconcile();
                                    }
                                }
                            });
            updateThemeHook =
                    hooker.hook(
                            hooker.method(MAIN_ACTIVITY, "updateTheme"),
                            new HookMethod() {
                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    postRetheme();
                                }
                            });
            // MainActivity.onWindowFocusChanged(true) re-checks lastClickTabId.
            // The checked native button is the selection authority: lifecycle
            // can reset the OEM fields without selecting a stock tab. A real
            // stock selection must still cancel our delayed re-assert.
            focusChangedHook =
                    hooker.hook(
                            hooker.method(MAIN_ACTIVITY, "onWindowFocusChanged", boolean.class),
                            new HookMethod() {
                                @Override
                                protected void before(HookParam param) {
                                    if (running
                                            && activity == param.thiz()
                                            && Boolean.TRUE.equals(param.<Boolean>arg(0))) {
                                        reconcileQuietly();
                                    }
                                }

                                @Override
                                protected void after(HookParam param) {
                                    if (!running) return;
                                    if (!Boolean.TRUE.equals(param.<Boolean>arg(0))) return;
                                    scheduleRestartSelection(param.thiz());
                                    final String tag = currentTab;
                                    if (tag == null || activity != param.thiz()) return;
                                    Boolean ours = tabButtonChecked(tag);
                                    if (Boolean.FALSE.equals(ours)) {
                                        // OEM state moved to a stock tab: the
                                        // user's last selection there wins.
                                        currentTab = null;
                                        restartSelection = null;
                                        return;
                                    }
                                    if (Boolean.TRUE.equals(ours)) return;
                                    // Native button state unavailable: legacy
                                    // delayed re-assert fallback.
                                    main.postDelayed(
                                            new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (!running || tag == null) return;
                                                    View button = buttons.get(tag);
                                                    if (button instanceof RadioButton) {
                                                        ((RadioButton) button).setChecked(true);
                                                    }
                                                }
                                            },
                                            150L);
                                }
                            });

            stateRegistration =
                    State.get()
                            .observe(
                                    new java.util.function.Consumer<List<Mount>>() {
                                        @Override
                                        public void accept(List<Mount> mounts) {
                                            postRefresh(true, true, false);
                                        }
                                    });

            running =
                    createFragmentHook.installed()
                            && focusChangedHook.installed()
                            && onCreateHook.installed()
                            && onNewIntentHook.installed()
                            && postResumeHook.installed()
                            && onDestroyHook.installed()
                            && updateThemeHook.installed();
            if (!running) {
                AgentDiagnostics.error(TAG, "hook.start", "seams-unavailable");
                cleanup();
            } else {
                AgentDiagnostics.info(TAG, "hook.start", "active");
                // The process may have been injected after MainActivity was
                // already created (onCreate hook missed): probe the live
                // ActivityThread for an existing MainActivity instance so the
                // tab mounts without waiting for the next activity recreation.
                attachExistingActivity(ATTACH_RETRIES);
            }
            return running;
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.start",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            cleanup();
            return false;
        }
    }

    /**
     * Late attach (framework {@code ActivityThread} lookup, same pattern as
     * the vehicle drive-mode-visibility agent): finds an already-created
     * MainActivity and reconciles against it. Retries while the activity may
     * still be launching.
     */
    private void attachExistingActivity(final int retries) {
        main.postDelayed(
                new Runnable() {
                    @Override
                    public void run() {
                        if (!running) return;
                        if (findExistingActivity()) {
                            postReconcile();
                            return;
                        }
                        if (retries > 0) {
                            attachExistingActivity(retries - 1);
                        }
                    }
                },
                ATTACH_RETRY_DELAY_MS);
    }

    private synchronized boolean findExistingActivity() {
        try {
            Class<?> threadType = Class.forName("android.app.ActivityThread");
            Object thread = threadType.getDeclaredMethod("currentActivityThread").invoke(null);
            java.lang.reflect.Field recordsField = threadType.getDeclaredField("mActivities");
            recordsField.setAccessible(true);
            Object records = recordsField.get(thread);
            if (!(records instanceof Map)) return false;
            for (Object record : ((Map<?, ?>) records).values()) {
                java.lang.reflect.Field activityField =
                        record.getClass().getDeclaredField("activity");
                activityField.setAccessible(true);
                Object candidate = activityField.get(record);
                if (candidate != null && MAIN_ACTIVITY.equals(candidate.getClass().getName())) {
                    activity = candidate;
                    rememberRestartRecord(record, candidate);
                    AgentDiagnostics.info(
                            TAG, "hook.late-attach", "attached", "activity", MAIN_ACTIVITY);
                    return true;
                }
            }
        } catch (Throwable failure) {
            AgentDiagnostics.debug(
                    TAG,
                    "hook.late-attach",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
        return false;
    }

    /**
     * Fragment instance for a factory request; null for foreign tags. A tab
     * registered in {@link AgentSettingsTabRegistry} (e.g. the logs console)
     * wins over the generic panel fragment.
     */
    private synchronized Object fragmentFor(String tag) {
        if (tag == null) return null;
        if (!publishedTags().contains(tag)) return null;
        AgentSettingsTabRegistry.Tab registered = AgentSettingsTabRegistry.find(tag);
        if (registered != null) {
            try {
                return registered.createFragment();
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        TAG,
                        "hook.tab-fragment",
                        "failed",
                        "tab",
                        tag,
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
        }
        PanelFragment fragment = fragments.get(tag);
        if (fragment == null) {
            fragment = new PanelFragment(QingganExecutor.SURFACE_SETTING, tag);
            fragments.put(tag, fragment);
        }
        return fragment;
    }

    private synchronized Set<String> publishedTags() {
        Set<String> tags = new HashSet<>();
        if (activity == null) return tags;
        for (Mount mount : State.get().latest()) {
            if (QingganExecutor.SURFACE_SETTING.equals(mount.surface())
                    && mount.ownsTab()
                    && mount.condition() == null) {
                tags.add(mount.tab());
            }
        }
        return tags;
    }

    void onSystemLanguageChanged() {
        postRefresh(true, true, false);
    }

    private void postReconcile() {
        postRefresh(true, false, false);
    }

    private void postRetheme() {
        postRefresh(false, false, true);
    }

    private void postRerender() {
        postRefresh(false, true, false);
    }

    private void postRefresh(boolean reconcile, boolean render, boolean theme) {
        synchronized (refreshLock) {
            if (!running) return;
            refreshReconcile |= reconcile;
            refreshRender |= render;
            refreshTheme |= theme;
            if (refreshQueued) return;
            refreshQueued = true;
            main.post(refresh);
        }
    }

    private synchronized void reconcileQuietly() {
        if (!running) return;
        try {
            String selectedTab = selectedTabForReconcile();
            removeButtonsQuietly();
            // Withdrawn tabs must leave the fragment cache in the same pass:
            // a cached PanelFragment for an unpublished tab keeps rendering
            // stale content through rerenderQuietly/rethemeQuietly after the
            // mount (and its gate) went away.
            fragments.keySet().retainAll(publishedTags());
            // Activity saved-state restore rebuilds our PanelFragments through
            // the FragmentFactory path (no-arg ctor + saved arguments) — the
            // createFragmentByTag hook is never called for them, so without
            // adoption the restored OEM fragments sit outside the generation
            // cache and rerender/theme/route cannot manage them. The live
            // FragmentManager is the source of truth: adopt restored instances
            // for our published tags (replacing any cached stale instance).
            adoptRestoredFragmentsQuietly();
            // Withdrawal of the selected tab (agent disabled, mount closed):
            // the OEM tab state still names our removed button id, so the
            // stock onWindowFocusChanged restore dereferences
            // findViewById(lastClickTabId) == null and crashes. Before the
            // recreated buttons exist, hand the selection back to a live
            // stock tab. Per the restoration contract this must happen in
            // the same reconcile pass, not later on focus gain.
            if (currentTab != null && !publishedTags().contains(currentTab)) {
                restoreStockSelection();
                currentTab = null;
                restartSelection = null;
            }
            if (activity == null) return;
            ViewGroup menu = menuGroup(activity);
            if (menu == null || menu.getChildCount() == 0) return;
            View template = firstStockChild(menu);
            View system = stockMenuButton(menu, "menu_radio_system");
            View network = stockMenuButton(menu, "menu_radio_network");
            if (system == null || network == null) return;
            int buttonIndex = 0;
            for (Mount mount : sortedTabMounts()) {
                int insertIndex =
                        "applications".equals(mount.tab())
                                ? menu.indexOfChild(network)
                                : menu.indexOfChild(system) + 1;
                View button =
                        cloneTabButton(
                                activity,
                                menu,
                                template,
                                insertIndex == 0 ? template : system,
                                mount,
                                insertIndex,
                                buttonIndex);
                if (button != null) {
                    buttons.put(mount.tab(), button);
                    buttonIndex++;
                    if (!"applications".equals(mount.tab())) system = button;
                }
            }
            restorePublishedSelection(selectedTab);
            restoreRestartSelection();
            selectInitialApplications();
            // When Applications precedes Network, the native first row needs
            // the same inter-row margin as System. Read it from the live
            // OEM row rather than introducing our own geometry.
            if (buttons.containsKey("applications")) {
                View firstStock = firstStockChild(menu);
                if (firstStock != null
                        && firstStock.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    View stockSystem = stockMenuButton(menu, "menu_radio_system");
                    adjustFirstStockMargin(
                            firstStock,
                            ((ViewGroup.MarginLayoutParams) stockSystem.getLayoutParams())
                                    .topMargin);
                }
            }
            AgentDiagnostics.info(
                    TAG, "hook.reconcile", "published", "tabs", String.valueOf(buttons.size()));
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.reconcile",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    /** Reflective FragmentManager scan keyed by the OEM host contract. */
    private void adoptRestoredFragmentsQuietly() {
        if (activity == null) return;
        try {
            Method fragmentManager = activity.getClass().getMethod("getSupportFragmentManager");
            Object manager = fragmentManager.invoke(activity);
            if (manager == null) return;
            Method fragmentsMethod = manager.getClass().getMethod("getFragments");
            Object liveFragments = fragmentsMethod.invoke(manager);
            if (!(liveFragments instanceof List)) return;
            Set<String> published = publishedTags();
            for (Object fragment : (List<?>) liveFragments) {
                if (fragment == null) continue;
                if (!PANEL_FRAGMENT.equals(fragment.getClass().getName())) continue;
                Method tagMethod = fragment.getClass().getMethod("getTag");
                Object tag = tagMethod.invoke(fragment);
                if (tag instanceof String && published.contains(tag)) {
                    PanelFragment restored = (PanelFragment) fragment;
                    // Identity authority: the FragmentManager tag alone is
                    // NOT proof that a restored instance is our published
                    // tab — a foreign/poisoned saved state can put any
                    // PanelFragment under our tag. Only the durable saved
                    // identity (arguments survive the no-arg restore) may
                    // adopt: a fragment whose surface/tab does not name the
                    // live publication stays OUT of the generation cache,
                    // so rerender/theme never steer foreign content through
                    // our menu button (fail closed).
                    if (QingganExecutor.SURFACE_SETTING.equals(restored.surfaceForTest())
                            && tag.equals(restored.tabForTest())) {
                        // Our own durable identity: adopt into the cache.
                        PanelFragment cached = fragments.get(tag);
                        if (cached != restored) {
                            fragments.put((String) tag, restored);
                        }
                    } else {
                        // Route authority (stage 022): a MISMATCHED
                        // restored fragment still occupies the published
                        // tag in the live FragmentManager, so the OEM
                        // click route (findFragmentByTag -> show) would
                        // present a foreign page under our menu button
                        // even though the cache never adopted it. Replace
                        // the poisoned occupant with a fresh
                        // identity-bearing instance under the same tag so
                        // the OEM click shows OUR page.
                        rejectFragmentUnderTagQuietly(manager, restored);
                    }
                }
            }
        } catch (Throwable failure) {
            AgentDiagnostics.debug(
                    TAG,
                    "hook.adopt-restored",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    /**
     * Route authority (stage 022): the mismatched restored fragment
     * {@code poisoned} occupies a PUBLISHED tag in the live
     * FragmentManager. The OEM click path (findFragmentByTag -&gt; show)
     * would present whatever page that foreign identity composes under
     * our menu button. Replace the occupant in-place with a fresh
     * identity-bearing PanelFragment for the SAME tag (same container,
     * same tag key): the manager then holds OUR fragment keyed by the
     * published tag, the click shows OUR page, and the poisoned
     * instance is detached (no visible frame, inert callbacks — the
     * same dead-generation guarantees as the runtime close). A
     * subsequent adopt pass sees the replacement's own identity and
     * caches it normally.
     *
     * <p>Reflective seam discipline: identical to the adopt loop above —
     * the manager/transaction objects stay untyped (the boundary owns
     * them); only our directly-typed PanelFragment crosses into the
     * transaction call. The container is located by rendering the
     * restored content view tree of the live activity, exactly one
     * ViewGroup above the poisoned fragment's own view — the same
     * container the OEM's own changeOrCreateFragment targets by
     * R.id.main_contentView.
     */
    private void rejectFragmentUnderTagQuietly(Object manager, PanelFragment poisoned) {
        // Reflective seam discipline (same as this whole class): the
        // manager/transaction stay untyped across the classloader
        // boundary; only OUR classes (PanelFragment) cross as typed
        // values. android.view.ViewGroup is the sanctioned host view type.
        try {
            Method beginMethod = manager.getClass().getMethod("beginTransaction");
            Object transaction = beginMethod.invoke(manager);
            if (transaction == null) {
                return;
            }
            // The tag the OEM click path keys on: the POISONED fragment's
            // own FragmentManager tag (by the adopt-loop construction it
            // IS the published tag; its foreign SAVED tab was the wrong
            // identity and never a tag key).
            Method tagMethod = poisoned.getClass().getMethod("getTag");
            Object occupiedTag = tagMethod.invoke(poisoned);
            if (!(occupiedTag instanceof String)) {
                return;
            }
            String publishedTag = (String) occupiedTag;
            // Container, primary leg: exactly one ViewGroup above the
            // poisoned fragment's own live view — the same container the
            // OEM's own changeOrCreateFragment targets
            // (R.id.main_contentView in the A09 host). The page-less leg
            // (review-022): the mismatched occupant may carry a
            // null/unknown saved identity, compose NO page and therefore
            // expose no view parent. Returning there would leave the tag
            // occupied by an EMPTY fragment, and the OEM click
            // (findFragmentByTag -> show) presents a blank tab instead of
            // our published page. Recovery resolves the SAME tab container
            // the source-derived OEM host uses, by NAME (numeric ids are
            // unstable across firmware builds — see Resource): every
            // generated A09 MainActivity changeOrCreateFragment adds its
            // fragment into the id resource "main_contentView". If the
            // name resolves to no id the recovery fails closed (as
            // before), never guessing another container.
            int containerId = 0;
            View poisonedPage = poisoned.currentPage();
            if (poisonedPage != null && poisonedPage.getParent() instanceof ViewGroup) {
                containerId = ((ViewGroup) poisonedPage.getParent()).getId();
            } else {
                containerId = Resource.id((Context) activity, "id", "main_contentView");
                if (containerId == 0) {
                    return;
                }
            }
            PanelFragment replacement =
                    new PanelFragment(QingganExecutor.SURFACE_SETTING, publishedTag);
            Class<?> fragmentType = Class.forName("androidx.fragment.app.Fragment");
            java.lang.reflect.Method replaceMethod =
                    transaction
                            .getClass()
                            .getMethod("replace", int.class, fragmentType, String.class);
            replaceMethod.setAccessible(true);
            Object chained =
                    replaceMethod.invoke(transaction, containerId, replacement, publishedTag);
            java.lang.reflect.Method commitMethod =
                    chained.getClass().getMethod("commitAllowingStateLoss");
            commitMethod.setAccessible(true);
            commitMethod.invoke(chained);
            java.lang.reflect.Method executeMethod =
                    manager.getClass().getMethod("executePendingTransactions");
            executeMethod.setAccessible(true);
            executeMethod.invoke(manager);
            // The replacement carries OUR durable identity, so the
            // generation cache adopts it in the SAME pass: rerender/theme
            // must steer exactly this instance from now on.
            fragments.put(publishedTag, replacement);
        } catch (Throwable failure) {
            AgentDiagnostics.debug(
                    TAG,
                    "hook.route-authority",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private synchronized void rethemeQuietly() {
        if (!running) return;
        for (PanelFragment fragment : fragments.values()) {
            View view = fragment.currentPage();
            if (view != null) {
                Composer.retheme(view);
            }
        }
        // MainActivity.updateTheme() reskins only the 8 stock menu buttons
        // (main_menu_item_text_color ColorStateList via SkinResourceManager);
        // our clones are ours to reskin on every theme change or they keep
        // the construction-time theme colors (grey instead of black in the
        // light theme).
        for (View button : buttons.values()) {
            reskinMenuButton(button);
        }
    }

    private static void reskinMenuButton(View button) {
        if (!(button instanceof RadioButton)) return;
        try {
            Context context = button.getContext();
            int colorId = Resource.id(context, "drawable", "main_menu_item_text_color");
            if (colorId != 0) {
                ((RadioButton) button)
                        .setTextColor(
                                com.qinggan.theme.SkinResourceManager.getInstance(context)
                                        .convertToColorStateList(context.getResources(), colorId));
            }
        } catch (Throwable failure) {
            AgentDiagnostics.debug(
                    TAG,
                    "hook.retheme-button",
                    "unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private synchronized void rerenderQuietly() {
        if (!running) return;
        for (PanelFragment fragment : fragments.values()) {
            fragment.rerender();
        }
    }

    private List<Mount> sortedTabMounts() {
        List<Mount> mounts = new ArrayList<>();
        for (Mount mount : State.get().latest()) {
            if (QingganExecutor.SURFACE_SETTING.equals(mount.surface())
                    && mount.ownsTab()
                    && mount.condition() == null
                    && mount.panel() != null) {
                mounts.add(mount);
            }
        }
        Collections.sort(
                mounts,
                new java.util.Comparator<Mount>() {
                    @Override
                    public int compare(Mount left, Mount right) {
                        return Integer.compare(left.position(), right.position());
                    }
                });
        return mounts;
    }

    private void removeButtonsQuietly() {
        removeButtons(
                activity == null ? null : menuGroup(activity),
                new ArrayList<>(buttons.values()),
                stockMargin);
        stockMargin = null;
    }

    /**
     * Hands the tab selection back to a live stock tab when our selected tab
     * is being withdrawn. Synchronizes both OEM tab-state fields and the
     * checked marker so the stock focus restore lands on a real view instead
     * of our removed button id. Best effort: when the OEM fields cannot be
     * written the stock restore stays on its default path (network tab).
     */
    private synchronized void restoreStockSelection() {
        Object target = activity;
        if (target == null) return;
        try {
            ViewGroup menu = menuGroup(target);
            View stockButton = firstStockChild(menu);
            Integer stockId = stockButton == null ? null : stockButton.getId();
            if (stockId != null) {
                if (lastClickTabIdField != null) {
                    lastClickTabIdField.setInt(target, stockId);
                }
                if (currentMenuItemClickField != null) {
                    currentMenuItemClickField.setInt(target, stockId);
                }
                if (stockButton instanceof RadioButton) {
                    ((RadioButton) stockButton).setChecked(true);
                }
            }
            AgentDiagnostics.info(TAG, "hook.reconcile", "withdrew-selection");
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.reconcile",
                    "withdrew-selection-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private void adjustFirstStockMargin(View view, int margin) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        synchronized (MARGIN_OWNERS) {
            MarginOwner previous = MARGIN_OWNERS.get(view);
            int original =
                    previous != null && params.topMargin == previous.applied
                            ? previous.original
                            : params.topMargin;
            MarginOwner next = new MarginOwner(original, margin);
            MARGIN_OWNERS.put(view, next);
            stockMargin = new StockMargin(view, next);
            params.topMargin = margin;
            view.setLayoutParams(params);
        }
    }

    private static void restoreFirstStockMargin(ViewGroup menu, StockMargin margin) {
        if (margin == null) return;
        synchronized (MARGIN_OWNERS) {
            if (MARGIN_OWNERS.get(margin.view) != margin.owner) return;
            MARGIN_OWNERS.remove(margin.view);
            if (margin.view.getParent() != menu
                    || !(margin.view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams))
                return;
            ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) margin.view.getLayoutParams();
            if (params.topMargin == margin.owner.applied) {
                params.topMargin = margin.owner.original;
                margin.view.setLayoutParams(params);
            }
        }
    }

    /** First menu child that is not one of our cloned buttons. */
    private View firstStockChild(ViewGroup menu) {
        for (int index = 0; index < menu.getChildCount(); index++) {
            View child = menu.getChildAt(index);
            if (!buttons.containsValue(child)) return child;
        }
        return null;
    }

    private ViewGroup menuGroup(Object target) {
        try {
            Object group = radioGroupField.get(target);
            return group instanceof ViewGroup ? (ViewGroup) group : null;
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.menu-group",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            return null;
        }
    }

    private View stockMenuButton(ViewGroup menu, String name) {
        if (!(activity instanceof Context)) return null;
        Context context = (Context) activity;
        int id = context.getResources().getIdentifier(name, "id", context.getPackageName());
        return id == 0 ? null : menu.findViewById(id);
    }

    /** Only an untouched native menu receives the contributed initial destination. */
    private void selectInitialApplications() throws IllegalAccessException {
        boolean initialDefault = initialSelectionOwner == activity;
        initialSelectionOwner = null;
        View applications = buttons.get("applications");
        ViewGroup menu = activity == null ? null : menuGroup(activity);
        if (!(applications instanceof RadioButton)
                || !(menu instanceof RadioGroup)
                || currentTab != null
                || currentMenuItemClickField == null) return;
        int checked = ((RadioGroup) menu).getCheckedRadioButtonId();
        int current = currentMenuItemClickField.getInt(activity);
        View network = stockMenuButton(menu, "menu_radio_network");
        boolean untouched = checked == View.NO_ID && current <= 0;
        boolean freshNativeDefault =
                initialDefault
                        && network != null
                        && checked == network.getId()
                        && current == network.getId();
        if (!untouched && !freshNativeDefault) return;
        final Object owner = activity;
        if (initialSelectionQueuedOwner == owner) return;
        initialSelectionQueuedOwner = owner;
        final int expectedChecked = checked;
        final int expectedCurrent = current;
        // Reconciliation can run inside an OEM fragment lifecycle callback.
        // Its fragment method catches transaction failures internally; publishing
        // a checked radio there would falsely advertise a page it never opened.
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        if (initialSelectionQueuedOwner != owner) return;
                        initialSelectionQueuedOwner = null;
                        if (!running || activity != owner || currentTab != null) return;
                        ViewGroup liveMenu = menuGroup(owner);
                        if (!(liveMenu instanceof RadioGroup)
                                || !buttons.containsKey("applications")) return;
                        try {
                            if (((RadioGroup) liveMenu).getCheckedRadioButtonId() != expectedChecked
                                    || currentMenuItemClickField.getInt(owner) != expectedCurrent)
                                return;
                            changeTab("applications");
                            restorePublishedSelection("applications");
                        } catch (IllegalAccessException failure) {
                            AgentDiagnostics.error(
                                    TAG,
                                    "ui.initial.selection",
                                    "failed",
                                    "exception",
                                    AgentDiagnostics.failureClass(failure));
                        }
                    }
                });
    }

    /**
     * Clones the live template menu button through the same native
     * AttributeSet from the live layout: identical class, style attributes
     * and LayoutParams generated by the real radio group. The button text is
     * the tab id (MVP label; the customer-supplied label arrives with the
     * agent-settings rework).
     */
    private View cloneTabButton(
            Object target,
            ViewGroup menu,
            View template,
            View spacingTemplate,
            Mount mount,
            int insertIndex,
            int buttonIndex) {
        try {
            final String tag = mount.tab();
            // target is the hooked MainActivity instance (an Activity, hence a
            // Context) — it is NOT a View; casting it to View throws.
            Context context = (Context) target;
            int templateId = template.getId();
            if (templateId == 0) return null;
            Resources resources = context.getResources();
            int layoutId = resources.getIdentifier(MENU_LAYOUT, "layout", context.getPackageName());
            if (layoutId == 0) return null;
            XmlResourceParser parser = resources.getLayout(layoutId);
            View button = null;
            try {
                if (!seekToId(parser, templateId)) return null;
                LayoutInflater inflater = LayoutInflater.from(context);
                button = inflater.createView(parser.getName(), null, parser);
                if (button == null) return null;
                ViewGroup.MarginLayoutParams cloneParams =
                        (ViewGroup.MarginLayoutParams)
                                copyLayoutParams(spacingTemplate.getLayoutParams());
                button.setLayoutParams(cloneParams);
            } finally {
                parser.close();
            }
            if (!(button instanceof RadioButton)) return null;
            // Tab label: the customer-supplied localized title when present,
            // the raw tab tag otherwise.
            String label = tag;
            if (mount.tabTitle() != null) {
                label = mount.tabTitle().resolve(QingganExecutor.effectiveLanguage());
            }
            ((RadioButton) button).setText(label);
            // Skin-resolved text color (theme-dependent), same as the stock
            // buttons get in MainActivity.updateTheme().
            reskinMenuButton(button);
            button.setId(tabButtonId(context, buttonIndex));
            button.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            changeTab(tag);
                        }
                    });
            menu.addView(button, Math.max(0, Math.min(insertIndex, menu.getChildCount())));
            return button;
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.clone-button",
                    "failed",
                    "tab",
                    mount.tab(),
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            return null;
        }
    }

    private synchronized void changeTab(String tag) {
        currentTab = tag;
        Object target = activity;
        Method change = changeFragmentMethod;
        if (target == null || change == null) return;
        try {
            change.invoke(target, tag);
            observeTabRoute(tag);
            // Make the OEM tab state point at OUR button so its own restore
            // paths (onWindowFocusChanged setChecked(lastClickTabId), the
            // onCheckedChanged currentMenuItemClick guard) keep the Voboost tab
            // selected instead of flashing back to Network. performMenuOpen's
            // id switch is a no-op for our generated ids, so writing them is
            // safe on both sides.
            View button = buttons.get(tag);
            if (button != null) {
                if (lastClickTabIdField != null) {
                    lastClickTabIdField.setInt(target, button.getId());
                }
                if (currentMenuItemClickField != null) {
                    currentMenuItemClickField.setInt(target, button.getId());
                }
            }
            restartSelection =
                    target instanceof Activity
                            ? new RestartSelection(((Activity) target).getComponentName(), tag)
                            : null;
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.change-tab",
                    "failed",
                    "tab",
                    tag,
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private String selectedTabForReconcile() {
        if (currentTab == null || Boolean.FALSE.equals(tabButtonChecked(currentTab))) {
            restartSelection = null;
            return null;
        }
        return currentTab;
    }

    private void restorePublishedSelection(String tag) throws IllegalAccessException {
        if (tag == null || !tag.equals(currentTab)) return;
        View button = buttons.get(tag);
        Object target = activity;
        if (!(button instanceof RadioButton) || target == null) return;
        RadioButton radio = (RadioButton) button;
        RadioGroup group =
                radio.getParent() instanceof RadioGroup ? (RadioGroup) radio.getParent() : null;
        // Removing a checked child leaves RadioGroup's cached ID intact. A
        // replacement with that ID must clear the cache before being selected.
        if (group != null && group.getCheckedRadioButtonId() == radio.getId() && !radio.isChecked())
            group.clearCheck();
        if (lastClickTabIdField != null) lastClickTabIdField.setInt(target, button.getId());
        if (currentMenuItemClickField != null)
            currentMenuItemClickField.setInt(target, button.getId());
        if (group != null) group.check(radio.getId());
        else radio.setChecked(true);
    }

    /**
     * View id for our cloned tab buttons. MainActivity.onWindowFocusChanged
     * logs {@code Resources.getResourceName(lastClickTabId)} before restoring
     * the tab, so a View.generateViewId() value (no resource entry) crashes
     * the process the moment our id reaches that field. Use ids of existing
     * OEM resources that are never view ids in this activity (layout names);
     * they resolve in getResourceName and uniquely identify our buttons.
     */
    private static int tabButtonId(Context context, int insertIndex) {
        String[] candidates = {"layout_menu_with_icon", "activity_root"};
        String name = insertIndex < candidates.length ? candidates[insertIndex] : null;
        if (name != null) {
            int id = context.getResources().getIdentifier(name, "layout", context.getPackageName());
            if (id != 0) return id;
        }
        return View.generateViewId();
    }

    /** The native radio is authoritative; OEM lifecycle may reset its tab-state fields. */
    private Boolean tabButtonChecked(String tag) {
        View button = buttons.get(tag);
        if (activity == null || !(button instanceof RadioButton)) return null;
        return ((RadioButton) button).isChecked();
    }

    private static boolean seekToId(XmlResourceParser parser, int targetId) throws Exception {
        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG
                    && parser.getAttributeResourceValue(ANDROID_NS, "id", 0) == targetId) {
                return true;
            }
            eventType = parser.next();
        }
        return false;
    }

    /**
     * Copies LayoutParams through the nearest copy constructor so margin
     * fields survive (RadioGroup.LayoutParams inherits its copy constructor
     * from LinearLayout.LayoutParams).
     */
    private static ViewGroup.LayoutParams copyLayoutParams(ViewGroup.LayoutParams params)
            throws Exception {
        Class<?> base = ViewGroup.LayoutParams.class;
        Class<?> search = params.getClass();
        while (search != null && search != base) {
            try {
                Constructor<?> ctor = params.getClass().getConstructor(search);
                return (ViewGroup.LayoutParams) ctor.newInstance(params);
            } catch (NoSuchMethodException missing) {
                search = search.getSuperclass();
            }
        }
        return params;
    }

    @Override
    public synchronized void close() {
        running = false;
        // Buttons must leave the live OEM menu even though cleanup below
        // drops the ownership state synchronously: the queued removal can
        // run after close() returns, so it takes a snapshot of the button
        // set and the menu instead of reading the cleared fields (a removal
        // through a stale field silently left the physical views mounted).
        final List<View> ownedButtons = new ArrayList<>(buttons.values());
        final ViewGroup menu = activity == null ? null : menuGroup(activity);
        final StockMargin ownedMargin = stockMargin;
        stockMargin = null;
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        removeButtons(menu, ownedButtons, ownedMargin);
                    }
                });
        cleanup();
    }

    /** Synchronized snapshot removal used by both the live and queued paths. */
    private synchronized void removeButtons(
            ViewGroup menu, List<View> ownedButtons, StockMargin margin) {
        for (View button : ownedButtons) {
            if (menu != null) {
                menu.removeView(button);
            }
        }
        restoreFirstStockMargin(menu, margin);
        // Only drop ownership when our buttons are the ones removed: a
        // replacement publication's buttons are not ours to forget.
        if (!ownedButtons.isEmpty() && ownedButtons.equals(new ArrayList<>(buttons.values()))) {
            buttons.clear();
        }
    }

    private synchronized void cleanup() {
        initialSelectionOwner = null;
        initialSelectionQueuedOwner = null;
        restartSelection = null;
        restartResumeOwner = null;
        restartResumeSelection = null;
        restartIntent = null;
        restartIntentOwner = null;
        synchronized (refreshLock) {
            main.removeCallbacks(refresh);
            refreshQueued = refreshReconcile = refreshRender = refreshTheme = false;
        }
        if (stateRegistration != null) {
            try {
                stateRegistration.close();
            } catch (Throwable failure) {
                AgentDiagnostics.error(
                        TAG,
                        "hook.cleanup",
                        "state-unsubscribe-failed",
                        "exception",
                        AgentDiagnostics.failureClass(failure));
            }
            stateRegistration = null;
        }
        unhookQuietly(createFragmentHook, "createFragmentByTag");
        if (createFragmentHook == null || !createFragmentHook.installed()) {
            createFragmentHook = null;
        }
        unhookQuietly(focusChangedHook, "onWindowFocusChanged");
        if (focusChangedHook == null || !focusChangedHook.installed()) {
            focusChangedHook = null;
        }
        unhookQuietly(onCreateHook, "onCreate");
        if (onCreateHook == null || !onCreateHook.installed()) {
            onCreateHook = null;
        }
        unhookQuietly(onNewIntentHook, "onNewIntent");
        if (onNewIntentHook == null || !onNewIntentHook.installed()) {
            onNewIntentHook = null;
        }
        unhookQuietly(postResumeHook, "onPostResume");
        if (postResumeHook == null || !postResumeHook.installed()) {
            postResumeHook = null;
        }
        unhookQuietly(onDestroyHook, "onDestroy");
        if (onDestroyHook == null || !onDestroyHook.installed()) {
            onDestroyHook = null;
        }
        unhookQuietly(updateThemeHook, "updateTheme");
        if (updateThemeHook == null || !updateThemeHook.installed()) {
            updateThemeHook = null;
        }
        // Hook handles that failed to unhook stay returned for a retry;
        // only the definitely-removed intermediate state is cleared here.
        activity = null;
        buttons.clear();
        fragments.clear();
    }

    private static void unhookQuietly(HookHandle handle, String name) {
        if (handle == null) return;
        try {
            handle.unhook();
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    TAG,
                    "hook.unhook",
                    "failed",
                    "seam",
                    name,
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }
}
