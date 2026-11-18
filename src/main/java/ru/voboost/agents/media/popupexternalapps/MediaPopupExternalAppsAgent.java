package ru.voboost.agents.media.popupexternalapps;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.TextView;

import ru.voboost.agents.*;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.reflect.Reflect;

/**
 * media-popup-external-apps: shows the stock island media popup for any app
 * that is playing media — not only the OEM music applications.
 *
 * <h2>Design (blueprint doc 19 + user decision 2026-08-15)</h2> The agent runs
 * inside {@code com.qinggan.app.islandapp}. There is deliberately no package
 * allowlist: any active {@code STATE_PLAYING + USAGE_MEDIA} Android media
 * session with a title is eligible. The agent:
 *
 * <ul>
 *   <li>captures the existing singleton's initialized media client on the main
 *   thread and retains an {@code init(Context)} after-hook for early startup;
 *   <li>observes accepted stock attach and updates of the currently attached
 *   item: only an actual stock takeover cancels the external popup generation;
 *   <li>registers a {@link MediaSessionManager} active-sessions listener (the
 *   A11 host already uses this API in-process for Cloud Desk; A9 access is a
 *   device probe gate) plus a {@link MediaController.Callback} on the selected
 *   controller for metadata changes;
 *   <li>renders through the captured stock client only: sanitized title/artist
 *   into {@code mediaName}/{@code mediaSinger}, artwork into
 *   {@code mediaIcon}, then the inherited {@code requestAttachIsland/
 *   requestDetachIsland(islandItem)} — exactly the OEM 70px media item, fixed
 *   3000 ms lifecycle, no fabricated {@code QinMediaInfo}, no call to
 *   {@code attachIsland} or {@code toMediaHomePage()}.
 * </ul>
 *
 * <p>The host is accepted only after its exact class, method and field contract
 * is detected. Duplicate track keys never re-show; a new generation cancels
 * the pending hide.
 *
 * <h2>AgentConfig</h2> Agent config slice: {@code {"enabled": true}} while
 * {@code agentIslandExternalMediaPopup} is on.
 */
public final class MediaPopupExternalAppsAgent implements Agent {
    private static final String AGENT_ID = "media-popup-external-apps";

    private static final String HOST_PACKAGE = "com.qinggan.app.islandapp";
    private static final String MEDIA_CLIENT =
            "com.pateo.voyah.mediaLand.isLand.view.IsLandMediaClient";
    private static final String FIELD_ISLAND_ITEM = "islandItem";
    private static final String FIELD_MEDIA_NAME = "mediaName";
    private static final String FIELD_MEDIA_SINGER = "mediaSinger";
    private static final String FIELD_MEDIA_ICON = "mediaIcon";
    private static final long POPUP_DURATION_MS = 3000L;
    private static final int ARTWORK_MAX_PX = 240;

    private AgentContext ctx;
    private HookHandle initHook;
    private HookHandle reqIsLandHook;
    private HookHandle updateUiHook;
    private Capabilities capabilities;
    private final ThreadLocal<Boolean> externalAttach = new ThreadLocal<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong generation = new AtomicLong(0);
    private final AtomicReference<Object> clientRef = new AtomicReference<>(null);
    private final AtomicBoolean sessionsAccessible = new AtomicBoolean(false);
    private final AtomicBoolean popupOwned = new AtomicBoolean(false);
    private final Handler main = new Handler(Looper.getMainLooper());
    private String lastShownKey;
    private List<MediaController> latestControllers;
    private volatile MediaSessionManager.OnActiveSessionsChangedListener sessionListener;
    private volatile MediaController watchedController;
    private volatile MediaController.Callback watchedCallback;

