package com.pateo.voyah.mediaLand.isLand.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Looper;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowMediaSessionManager;
import org.robolectric.util.ReflectionHelpers;

import com.qinggan.app.islandsdk.IslandClient;
import com.qinggan.app.islandsdk.IslandItem;

import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.HookCallback;
import ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Exercises external popup session selection, rendering and cleanup with the Free Android 9
 * 6.0.3 Island fixture.
 *
 * <p>The agent captures the stock client after init and yields ownership when stock attaches
 * the media item or updates it while attached. Duplicate and empty stock requests preserve
 * the external hide deadline. A foreign host is rejected before hook installation.
 *
 * <p>The fixture also checks stock request deduplication and the distinct WECAR_FLOW and DAB
 * enum identities that share id 15.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public final class MediaPopupOemChainTest {

    private static final String TARGET = "com.qinggan.app.islandapp";

    @Test
    public void stopDoesNotDetachStockPopupAfterExternalOwnershipWasYielded() throws Throwable {
        assertStopDetachCount(true, 0);
    }

    @Test
    public void stopDetachesAnExternalPopupExactlyOnce() throws Throwable {
        assertStopDetachCount(false, 1);
    }

    private void assertStopDetachCount(boolean stockTakesOver, int expected) throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent =
                startAgent(application, TARGET, hooks);
        IsLandMediaClient client = new IsLandMediaClient();
        try {
            for (int i = 0; i < hooks.hooked.size(); i++) {
                if ("init".equals(hooks.hooked.get(i).getName()))
                    hooks.callbacks.get(i).invoke(new Object[] {client, application});
            }
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            java.lang.reflect.Field generationField =
                    agent.getClass().getDeclaredField("generation");
            generationField.setAccessible(true);
            long generation =
                    ((java.util.concurrent.atomic.AtomicLong) generationField.get(agent)).get();
            Method render =
                    agent.getClass()
                            .getDeclaredMethod(
                                    "render",
                                    String.class,
                                    String.class,
                                    android.graphics.Bitmap.class,
                                    long.class,
                                    String.class);
            render.setAccessible(true);
            render.invoke(agent, "Track", "Artist", null, generation, "external-track");
            assertEquals(
                    java.util.Collections.singletonList("attach:MEDIA"),
                    com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS);
            if (stockTakesOver) {
                for (int i = 0; i < hooks.hooked.size(); i++) {
                    if ("requestAttachIsland".equals(hooks.hooked.get(i).getName()))
                        hooks.callbacks
                                .get(i)
                                .invoke(new Object[] {client, client.getIslandItem()});
                }
            }
            com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.clear();
            agent.stop();
            agent.stop();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(
                    expected,
                    java.util.Collections.frequency(
                            com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS,
                            "detach:MEDIA"));
        } finally {
            agent.stop();
        }
    }

    @Test
    public void playingMediaUsesActualPlaybackInfoAudioAttributes() throws Exception {
        android.media.session.MediaSession session =
                new android.media.session.MediaSession(
                        RuntimeEnvironment.getApplication(), "popup");
        try {
            session.setPlaybackToLocal(
                    new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .build());
            session.setPlaybackState(
                    new android.media.session.PlaybackState.Builder()
                            .setState(android.media.session.PlaybackState.STATE_PLAYING, 0, 1)
                            .build());
            android.media.session.MediaController controller = session.getController();
            configureController(
                    controller,
                    android.media.AudioAttributes.USAGE_MEDIA,
                    android.media.session.PlaybackState.STATE_PLAYING);
            Method adapter =
                    ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent.class
                            .getDeclaredMethod(
                                    "isPlayingMedia", android.media.session.MediaController.class);
            adapter.setAccessible(true);
            assertEquals(true, adapter.invoke(null, controller));
            session.setPlaybackToLocal(
                    new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                            .build());
            configureController(
                    controller,
                    android.media.AudioAttributes.USAGE_ALARM,
                    android.media.session.PlaybackState.STATE_PLAYING);
            assertEquals(false, adapter.invoke(null, controller));
            session.setPlaybackState(
                    new android.media.session.PlaybackState.Builder()
                            .setState(android.media.session.PlaybackState.STATE_PAUSED, 0, 0)
                            .build());
            configureController(
                    controller,
                    android.media.AudioAttributes.USAGE_MEDIA,
                    android.media.session.PlaybackState.STATE_PAUSED);
            assertEquals(false, adapter.invoke(null, controller));
            configureController(
                    controller,
                    android.media.AudioAttributes.USAGE_MEDIA,
                    android.media.session.PlaybackState.STATE_PLAYING);
            Shadows.shadowOf(controller).setPlaybackInfo(null);
            assertEquals(false, adapter.invoke(null, controller));
            Shadows.shadowOf(controller).setPlaybackState(null);
            assertEquals(false, adapter.invoke(null, controller));
        } finally {
            session.release();
        }
    }

    @Test
    public void earlySessionRetriesWhenStockClientInitializesAndOnlySuccessfulRenderDedupes()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent =
                startAgent(application, TARGET, hooks);
        android.media.session.MediaSession session =
                new android.media.session.MediaSession(application, "late");
        try {
            session.setPlaybackToLocal(
                    new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .build());
            session.setPlaybackState(
                    new android.media.session.PlaybackState.Builder()
                            .setState(android.media.session.PlaybackState.STATE_PLAYING, 0, 1)
                            .build());
            session.setMetadata(
                    new android.media.MediaMetadata.Builder()
                            .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "Track")
                            .build());
            Method evaluate = agent.getClass().getDeclaredMethod("evaluateSessions", List.class);
            evaluate.setAccessible(true);
            android.media.session.MediaController controller = session.getController();
            configureController(
                    controller,
                    android.media.AudioAttributes.USAGE_MEDIA,
                    android.media.session.PlaybackState.STATE_PLAYING);
            Shadows.shadowOf(controller)
                    .setMetadata(
                            new android.media.MediaMetadata.Builder()
                                    .putString(
                                            android.media.MediaMetadata.METADATA_KEY_TITLE, "Track")
                                    .build());
            List<android.media.session.MediaController> sessions =
                    java.util.Collections.singletonList(controller);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            evaluate.invoke(agent, sessions);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(0, com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.size());
            java.lang.reflect.Field key = agent.getClass().getDeclaredField("lastShownKey");
            key.setAccessible(true);
            assertNull("failed render cannot acknowledge track", key.get(agent));
            RejectingClient client = new RejectingClient();
            for (int i = 0; i < hooks.hooked.size(); i++) {
                if ("init".equals(hooks.hooked.get(i).getName())) {
                    hooks.callbacks.get(i).invoke(new Object[] {client, application});
                }
            }
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull("rejected attach cannot acknowledge track", key.get(agent));
            assertEquals("late init must retry the retained session once", 1, client.attempts);
            assertEquals(0, com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.size());
            client.accepted = true;
            evaluate.invoke(agent, sessions);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(
                    java.util.Collections.singletonList("attach:MEDIA"),
                    com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS);
            assertNotNull(key.get(agent));
            evaluate.invoke(agent, sessions);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(1, com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.size());
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
            assertEquals(
                    java.util.Arrays.asList("attach:MEDIA", "detach:MEDIA"),
                    com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS);
        } finally {
            agent.stop();
            session.release();
        }
    }

    @Test
    @Config(shadows = RegistrationBlockingShadow.class)
    public void stopRemovesListenerWhoseRegistrationWasInFlight() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RegistrationBlockingShadow manager =
                (RegistrationBlockingShadow)
                        Shadows.shadowOf(application.getSystemService(MediaSessionManager.class));
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, new RecordingHooks());
        manager.running = ReflectionHelpers.getField(agent, "running");
        FutureTask<Void> stop =
                new FutureTask<>(
                        () -> {
                            assertTrue(manager.registered.await(3, TimeUnit.SECONDS));
                            agent.stop();
                            return null;
                        });
        Thread worker = new Thread(stop, "popup-fixture-stop");
        worker.start();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!stop.isDone() && System.nanoTime() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                Thread.yield();
            }
            stop.get(3, TimeUnit.SECONDS);
            assertTrue(
                    "stop must remove the listener registered before cleanup",
                    manager.listeners().isEmpty());
        } finally {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            agent.stop();
        }
    }

    @Implements(MediaSessionManager.class)
    public static class RegistrationBlockingShadow extends ShadowMediaSessionManager {
        final CountDownLatch registered = new CountDownLatch(1);
        AtomicBoolean running;

        @Implementation
        @Override
        protected void addOnActiveSessionsChangedListener(
                MediaSessionManager.OnActiveSessionsChangedListener listener, ComponentName name) {
            super.addOnActiveSessionsChangedListener(listener, name);
            registered.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (running.get() && System.nanoTime() < deadline) Thread.yield();
            assertTrue("stop must enter while registration is in flight", !running.get());
        }

        Set<MediaSessionManager.OnActiveSessionsChangedListener> listeners() {
            return ReflectionHelpers.getField(this, "listeners");
        }
    }

    @Test
    public void rejectedAttachRestoresStockTextAndArtwork() throws Throwable {
        assertAttachFailureRestoresViews(false);
    }

    @Test
    public void throwingAttachRestoresStockTextAndArtwork() throws Throwable {
        assertAttachFailureRestoresViews(true);
    }

    private void assertAttachFailureRestoresViews(boolean throwsOnAttach) throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        RejectingClient client = new RejectingClient();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        try {
            hook(hooks, "init").invoke(new Object[] {client, application});
            client.throwsOnAttach = throwsOnAttach;
            client.getMediaName().setText("Stock title");
            client.getMediaSinger().setText("Stock artist");
            Drawable icon =
                    new BitmapDrawable(
                            application.getResources(),
                            Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888));
            client.getMediaIcon().setImageDrawable(icon);
            render(agent, null, "rejected");
            assertEquals(1, client.attempts);
            assertEquals("Stock title", client.getMediaName().getText().toString());
            assertEquals("Stock artist", client.getMediaSinger().getText().toString());
            assertSame(icon, client.getMediaIcon().getDrawable());
            assertTrue(IslandClient.ISLAND_REQUESTS.isEmpty());
        } finally {
            agent.stop();
        }
    }

    @Test
    public void emptySessionsDiscardQueuedPopupButKeepAnAcceptedPopupsHideDeadline()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        IsLandMediaClient client = new IsLandMediaClient();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        MediaSession session = new MediaSession(application, "queued-popup");
        try {
            hook(hooks, "init").invoke(new Object[] {client, application});
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            MediaController controller =
                    popupController(session, PlaybackState.STATE_PLAYING, "Track");
            evaluate(agent, controller);
            evaluate(agent);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(IslandClient.ISLAND_REQUESTS.isEmpty());

            evaluate(agent, controller);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            evaluate(agent);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
            assertEquals(
                    Arrays.asList("attach:MEDIA", "detach:MEDIA"), IslandClient.ISLAND_REQUESTS);
        } finally {
            agent.stop();
            session.release();
        }
    }

    @Test
    public void rejectedReplacementKeepsPreviousAcceptedPopupHide() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        RejectingClient client = new RejectingClient();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        MediaSession session = new MediaSession(application, "replacement");
        try {
            client.accepted = true;
            hook(hooks, "init").invoke(new Object[] {client, application});
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            MediaController controller =
                    popupController(session, PlaybackState.STATE_PLAYING, "First");
            evaluate(agent, controller);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            client.accepted = false;
            Shadows.shadowOf(controller).setMetadata(track("Second"));
            evaluate(agent, controller);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
            assertEquals(
                    Arrays.asList("attach:MEDIA", "detach:MEDIA"), IslandClient.ISLAND_REQUESTS);
        } finally {
            agent.stop();
            session.release();
        }
    }

    @Test
    public void rejectedTimedDetachRemainsOwnedForStop() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        RejectingClient client = new RejectingClient();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        try {
            client.accepted = true;
            client.rejectDetach = true;
            hook(hooks, "init").invoke(new Object[] {client, application});
            render(agent, null, "external");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
            assertEquals(1, client.detachAttempts);
            client.rejectDetach = false;
            agent.stop();
            agent.stop();
            assertEquals(2, client.detachAttempts);
            assertEquals(
                    Arrays.asList("attach:MEDIA", "detach:MEDIA"), IslandClient.ISLAND_REQUESTS);
        } finally {
            agent.stop();
        }
    }

    @Test
    public void rejectedStopDetachAcceptsAnOemConfirmedAbsentItem() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        RejectingClient client = new RejectingClient();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        try {
            client.accepted = true;
            hook(hooks, "init").invoke(new Object[] {client, application});
            render(agent, null, "external");
            assertTrue(client.requestDetachIsland(client.getIslandItem()));
            client.rejectDetach = true;
            agent.stop();
            agent.stop();
            assertEquals(2, client.detachAttempts);
        } finally {
            agent.stop();
        }
    }

    @Test
    public void throwingStopDetachReportsPendingAndRetries() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        RejectingClient client = new RejectingClient();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        try {
            client.accepted = true;
            client.throwsOnDetach = true;
            hook(hooks, "init").invoke(new Object[] {client, application});
            render(agent, null, "external");
            assertThrows(IllegalStateException.class, agent::stop);
            client.throwsOnDetach = false;
            agent.stop();
            agent.stop();
            assertEquals(2, client.detachAttempts);
            assertEquals(
                    Arrays.asList("attach:MEDIA", "detach:MEDIA"), IslandClient.ISLAND_REQUESTS);
        } finally {
            client.throwsOnDetach = false;
            agent.stop();
        }
    }

    @Test
    public void sameTrackInPausedControllerDoesNotStealPlayingControllerWatch() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        MediaPopupExternalAppsAgent agent = startAgent(application, TARGET, hooks);
        MediaSession first = new MediaSession(application, "first");
        MediaSession second = new MediaSession(application, "second");
        try {
            IsLandMediaClient client = new IsLandMediaClient();
            hook(hooks, "init").invoke(new Object[] {client, application});
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            MediaController paused = popupController(first, PlaybackState.STATE_PAUSED, "Shared");
            MediaController playing =
                    popupController(second, PlaybackState.STATE_PLAYING, "Shared");
            evaluate(agent, paused, playing);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            evaluate(agent, paused, playing);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(Shadows.shadowOf(paused).getCallbacks().isEmpty());
            assertEquals(1, Shadows.shadowOf(playing).getCallbacks().size());
            assertEquals(
                    java.util.Collections.singletonList("attach:MEDIA"),
                    IslandClient.ISLAND_REQUESTS);
        } finally {
            agent.stop();
            first.release();
            second.release();
        }
    }

    private static MediaController popupController(MediaSession session, int state, String title) {
        MediaController controller = session.getController();
        configureController(controller, AudioAttributes.USAGE_MEDIA, state);
        Shadows.shadowOf(controller).setMetadata(track(title));
        return controller;
    }

    private static MediaMetadata track(String title) {
        return new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .build();
    }

    private static void evaluate(MediaPopupExternalAppsAgent agent, MediaController... controllers)
            throws ReflectiveOperationException {
        Method method = agent.getClass().getDeclaredMethod("evaluateSessions", List.class);
        method.setAccessible(true);
        method.invoke(agent, Arrays.asList(controllers));
    }

    public static class RejectingClient extends IsLandMediaClient {
        boolean accepted;
        boolean throwsOnAttach;
        boolean rejectDetach;
        boolean throwsOnDetach;
        int attempts;
        int detachAttempts;

        @Override
        public boolean requestAttachIsland(com.qinggan.app.islandsdk.IslandItem item) {
            attempts++;
            if (throwsOnAttach) throw new IllegalStateException("attach transport failed");
            return accepted && super.requestAttachIsland(item);
        }

        @Override
        public boolean requestDetachIsland(IslandItem item) {
            detachAttempts++;
            if (throwsOnDetach) throw new IllegalStateException("detach transport failed");
            return !rejectDetach && super.requestDetachIsland(item);
        }
    }

    private static void configureController(
            android.media.session.MediaController controller, int usage, int state) {
        android.media.AudioAttributes attributes =
                new android.media.AudioAttributes.Builder().setUsage(usage).build();
        android.media.session.MediaController.PlaybackInfo info =
                org.robolectric.util.ReflectionHelpers.callConstructor(
                        android.media.session.MediaController.PlaybackInfo.class,
                        org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 1),
                        org.robolectric.util.ReflectionHelpers.ClassParameter.from(
                                android.media.AudioAttributes.class, attributes),
                        org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 2),
                        org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 10),
                        org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 5));
        Shadows.shadowOf(controller).setPlaybackInfo(info);
        Shadows.shadowOf(controller)
                .setPlaybackState(
                        new android.media.session.PlaybackState.Builder()
                                .setState(state, 0, 1)
                                .build());
    }

    @Before
    public void resetFixtureBoundaries() {
        com.qinggan.app.vehicle.IslandCenter.resetForTest();
        IsLandMediaClient.REQ_ISLAND_CALLS.clear();
        IsLandMediaClient.ON_LAND_SHOW_CALLS.clear();
        IsLandMediaClient.HIDE_CALLS.clear();
        IsLandMediaClient.ISLAND_LIFECYCLE_LINE.clear();
        com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.clear();
    }

    private static class RecordingHooks implements AgentFixtureContexts.Hooks {
        final List<Method> hooked = new ArrayList<>();
        final List<HookCallback> callbacks = new ArrayList<>();
        final AtomicInteger unhooks = new AtomicInteger();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            hooked.add((Method) target);
            callbacks.add((HookCallback) callback);
            return (Method) target;
        }

        @Override
        public boolean unhook(Member target) {
            unhooks.incrementAndGet();
            return true;
        }
    }

    private ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent startAgent(
            Application application, final String process, RecordingHooks hooks) throws Throwable {
        ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent =
                new ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent();
        agent.start(
                AgentFixtureContexts.createWithHooks(
                        "media-popup-external-apps",
                        enabledSlice(),
                        ru.voboost.agents.AgentRuntimeFacts.known(
                                "8155", "free", 9, "hybrid", "china"),
                        new android.content.ContextWrapper(application) {
                            @Override
                            public String getPackageName() {
                                return process;
                            }
                        },
                        IsLandMediaClient.class.getClassLoader(),
                        process,
                        hooks));
        return agent;
    }

    private static JSONObject enabledSlice() throws Throwable {
        JSONObject config = new JSONObject();
        try {
            config.put("enabled", true);
        } catch (Throwable ignored) {
        }
        return new JSONObject(config.toString());
    }

    @Test
    public void stockSourceTakesPrecedenceOverExternalPopupAndOriginalCallbackRunsOnce()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent =
                startAgent(application, TARGET, hooks);
        try {
            assertEquals(3, hooks.hooked.size());
            IsLandMediaClient client = new IsLandMediaClient();
            hook(hooks, "init").invoke(new Object[] {client, application});
            assertEquals(70, client.getIslandItem().getHeight());
            Object info = new Object();
            client.reqIsLand(com.qinggan.media.helper.MediaEnum.USB_MUSIC, info);
            client.reqIsLand(com.qinggan.media.helper.MediaEnum.USB_MUSIC, info);
            assertEquals(2, IsLandMediaClient.REQ_ISLAND_CALLS.size());
            assertEquals(1, IsLandMediaClient.ON_LAND_SHOW_CALLS.size());
            hook(hooks, "requestAttachIsland")
                    .invoke(new Object[] {client, client.getIslandItem()});
        } finally {
            agent.stop();
        }
        assertEquals(3, hooks.unhooks.get());
    }

    private static HookCallback hook(RecordingHooks hooks, String name) {
        for (int i = 0; i < hooks.hooked.size(); i++)
            if (name.equals(hooks.hooked.get(i).getName())) return hooks.callbacks.get(i);
        throw new AssertionError(name);
    }

    private static void render(
            ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent,
            android.graphics.Bitmap art,
            String key)
            throws Exception {
        java.lang.reflect.Field generationField = agent.getClass().getDeclaredField("generation");
        generationField.setAccessible(true);
        long generation =
                ((java.util.concurrent.atomic.AtomicLong) generationField.get(agent)).get();
        Method method =
                agent.getClass()
                        .getDeclaredMethod(
                                "render",
                                String.class,
                                String.class,
                                android.graphics.Bitmap.class,
                                long.class,
                                String.class);
        method.setAccessible(true);
        method.invoke(agent, "Track", "Artist", art, generation, key);
    }

    @Test
    public void lateEnableCapturesInitializedSingletonAndNoArtworkRestoresStockPlaceholder()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        IsLandMediaClient client = new IsLandMediaClient();
        client.init(application);
        com.qinggan.app.vehicle.IslandCenter.setClientsForTest(client);
        RecordingHooks hooks = new RecordingHooks();
        ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent =
                startAgent(application, TARGET, hooks);
        try {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            android.graphics.Bitmap bitmap =
                    android.graphics.Bitmap.createBitmap(
                            2, 2, android.graphics.Bitmap.Config.ARGB_8888);
            render(agent, bitmap, "with-art");
            assertTrue(
                    client.getMediaIcon().getDrawable()
                            instanceof android.graphics.drawable.BitmapDrawable);
            assertEquals(
                    bitmap,
                    ((android.graphics.drawable.BitmapDrawable) client.getMediaIcon().getDrawable())
                            .getBitmap());
            render(agent, null, "without-art");
            assertEquals(
                    application
                            .getResources()
                            .getIdentifier(
                                    "medialand_icon", "drawable", application.getPackageName()),
                    Shadows.shadowOf(client.getMediaIcon().getDrawable()).getCreatedFromResId());
            assertEquals(2, com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.size());
        } finally {
            agent.stop();
        }
    }

    @Test
    public void duplicateAndEmptyOemRequestsKeepExternalHideWhileActualUpdateYields()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        ru.voboost.agents.media.popupexternalapps.MediaPopupExternalAppsAgent agent =
                startAgent(application, TARGET, hooks);
        IsLandMediaClient client = new IsLandMediaClient();
        try {
            hook(hooks, "init").invoke(new Object[] {client, application});
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Object info = new Object();
            client.reqIsLand(com.qinggan.media.helper.MediaEnum.USB_MUSIC, info);
            render(agent, null, "external");
            client.reqIsLand(com.qinggan.media.helper.MediaEnum.USB_MUSIC, info);
            client.reqIsLand(com.qinggan.media.helper.MediaEnum.USB_MUSIC, null);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
            assertEquals(
                    1,
                    java.util.Collections.frequency(
                            com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS,
                            "detach:MEDIA"));
            render(agent, null, "external-again");
            hook(hooks, "updateUI")
                    .invoke(
                            new Object[] {
                                client, new com.qinggan.media.helper.base.bean.QinMediaInfo()
                            });
            com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS.clear();
            agent.stop();
            assertEquals(
                    0,
                    java.util.Collections.frequency(
                            com.qinggan.app.islandsdk.IslandClient.ISLAND_REQUESTS,
                            "detach:MEDIA"));
        } finally {
            agent.stop();
        }
    }

    @Test
    public void wecarFlowAndDabId15StayDistinctIdentitiesAndLookupMatchesSourceOrder() {
        // The id-15 collision: the by-id lookup returns the first source
        // declaration (WECAR_FLOW), and the enum identities never merge.
        com.qinggan.media.helper.MediaEnum byId =
                com.qinggan.media.helper.MediaEnum.getMediaEnumById(15);
        assertEquals(com.qinggan.media.helper.MediaEnum.WECAR_FLOW, byId);
        assertTrue(
                com.qinggan.media.helper.MediaEnum.WECAR_FLOW
                        != com.qinggan.media.helper.MediaEnum.DAB);
        assertEquals(
                com.qinggan.media.helper.MediaEnum.NO,
                com.qinggan.media.helper.MediaEnum.getMediaEnumBySt("missing-source"));
        assertEquals(
                com.qinggan.media.helper.MediaEnum.USB_MUSIC,
                com.qinggan.media.helper.MediaEnum.getMediaEnumBySt("USB_MUSIC"));
        assertEquals(
                com.qinggan.media.helper.MediaEnum.NO,
                com.qinggan.media.helper.MediaEnum.getMediaEnumById(999));
        assertTrue(
                com.qinggan.media.helper.MediaEnum.isEmpty(com.qinggan.media.helper.MediaEnum.NO));
        assertTrue(com.qinggan.media.helper.MediaEnum.isEmpty(null));
        assertTrue(
                !com.qinggan.media.helper.MediaEnum.isEmpty(
                        com.qinggan.media.helper.MediaEnum.DAB));
    }

    @Test
    public void foreignHostPackageFailsClosedBeforeAnyHook() throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        RecordingHooks hooks = new RecordingHooks();
        try {
            startAgent(application, "com.some.other.host", hooks);
            throw new AssertionError("foreign host must fail closed");
        } catch (IllegalStateException expected) {
            // unexpected host package — no hooks installed
        }
        assertEquals(0, hooks.hooked.size());
    }
}
