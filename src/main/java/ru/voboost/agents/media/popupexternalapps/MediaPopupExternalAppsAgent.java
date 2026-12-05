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
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.ImageView;
import android.widget.TextView;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;
import ru.voboost.reflect.Reflect;

/**
 * Shows the stock Island media popup for eligible Android media sessions.
 *
 * <p>The agent runs inside {@code com.qinggan.app.islandapp} and selects the
 * first active {@code STATE_PLAYING + USAGE_MEDIA} session with a title.
 *
 * <ul>
 *   <li>captures the existing singleton's initialized media client on the main
 *   thread and retains an {@code init(Context)} after-hook for early startup;
 *   <li>yields external popup ownership after an accepted stock attach or a
 *   stock UI update for the currently attached media item;
 *   <li>registers a {@link MediaSessionManager} active-sessions listener and
 *   watches the selected controller's metadata through a
 *   {@link MediaController.Callback};
 *   <li>writes sanitized title and artist into {@code mediaName} and
 *   {@code mediaSinger}, writes artwork or the stock placeholder into
 *   {@code mediaIcon}, and submits the existing OEM item to
 *   {@code requestAttachIsland}.
 * </ul>
 *
 * <p>The host must expose the required classes, methods and fields and have
 * access to active Android media sessions. The agent deduplicates against the
 * last accepted track key and clears it on stock takeover or stop. Successful
 * external attachment schedules a hide after 3000 ms. An accepted replacement
 * or stock takeover supersedes the previous hide.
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
    private HookHandle requestAttachHook;
    private HookHandle updateUiHook;
    private Capabilities capabilities;
    private final ThreadLocal<Boolean> externalAttach = new ThreadLocal<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong generation = new AtomicLong(0);
    private final AtomicReference<Object> clientRef = new AtomicReference<>(null);
    private final Object popupLock = new Object();
    private volatile OwnedPopup ownedPopup;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String lastShownKey;
    private List<MediaController> latestControllers;
    // These registrations and their removal are confined to the main looper.
    private MediaSessionManager sessionManager;
    private MediaSessionManager.OnActiveSessionsChangedListener sessionListener;
    private MediaController watchedController;
    private MediaController.Callback watchedCallback;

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
        requestAttachHook =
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
        if (!initHook.installed() || !requestAttachHook.installed() || !updateUiHook.installed()) {
            initHook.unhook();
            requestAttachHook.unhook();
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
        generation.incrementAndGet();
        if (ctx == null) return;
        ctx.scheduler()
                .runOnMainThreadAndWait(
                        new Runnable() {
                            @Override
                            public void run() {
                                main.removeCallbacksAndMessages(null);
                                latestControllers = null;
                                try {
                                    OwnedPopup popup = ownedPopup;
                                    if (popup != null) detachPopup(popup);
                                } finally {
                                    unregisterSessionListener();
                                }
                            }
                        });
        if (initHook != null) {
            AgentCleanup.unhook(initHook);
            initHook = null;
        }
        if (requestAttachHook != null) {
            AgentCleanup.unhook(requestAttachHook);
            requestAttachHook = null;
        }
        if (updateUiHook != null) {
            AgentCleanup.unhook(updateUiHook);
            updateUiHook = null;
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
            Class<?> mediaInfo =
                    Class.forName("com.qinggan.media.helper.base.bean.QinMediaInfo", false, target);
            Method updateUi = cls.getDeclaredMethod("updateUI", mediaInfo);
            Class<?> itemType = islandItem.getType();
            Method requestAttach =
                    MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                            cls, "requestAttachIsland", itemType);
            Method requestDetach =
                    MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                            cls, "requestDetachIsland", itemType);
            Method isAttached =
                    MediaPopupExternalAppsHookLookup.uniquePublicHierarchyMethod(
                            cls, "isIslandItemAttach", itemType);
            if (updateUi == null
                    || updateUi.getParameterTypes().length != 1
                    || updateUi.getReturnType() != void.class
                    || requestAttach == null
                    || requestAttach.getReturnType() != boolean.class
                    || requestDetach == null
                    || requestDetach.getReturnType() != boolean.class
                    || isAttached == null
                    || isAttached.getReturnType() != boolean.class) {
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
        setOwnedPopup(null);
        generation.incrementAndGet();
        lastShownKey = null;
        // Leave the session registrations active so the next media track can be observed.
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
                                            if (running.get() && sessionListener == this)
                                                postEvaluate(controllers);
                                        }
                                    };
                            manager.addOnActiveSessionsChangedListener(listener, null);
                            sessionManager = manager;
                            sessionListener = listener;
                            if (!running.get()) return;
                            List<MediaController> active = manager.getActiveSessions(null);
                            AgentDiagnostics.info(
                                    AGENT_ID,
                                    "session.listener",
                                    "registered",
                                    "active_sessions",
                                    active == null ? 0 : active.size());
                            evaluateSessions(active);
                        } catch (Throwable t) {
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
            try {
                clearControllerWatch();
            } finally {
                if (sessionListener != null) {
                    sessionManager.removeOnActiveSessionsChangedListener(sessionListener);
                    sessionListener = null;
                    sessionManager = null;
                    AgentDiagnostics.debug(AGENT_ID, "session.listener", "removed");
                }
            }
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
        // Each policy entry shares its position with the corresponding controller.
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
            winner = candidates.get(decision.winnerIndex());
        }
        watchController(winner);
        if (winner == null || !decision.show()) {
            // A duplicate keeps its controller watch and the current hide deadline.
            if (decision == MediaPopupExternalAppsSessionPolicy.Decision.NONE) {
                // Invalidate a render queued before the last eligible session disappeared.
                generation.incrementAndGet();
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
        if (!running.get() || winner == watchedController) return;
        try {
            clearControllerWatch();
            if (winner == null) return;
            MediaController.Callback callback =
                    new MediaController.Callback() {
                        @Override
                        public void onMetadataChanged(MediaMetadata metadata) {
                            if (running.get() && watchedCallback == this)
                                postEvaluate(sessionsOf());
                        }
                    };
            try {
                winner.registerCallback(callback, main);
            } catch (RuntimeException registrationFailure) {
                // Registration can fail after taking effect. Keep the exact handle if cleanup
                // also fails so stop can retry it.
                try {
                    winner.unregisterCallback(callback);
                } catch (RuntimeException cleanupFailure) {
                    registrationFailure.addSuppressed(cleanupFailure);
                    watchedController = winner;
                    watchedCallback = callback;
                }
                throw registrationFailure;
            }
            watchedController = winner;
            watchedCallback = callback;
            AgentDiagnostics.debug(
                    AGENT_ID, "session.watch", "registered", "package", winner.getPackageName());
        } catch (RuntimeException failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "session.watch",
                    "update-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        }
    }

    private void clearControllerWatch() {
        if (watchedController == null) return;
        watchedController.unregisterCallback(watchedCallback);
        watchedController = null;
        watchedCallback = null;
    }

    private List<MediaController> sessionsOf() {
        try {
            if (sessionManager != null) return sessionManager.getActiveSessions(null);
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

    /** Render through the stock client views and schedule a hide after an accepted attach. */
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
        Object titleView = r.getField(client, FIELD_MEDIA_NAME);
        Object artistView = r.getField(client, FIELD_MEDIA_SINGER);
        Object iconView = r.getField(client, FIELD_MEDIA_ICON);
        if (!(titleView instanceof TextView)
                || !(artistView instanceof TextView)
                || !(iconView instanceof ImageView)) {
            AgentDiagnostics.debug(AGENT_ID, "popup.render", "ignored-stock-views-unavailable");
            return;
        }
        TextView name = (TextView) titleView;
        TextView singer = (TextView) artistView;
        ImageView icon = (ImageView) iconView;
        CharSequence previousTitle = TextUtils.stringOrSpannedString(name.getText());
        CharSequence previousArtist = TextUtils.stringOrSpannedString(singer.getText());
        Drawable previousArtwork = icon.getDrawable();
        boolean attached = false;
        try {
            // OEM attaches these same views and can consume their contents during this call.
            name.setText(title);
            singer.setText(artist);
            if (artwork != null) icon.setImageBitmap(artwork);
            else icon.setImageResource(capabilities.placeholder);
            externalAttach.set(Boolean.TRUE);
            attached = Boolean.TRUE.equals(r.callRequired(client, "requestAttachIsland", item));
        } catch (RuntimeException failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "popup.render",
                    "attach-failed",
                    "exception",
                    AgentDiagnostics.failureClass(failure));
        } finally {
            externalAttach.remove();
            if (!attached) {
                name.setText(previousTitle);
                singer.setText(previousArtist);
                icon.setImageDrawable(previousArtwork);
            }
        }
        if (!attached) return;
        lastShownKey = shownKey;
        final OwnedPopup popup = new OwnedPopup(client, item, current);
        setOwnedPopup(popup);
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
                        if (!running.get()) return;
                        try {
                            detachPopup(popup);
                        } catch (RuntimeException failure) {
                            AgentDiagnostics.error(
                                    AGENT_ID,
                                    "popup.detach",
                                    "cleanup-pending",
                                    "exception",
                                    AgentDiagnostics.failureClass(failure));
                        }
                    }
                },
                POPUP_DURATION_MS);
    }

    private void setOwnedPopup(OwnedPopup popup) {
        synchronized (popupLock) {
            ownedPopup = popup;
        }
    }

    private void detachPopup(OwnedPopup popup) {
        if (ownedPopup != popup) return;
        Reflect r = ctx.reflect();
        if (!Boolean.TRUE.equals(r.callRequired(popup.client, "requestDetachIsland", popup.item))
                && !Boolean.FALSE.equals(
                        r.callRequired(popup.client, "isIslandItemAttach", popup.item))) {
            throw new IllegalStateException("island-popup-detach-pending");
        }
        synchronized (popupLock) {
            if (ownedPopup == popup) ownedPopup = null;
        }
        AgentDiagnostics.info(AGENT_ID, "popup.detach", "complete", "generation", popup.generation);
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

    private static String stringOf(MediaMetadata metadata, String key) {
        String value = metadata.getString(key);
        return value == null ? "" : value;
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

    private static final class OwnedPopup {
        final Object client;
        final Object item;
        final long generation;

        OwnedPopup(Object client, Object item, long generation) {
            this.client = client;
            this.item = item;
            this.generation = generation;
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