    @Override
    public void start(AgentContext ctx) {
        this.ctx = ctx;
        AgentDiagnostics.debug(AGENT_ID, "agent.start", "requested");
        String actualHostPackage = hostPackage();
        if (!HOST_PACKAGE.equals(actualHostPackage)) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "host.verify",
                    "mismatch",
                    "expected",
                    HOST_PACKAGE,
                    "actual",
                    actualHostPackage);
            throw new IllegalStateException("unexpected host package: " + actualHostPackage);
        }
        AgentDiagnostics.debug(
                AGENT_ID, "host.verify", "matched", "host_package", actualHostPackage);
        HookEngine hooker = ctx.hooker();
        capabilities = requireCapabilities(hooker);
        AgentDiagnostics.info(AGENT_ID, "capability.detect", "matched");
        initHook =
                hooker.hook(
                        capabilities.init,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam p) {
                                if (p.throwable() != null) return;
                                clientRef.set(p.thiz());
                                main.post(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (running.get())
                                                    evaluateSessions(latestControllers);
                                            }
                                        });
                                AgentDiagnostics.debug(
                                        AGENT_ID, "stock-client.capture", "complete");
                            }
                        });
        reqIsLandHook =
                hooker.hook(
                        capabilities.requestAttach,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam p) {
                                if (p.throwable() == null
                                        && Boolean.TRUE.equals(p.result())
                                        && p.thiz() == clientRef.get()
                                        && !Boolean.TRUE.equals(externalAttach.get())
                                        && p.arg(0)
                                                == ctx.reflect()
                                                        .getField(p.thiz(), FIELD_ISLAND_ITEM)) {
                                    yieldToStock();
                                }
                            }
                        });
        updateUiHook =
                hooker.hook(
                        capabilities.updateUi,
                        new HookMethod() {
                            @Override
                            protected void after(HookParam p) {
                                if (p.throwable() != null || p.thiz() != clientRef.get()) return;
                                Object item = ctx.reflect().getField(p.thiz(), FIELD_ISLAND_ITEM);
                                Object current =
                                        ctx.reflect()
                                                .call(
                                                        p.thiz(),
                                                        "getCurrentIslandItem",
                                                        p.thiz().toString());
                                if (item != null && current == item) yieldToStock();
                            }
                        });
        if (!initHook.installed() || !reqIsLandHook.installed() || !updateUiHook.installed()) {
            initHook.unhook();
            reqIsLandHook.unhook();
            updateUiHook.unhook();
            AgentDiagnostics.error(AGENT_ID, "hook.install", "incomplete-rolled-back");
            throw new IllegalStateException("IsLandMediaClient hooks not installed");
        }
        AgentDiagnostics.info(AGENT_ID, "hook.install", "complete", "count", 3);
        running.set(true);
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        if (running.get()) captureExistingClient();
                    }
                });
        registerSessionListener();
        AgentDiagnostics.info(AGENT_ID, "agent.start", "initialized");
    }

    @Override
    public void onConfigChanged(AgentConfig cfg) {
        // The daemon applies semantic changes through stop/start of this
        // agent; the slice carries no extra parameters.
        AgentDiagnostics.debug(AGENT_ID, "agent.config", "ignored-checkbox-only");
    }

    @Override
    public void stop() {
        AgentDiagnostics.debug(AGENT_ID, "agent.stop", "requested", "running", running.get());
        running.set(false);
        latestControllers = null;
        generation.incrementAndGet();
        main.removeCallbacksAndMessages(null);
        unregisterSessionListener();
        if (initHook != null) {
            AgentCleanup.unhook(initHook);
            initHook = null;
        }
        if (reqIsLandHook != null) {
            AgentCleanup.unhook(reqIsLandHook);
            reqIsLandHook = null;
        }
        if (updateUiHook != null) {
            AgentCleanup.unhook(updateUiHook);
            updateUiHook = null;
        }
        final Object client = clientRef.get();
        if (client != null && popupOwned.get()) {
            final long current = generation.get();
            ctx.scheduler()
                    .runOnMainThreadAndWait(
                            new Runnable() {
                                @Override
                                public void run() {
                                    // Detach only a popup this generation still owns;
                                    // never close one the stock client took over.
                                    if (generation.get() != current
                                            || !popupOwned.compareAndSet(true, false)) {
                                        AgentDiagnostics.debug(
                                                AGENT_ID,
                                                "popup.detach",
                                                "ignored-stale-generation");
                                        return;
                                    }
                                    Object item = ctx.reflect().getField(client, FIELD_ISLAND_ITEM);
                                    if (item != null) {
                                        ctx.reflect().call(client, "requestDetachIsland", item);
                                        AgentDiagnostics.debug(
                                                AGENT_ID, "popup.detach", "requested-on-stop");
                                    } else {
                                        AgentDiagnostics.debug(
                                                AGENT_ID,
                                                "popup.detach",
                                                "ignored-item-unavailable");
                                    }
                                }
                            });
        }
        clientRef.set(null);
        lastShownKey = null;
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "complete");
    }

    /** OEM metadata and item types are resolved through the bound host loader. */
    private Capabilities requireCapabilities(HookEngine hooker) {
        try {
            // Resolve the stock client through the runtime-bound target
            // loader (the same host reference the hooks act on) instead of a
            // global fallback; a field/method shape comparison is only
            // meaningful inside one loader.
            ClassLoader target = ctx.targetClassLoader();
            Class<?> cls = Class.forName(MEDIA_CLIENT, false, target);
            Class<?> contextClass = Class.forName("android.content.Context", false, target);
            Member init = cls.getDeclaredMethod("init", contextClass);
            if (((Method) init).getReturnType() != void.class) {
                throw new NoSuchMethodException("init(Context):void");
            }
            Field islandItem = cls.getDeclaredField(FIELD_ISLAND_ITEM);
            Field mediaName = cls.getDeclaredField(FIELD_MEDIA_NAME);
            Field mediaSinger = cls.getDeclaredField(FIELD_MEDIA_SINGER);
            Field mediaIcon = cls.getDeclaredField(FIELD_MEDIA_ICON);
            if (!TextView.class.isAssignableFrom(mediaName.getType())
                    || !TextView.class.isAssignableFrom(mediaSinger.getType())
                    || !ImageView.class.isAssignableFrom(mediaIcon.getType())) {
                throw new NoSuchFieldException("island-media-view-field-shape");
            }
            Method requestAttach = null;
            Method requestDetach = null;
            Class<?> mediaInfo =
                    Class.forName("com.qinggan.media.helper.base.bean.QinMediaInfo", false, target);
            Method updateUi = cls.getDeclaredMethod("updateUI", mediaInfo);
            Class<?> itemType = islandItem.getType();
            requestAttach =
                    MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                            cls, "requestAttachIsland", itemType);
            requestDetach =
                    MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                            cls, "requestDetachIsland", itemType);
            if (updateUi == null
                    || updateUi.getParameterTypes().length != 1
                    || updateUi.getReturnType() != void.class
                    || requestAttach == null
                    || requestAttach.getReturnType() != boolean.class
                    || requestDetach == null) {
                throw new NoSuchMethodException("island-render-contract");
            }
            Class<?> center = Class.forName("com.qinggan.app.vehicle.IslandCenter", false, target);
            Method existing = center.getDeclaredMethod("getInstance");
            if (!Modifier.isStatic(existing.getModifiers()) || existing.getReturnType() != center) {
                throw new NoSuchMethodException("existing-island-center");
            }
            Class<?> base = Class.forName("com.qinggan.app.island.BaseIslandCenter", false, target);
            if (!base.isAssignableFrom(center))
                throw new NoSuchFieldException("island-center-base");
            Field clients = base.getDeclaredField("mIslandClients");
            if (!List.class.isAssignableFrom(clients.getType()))
                throw new NoSuchFieldException("island-clients");
            Method currentItem =
                    MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                            cls, "getCurrentIslandItem", String.class);
            if (currentItem == null || currentItem.getReturnType() != itemType)
                throw new NoSuchMethodException("current-island-item");
            Context context = (Context) appContext();
            int placeholder =
                    context.getResources()
                            .getIdentifier("medialand_icon", "drawable", context.getPackageName());
            if (placeholder == 0) throw new NoSuchFieldException("stock-media-placeholder");
            clients.setAccessible(true);
            updateUi.setAccessible(true);
            return new Capabilities(
                    init, requestAttach, updateUi, existing, clients, cls, placeholder);
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "capability.detect",
                    "unsupported",
                    "exception",
                    AgentDiagnostics.failureClass(t),
                    "message",
                    AgentDiagnostics.failureMessage(t));
            throw new IllegalStateException("unsupported Island capability contract", t);
        }
    }

    private void captureExistingClient() {
        try {
            Object center = capabilities.existingCenter.invoke(null);
            if (center == null) return;
            Object value = capabilities.clients.get(center);
            if (!(value instanceof List)) return;
            Object selected = null;
            for (Object candidate : (List<?>) value) {
                if (!capabilities.clientType.isInstance(candidate)) continue;
                if (selected != null)
                    throw new IllegalStateException("ambiguous-stock-media-client");
                selected = candidate;
            }
            if (selected != null && ctx.reflect().getField(selected, FIELD_ISLAND_ITEM) != null) {
                clientRef.set(selected);
                evaluateSessions(latestControllers);
            }
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "stock-client.capture",
                    "existing-unavailable",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private void yieldToStock() {
        popupOwned.set(false);
        generation.incrementAndGet();
        lastShownKey = null;
        // Generation invalidation cancels only our queued render/hide work.
        // Session registration and metadata observation must keep running.
        AgentDiagnostics.info(AGENT_ID, "popup.priority", "yielded-to-stock");
    }

    private void registerSessionListener() {
        AgentDiagnostics.debug(AGENT_ID, "session.listener", "registration-requested");
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        if (!running.get()) {
                            AgentDiagnostics.debug(
                                    AGENT_ID, "session.listener", "ignored-agent-stopped");
                            return;
                        }
                        try {
                            Object context = appContext();
                            if (context == null) {
                                AgentDiagnostics.error(
                                        AGENT_ID,
                                        "session.listener",
                                        "application-context-unavailable");
                                return;
                            }
                            Object service =
                                    ctx.reflect()
                                            .call(context, "getSystemService", "media_session");
                            if (!(service instanceof MediaSessionManager)) {
                                AgentDiagnostics.error(
                                        AGENT_ID, "session.listener", "service-unavailable");
                                return;
                            }
                            MediaSessionManager manager = (MediaSessionManager) service;
                            MediaSessionManager.OnActiveSessionsChangedListener listener =
                                    new MediaSessionManager.OnActiveSessionsChangedListener() {
                                        @Override
                                        public void onActiveSessionsChanged(
                                                List<MediaController> controllers) {
                                            postEvaluate(controllers);
                                        }
                                    };
                            manager.addOnActiveSessionsChangedListener(listener, null);
                            sessionListener = listener;
                            sessionsAccessible.set(true);
                            List<MediaController> active = manager.getActiveSessions(null);
                            AgentDiagnostics.info(
                                    AGENT_ID,
                                    "session.listener",
                                    "registered",
                                    "active_sessions",
                                    active == null ? 0 : active.size());
                            evaluateSessions(active);
                        } catch (Throwable t) {
                            // A9 probe gate: without MediaSession access the
                            // agent stays inert and the OEM popup is untouched.
                            AgentDiagnostics.error(
                                    AGENT_ID,
                                    "session.listener",
                                    "access-denied",
                                    "exception",
                                    AgentDiagnostics.failureClass(t),
                                    "message",
                                    AgentDiagnostics.failureMessage(t));
                        }
                    }
                });
    }

    private void unregisterSessionListener() {
        AgentDiagnostics.debug(AGENT_ID, "session.listener", "removal-requested");
        try {
            MediaController controller = watchedController;
            MediaController.Callback callback = watchedCallback;
            if (controller != null && callback != null) {
                controller.unregisterCallback(callback);
                watchedController = null;
                watchedCallback = null;
            }
            MediaSessionManager.OnActiveSessionsChangedListener listener = sessionListener;
            if (listener == null || !sessionsAccessible.get()) {
                AgentDiagnostics.debug(AGENT_ID, "session.listener", "ignored-not-registered");
                return;
            }
            Object context = appContext();
            Object service = ctx.reflect().call(context, "getSystemService", "media_session");
            if (!(service instanceof MediaSessionManager)) {
                throw new IllegalStateException("media-session-manager-unavailable-on-stop");
            }
            ((MediaSessionManager) service).removeOnActiveSessionsChangedListener(listener);
            sessionListener = null;
            AgentDiagnostics.debug(AGENT_ID, "session.listener", "removed");
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "session.listener",
                    "removal-failed",
                    "exception",
                    AgentDiagnostics.failureClass(t));
            if (t instanceof RuntimeException) throw (RuntimeException) t;
            if (t instanceof Error) throw (Error) t;
            throw new IllegalStateException("media-session-listener-cleanup-pending", t);
        }
    }

    /** Marshal session-listener callbacks onto the main looper. */
    private void postEvaluate(final List<MediaController> controllers) {
        AgentDiagnostics.debug(
                AGENT_ID,
                "session.evaluate",
                "queued",
                "sessions",
                controllers == null ? 0 : controllers.size());
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        evaluateSessions(controllers);
                    }
                });
    }

    private void evaluateSessions(List<MediaController> controllers) {
        if (!running.get()) {
            AgentDiagnostics.debug(AGENT_ID, "session.evaluate", "ignored-agent-stopped");
            return;
        }
        if (controllers == null) {
            AgentDiagnostics.debug(AGENT_ID, "session.evaluate", "ignored-no-session-list");
            return;
        }
        latestControllers = new ArrayList<>(controllers);
        // Route the bounded decision through the pure policy: every callback
        // marshals a snapshot and the policy owns eligibility, winner choice
        // (first eligible in list order) and lastShownKey dedupe. The decision
        // carries only the track key, so the winner controller is re-resolved
        // from the same snapshot with the same key contract.
        final List<MediaController> candidates = new ArrayList<>(controllers.size());
        final List<MediaPopupExternalAppsSessionPolicy.Session> sessions =
                new ArrayList<>(controllers.size());
        for (MediaController controller : controllers) {
            if (controller == null) continue;
            candidates.add(controller);
            sessions.add(controllerSession(controller));
        }
        final MediaPopupExternalAppsSessionPolicy.Decision decision =
                MediaPopupExternalAppsSessionPolicy.evaluate(
                        new MediaPopupExternalAppsSessionPolicy.Snapshot() {
                            @Override
                            public List<MediaPopupExternalAppsSessionPolicy.Session> sessions() {
                                return sessions;
                            }
                        },
                        lastShownKey);
        MediaController winner = null;
        if (decision != MediaPopupExternalAppsSessionPolicy.Decision.NONE) {
            // Resolve the eligible winner for BOTH outcomes: on show it
            // renders, on duplicate it is still the session under watch —
            // the original inline loop kept watching before dedupe, and a
            // same-session track change only arrives through the watched
            // controller's metadata callback.
            for (MediaController controller : candidates) {
                if (trackKey(controller).equals(decision.trackKey())) {
                    winner = controller;
                    break;
                }
            }
        }
        watchController(winner);
        if (winner == null || !decision.show()) {
            // None eligible, or the duplicate-track dedupe: keep the watch
            // (winner still resolved above) but never re-render — the
            // original loop returned before the render tail on dedupe, so
            // repeat metadata callbacks must not re-pop or restart the
            // 3s hide timer.
            if (decision == MediaPopupExternalAppsSessionPolicy.Decision.NONE) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "session.evaluate",
                        "no-eligible-session",
                        "sessions",
                        controllers.size());
            } else {
                AgentDiagnostics.debug(AGENT_ID, "popup.schedule", "ignored-duplicate-track");
            }
            return;
        }
        final String shownKey = decision.trackKey();
        final String title = MediaPopupExternalAppsIslandMetadataPolicy.sanitize(titleOf(winner));
        final String artist = MediaPopupExternalAppsIslandMetadataPolicy.sanitize(artistOf(winner));
        final Bitmap artwork = artworkOf(winner);
        final long current = generation.incrementAndGet();
        AgentDiagnostics.debug(
                AGENT_ID,
                "popup.schedule",
                "queued",
                "package",
                winner.getPackageName(),
                "generation",
                current,
                "artwork",
                artwork != null);
        main.post(
                new Runnable() {
                    @Override
                    public void run() {
                        if (!running.get() || generation.get() != current) {
                            AgentDiagnostics.debug(
                                    AGENT_ID, "popup.render", "ignored-stale-request");
                            return;
                        }
                        render(title, artist, artwork, current, shownKey);
                    }
                });
    }

    private void watchController(final MediaController winner) {
        if (winner == null) {
            if (watchedController != null && watchedCallback != null) {
                watchedController.unregisterCallback(watchedCallback);
            }
            watchedController = null;
            watchedCallback = null;
            AgentDiagnostics.debug(AGENT_ID, "session.watch", "cleared");
            return;
        }
        if (winner == watchedController) {
            AgentDiagnostics.debug(
                    AGENT_ID, "session.watch", "retained", "package", winner.getPackageName());
            return;
        }
        if (watchedController != null && watchedCallback != null) {
            watchedController.unregisterCallback(watchedCallback);
        }
        watchedController = winner;
        watchedCallback =
                new MediaController.Callback() {
                    @Override
                    public void onMetadataChanged(MediaMetadata metadata) {
                        postEvaluate(sessionsOf(winner));
                    }
                };
        try {
            winner.registerCallback(watchedCallback, main);
            AgentDiagnostics.debug(
                    AGENT_ID, "session.watch", "registered", "package", winner.getPackageName());
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "session.watch",
                    "registration-failed",
                    "package",
                    winner.getPackageName(),
                    "exception",
                    AgentDiagnostics.failureClass(t));
        }
    }

    private List<MediaController> sessionsOf(MediaController anchor) {
        try {
            Object context = appContext();
            Object service = ctx.reflect().call(context, "getSystemService", "media_session");
            if (service instanceof MediaSessionManager) {
                return ((MediaSessionManager) service).getActiveSessions(null);
            }
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "session.query",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(t));
        }
        return null;
    }

    /** Render through the stock client views and run the OEM 3 s lifecycle. */
    private void render(
            String title, String artist, Bitmap artwork, long current, String shownKey) {
        Object client = clientRef.get();
        if (client == null) {
            AgentDiagnostics.debug(AGENT_ID, "popup.render", "ignored-stock-client-unavailable");
            return;
        }
        Reflect r = ctx.reflect();
        Object item = r.getField(client, FIELD_ISLAND_ITEM);
        if (item == null) {
            AgentDiagnostics.debug(AGENT_ID, "popup.render", "ignored-island-item-unavailable");
            return;
        }
        setText(r.getField(client, FIELD_MEDIA_NAME), title);
        setText(r.getField(client, FIELD_MEDIA_SINGER), artist);
        Object icon = r.getField(client, FIELD_MEDIA_ICON);
        if (artwork != null) setBitmap(icon, artwork);
        else if (icon instanceof ImageView)
            ((ImageView) icon).setImageResource(capabilities.placeholder);
        try {
            externalAttach.set(Boolean.TRUE);
            if (!Boolean.TRUE.equals(r.callRequired(client, "requestAttachIsland", item))) return;
        } catch (RuntimeException failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "popup.render",
                    "attach-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            return;
        } finally {
            externalAttach.remove();
        }
        lastShownKey = shownKey;
        popupOwned.set(true);
        AgentDiagnostics.info(
                AGENT_ID,
                "popup.render",
                "attached",
                "generation",
                current,
                "duration_ms",
                POPUP_DURATION_MS,
                "artwork",
                artwork != null);
        main.postDelayed(
                new Runnable() {
                    @Override
                    public void run() {
                        if (!running.get() || generation.get() != current) {
                            AgentDiagnostics.debug(
                                    AGENT_ID, "popup.detach", "ignored-stale-generation");
                            return;
                        }
                        if (!popupOwned.compareAndSet(true, false)) return;
                        Object stillClient = clientRef.get();
                        if (stillClient == null) {
                            AgentDiagnostics.debug(
                                    AGENT_ID, "popup.detach", "ignored-stock-client-unavailable");
                            return;
                        }
                        Object stillItem = ctx.reflect().getField(stillClient, FIELD_ISLAND_ITEM);
                        if (stillItem != null) {
                            ctx.reflect().call(stillClient, "requestDetachIsland", stillItem);
                            AgentDiagnostics.info(
                                    AGENT_ID, "popup.detach", "complete", "generation", current);
                        } else {
                            AgentDiagnostics.debug(
                                    AGENT_ID, "popup.detach", "ignored-island-item-unavailable");
                        }
                    }
                },
                POPUP_DURATION_MS);
    }

    /** Marshals one MediaController into the pure policy Session snapshot. */
    private static MediaPopupExternalAppsSessionPolicy.Session controllerSession(
            final MediaController controller) {
        return new MediaPopupExternalAppsSessionPolicy.Session() {
            @Override
            public boolean isPlaying() {
                PlaybackState state = controller.getPlaybackState();
                return state != null && state.getState() == PlaybackState.STATE_PLAYING;
            }

            @Override
            public boolean isMediaUsage() {
                return isPlayingMedia(controller);
            }

            @Override
            public String title() {
                return titleOf(controller);
            }

            @Override
            public String artist() {
                return artistOf(controller);
            }

            @Override
            public String packageName() {
                return controller.getPackageName();
            }

            @Override
            public String mediaId() {
                MediaMetadata metadata = controller.getMetadata();
                return metadata == null
                        ? ""
                        : stringOf(metadata, MediaMetadata.METADATA_KEY_MEDIA_ID);
            }
        };
    }

    private static boolean isPlayingMedia(MediaController controller) {
        PlaybackState state = controller.getPlaybackState();
        if (state == null || state.getState() != PlaybackState.STATE_PLAYING) return false;
        MediaController.PlaybackInfo info = controller.getPlaybackInfo();
        return info != null
                && info.getAudioAttributes() != null
                && info.getAudioAttributes().getUsage()
                        == android.media.AudioAttributes.USAGE_MEDIA;
    }

    private static String titleOf(MediaController controller) {
        MediaMetadata metadata = controller.getMetadata();
        if (metadata == null) return null;
        String title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null || title.isEmpty()) {
            title = metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        }
        return title == null || title.isEmpty() ? null : title;
    }

    private static String artistOf(MediaController controller) {
        MediaMetadata metadata = controller.getMetadata();
        if (metadata == null) return "";
        String artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null || artist.isEmpty()) {
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        }
        return artist == null ? "" : artist;
    }

    private static Bitmap artworkOf(MediaController controller) {
        MediaMetadata metadata = controller.getMetadata();
        if (metadata == null) return null;
        Bitmap art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) return null;
        int width = art.getWidth();
        int height = art.getHeight();
        int max = Math.max(width, height);
        if (max <= ARTWORK_MAX_PX) return art;
        float scale = ARTWORK_MAX_PX / (float) max;
        return Bitmap.createScaledBitmap(
                art, Math.round(width * scale), Math.round(height * scale), true);
    }

    private static String trackKey(MediaController controller) {
        MediaMetadata metadata = controller.getMetadata();
        String mediaId =
                metadata == null ? "" : stringOf(metadata, MediaMetadata.METADATA_KEY_MEDIA_ID);
        return MediaPopupExternalAppsIslandMetadataPolicy.trackKey(
                controller.getPackageName(), mediaId, titleOf(controller), artistOf(controller));
    }

    private static String stringOf(MediaMetadata metadata, String key) {
        String value = metadata.getString(key);
        return value == null ? "" : value;
    }

    private static void setText(Object view, String text) {
        if (view instanceof TextView) ((TextView) view).setText(text == null ? "" : text);
    }

    private static void setBitmap(Object view, Bitmap bitmap) {
        if (view instanceof ImageView) ((ImageView) view).setImageBitmap(bitmap);
    }

    private String hostPackage() {
        Object context = appContext();
        if (context == null) return null;
        Object value = ctx.reflect().call(context, "getPackageName");
        return value instanceof String ? (String) value : null;
    }

    private Object appContext() {
        // Prefer the bound application context (the agent runtime injects the
        // real host Application); fall back to ActivityThread only when the
        // runtime context was not provided. Same host identity either way.
        try {
            Object provided = ctx == null ? null : ctx.androidContext();
            String providedPackage =
                    provided == null
                            ? null
                            : (String) ctx.reflect().call(provided, "getPackageName");
            if (provided != null && providedPackage != null) {
                return provided;
            }
        } catch (Throwable ignored) {
            // fall through to the ActivityThread resolution below
        }
        try {
            Reflect r = ctx.reflect();
            Class<?> at = r.use("android.app.ActivityThread");
            if (at == null) return null;
            Method method = null;
            for (Method m : at.getDeclaredMethods()) {
                if ("currentApplication".equals(m.getName()) && m.getParameterTypes().length == 0) {
                    method = m;
                    break;
                }
            }
            if (method == null) return null;
            method.setAccessible(true);
            Object app = method.invoke(null);
            return app == null ? null : r.call(app, "getApplicationContext");
        } catch (Throwable t) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "application-context.resolve",
                    "failed",
                    "exception",
                    AgentDiagnostics.failureClass(t),
                    "message",
                    AgentDiagnostics.failureMessage(t));
            return null;
        }
    }

    private static final class Capabilities {
        final Member init;
        final Member requestAttach;
        final Member updateUi;
        final Method existingCenter;
        final Field clients;
        final Class<?> clientType;
        final int placeholder;

        Capabilities(
                Member init,
                Member requestAttach,
                Member updateUi,
                Method existingCenter,
                Field clients,
                Class<?> clientType,
                int placeholder) {
            this.init = init;
            this.requestAttach = requestAttach;
            this.updateUi = updateUi;
            this.existingCenter = existingCenter;
            this.clients = clients;
            this.clientType = clientType;
            this.placeholder = placeholder;
        }
    }
}
