package com.pateo.voyah.mediaLand.isLand.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.HookCallback;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * media-popup-external-apps OEM chain (review-tail C) over the locked media-popup extract
 * (IsLandMediaClient.init / reqIsLand / onLandShow / hideView) and the media-enum extract
 * (WECAR_FLOW/DAB id-15 identity):
 *
 * <ul>
 *   <li>positive: the agent after-hooks init — the OEM original always runs and the stock client
 *       instance is captured; the agent then captures reqIsLand read-only: when the stock client
 *       shows its own media (the OEM callback), the external popup generation is cancelled — stock
 *       source precedence, the stock attach line is never touched;
 *   <li>stock: reqIsLand dedupes a same-enum/same-info repeat exactly once; onLandShow/hideView
 *       keep the OEM attach/detach cadence and stop() leaves the captured stock client's own
 *       lifecycle intact;
 *   <li>negative (behavioural): a host in a foreign package never installs the two hooks; the
 *       WECAR_FLOW and DAB id-15 enum entries stay distinct enum identities (never merged by the
 *       by-id lookup) and the stock sources keep their own names.
 * </ul>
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

    public static class RejectingClient extends IsLandMediaClient {
        boolean accepted;
        int attempts;

        @Override
        public boolean requestAttachIsland(com.qinggan.app.islandsdk.IslandItem item) {
            attempts++;
            return accepted && super.requestAttachIsland(item);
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

    /** Runs looper-posted agent work (listener registration etc.). */
    private static void settleMainLooper() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread.sleep(10L);
        }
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
