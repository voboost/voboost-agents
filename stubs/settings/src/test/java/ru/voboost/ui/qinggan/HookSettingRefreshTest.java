package ru.voboost.ui.qinggan;

import static org.junit.Assert.*;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.qinggan.app.setting.activity.MainActivity;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.LooperMode;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.settings.SettingsAgent;
import ru.voboost.agents.settings.SettingsPanelGeometryTest;
import ru.voboost.ui.Events;

/** Live SettingsAgent publications coalesce into one in-place page update on the main queue. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HookSettingRefreshTest {
    @Test
    public void confirmedLanguageAndSameRevisionTerminalRenderLatestOnceAndCloseFencesTheQueue()
            throws Exception {
        java.util.Locale previousLocale = java.util.Locale.getDefault();
        java.util.Locale.setDefault(java.util.Locale.ENGLISH);
        AgentProfileState.clear();
        Field authority = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        Object previousAuthority = authority.get(null);
        authority.set(null, RuntimeEnvironment.getApplication().getClassLoader());
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        AgentContext context = AgentFixtureContexts.createWithHooks("ui-qinggan", new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(), RuntimeEnvironment.getApplication().getClassLoader(),
                "com.qinggan.app.setting", new AgentFixtureContexts.Hooks() {
                    @Override public Method hook(Member target, Object callback, Method invocation) {
                        return (Method) target;
                    }
                    @Override public boolean unhook(Member target) { return true; }
                });
        HookSetting hook = HookSetting.open(context);
        SettingsAgent settings = new SettingsAgent();
        try {
            assertTrue(hook.start());
            field("activity").set(hook, activity);
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("en"));
            settings.start(context);
            FrameLayout container = new FrameLayout(activity);
            container.setId(View.generateViewId());
            activity.setContentView(container);
            PanelFragment fragment = new PanelFragment("settings", "voboost");
            activity.getSupportFragmentManager().beginTransaction().add(container.getId(), fragment, "voboost")
                    .commitNow();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ScrollView page = (ScrollView) fragment.currentPage();
            assertNotNull(page);
            View content = page.getChildAt(0);
            View languageGroup = findRadio(content);
            ru.voboost.agents.AgentProfile sameProjection = AgentProfileState.latest();
            java.util.concurrent.CountDownLatch published = new java.util.concurrent.CountDownLatch(1);
            Thread publisher = new Thread(() -> {
                AgentProfileState.publish(sameProjection);
                published.countDown();
            });
            try {
                synchronized (hook) {
                    publisher.start();
                    assertTrue("State publication must not need the rendering host monitor",
                            published.await(2, java.util.concurrent.TimeUnit.SECONDS));
                }
            } finally { publisher.join(2000); }
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            final AtomicInteger replacements = new AtomicInteger();
            page.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override public void onChildViewAdded(View parent, View child) { replacements.incrementAndGet(); }
                @Override public void onChildViewRemoved(View parent, View child) {}
            });
            // No ACK/profile delivery yet: config-only notification cannot invent a new language.
            settings.onConfigChanged(context.config());
            assertEquals("interface", AgentProfileState.latest().startup());
            assertEquals(0, replacements.get());
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("ru"));
            settings.onConfigChanged(context.config());
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("zh"));
            assertTrue("profile ACK cannot select a system language", contains(page, "Startup"));
            java.util.Locale.setDefault(java.util.Locale.SIMPLIFIED_CHINESE);
            Events.get().emit("ui-qinggan", "locale-changed", "zh");
            hook.onSystemLanguageChanged();
            Events.get().emit("settings", "uninstall-result", "unavailable");
            assertEquals(0, replacements.get());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, replacements.get());
            assertSame(content, page.getChildAt(0));
            assertSame(languageGroup, findRadio(content));
            assertTrue(contains(page, "启动方式"));
            assertTrue(contains(page, "界面"));
            assertTrue(contains(page, "车辆"));
            assertTrue(contains(page, ru.voboost.ui.UninstallCopy.description("zh")));
            assertFalse(contains(page, ru.voboost.ui.UninstallCopy.retryableError("zh")));
            Events.get().emit("settings", "uninstall-result", "accepted");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, replacements.get());
            assertTrue(contains(page, ru.voboost.ui.UninstallCopy.description("zh")));
            assertFalse(contains(page, ru.voboost.ui.UninstallCopy.started("zh")));
            AgentProfileState.publish(SettingsPanelGeometryTest.profile("en"));
            hook.close();
            settings.stop();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, replacements.get());
        } finally {
            hook.close();
            settings.stop();
            AgentProfileState.clear();
            authority.set(null, previousAuthority);
            java.util.Locale.setDefault(previousLocale);
            activity.finish();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test
    public void actualRadioClickCommitsCorrelatedAckAndRetranslatesExistingAnimatedControls()
            throws Exception {
        languageScenario(false);
    }

    @Test
    public void newerLanguageClickSurvivesAnEarlierAcknowledgementTerminalRepaint() throws Exception {
        languageScenario(true);
    }

    private void languageScenario(boolean rapid) throws Exception {
        clearMutations();
        registryClear();
        AgentProfileState.clear();
        Method register = ru.voboost.agents.AgentRegistry.class.getDeclaredMethod("register",
                String.class, String.class, ru.voboost.agents.AgentRegistry.AgentFactory.class);
        register.setAccessible(true);
        register.invoke(null, "settings", "com.qinggan.app.setting",
                (ru.voboost.agents.AgentRegistry.AgentFactory) SettingsAgent::new);
        ru.voboost.agents.AgentRuntimeController controller = new ru.voboost.agents.AgentRuntimeController(
                "com.qinggan.app.setting", id -> new SettingsAgent(), document -> {}, "generation", "catalog");
        Object oldController = entryField("controller"), oldGeneration = entryField("generationId"),
                oldCatalog = entryField("catalogSha256");
        setEntryField("controller", controller);
        setEntryField("generationId", "generation");
        setEntryField("catalogSha256", "catalog");
        Field authority = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        Object previousAuthority = authority.get(null);
        authority.set(null, RuntimeEnvironment.getApplication().getClassLoader());
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        AgentContext context = AgentFixtureContexts.createWithHooks("ui-qinggan", new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(), RuntimeEnvironment.getApplication().getClassLoader(),
                "com.qinggan.app.setting", new AgentFixtureContexts.Hooks() {
                    @Override public Method hook(Member target, Object callback, Method invocation) { return (Method) target; }
                    @Override public boolean unhook(Member target) { return true; }
                });
        HookSetting hook = HookSetting.open(context);
        java.util.List<String> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        ru.voboost.ui.Registration errorListener = Events.get().on("ui-qinggan", "toast", errors::add);
        java.util.List<String> emitted = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicLong request = new java.util.concurrent.atomic.AtomicLong(-1);
        java.util.concurrent.atomic.AtomicReference<String> ack = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean failPipe = new java.util.concurrent.atomic.AtomicBoolean();
        ru.voboost.agents.AgentEvents.installNativeBridge(new ru.voboost.agents.AgentEvents.NativeBridge() {
            public void emit(long id, String source, String type, String payload) {
                if (failPipe.get()) throw new IllegalStateException("pipe-unavailable");
                assertEquals("settings", source);
                if ("desired-read".equals(type))
                    throw new IllegalStateException("owner-read-lane-unavailable-in-mutation-fixture");
                assertEquals("radio", type);
                request.set(id);
                emitted.add(payload);
            }
            public String takeMutationAck(long id) { return null; }
            public String takeSaved(long id) { return id == request.get() ? ack.get() : null; }
        });
        java.util.concurrent.CountDownLatch oldTerminalEntered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseOldTerminal = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean holdOnce = new java.util.concurrent.atomic.AtomicBoolean(true);
        AutoCloseable terminalHold = rapid ? mutationTerminalListener(() -> {
            if (!holdOnce.compareAndSet(true, false)) return;
            oldTerminalEntered.countDown();
            try {
                if (!releaseOldTerminal.await(3, java.util.concurrent.TimeUnit.SECONDS))
                    throw new IllegalStateException("old terminal was not released");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }) : null;
        try {
            assertTrue(hook.start());
            field("activity").set(hook, activity);
            assertTrue(ru.voboost.agents.AgentEntry.applyDesiredSnapshot(desired("en", "interface", 1)));
            FrameLayout container = new FrameLayout(activity);
            container.setId(View.generateViewId());
            activity.setContentView(container);
            PanelFragment fragment = new PanelFragment("settings", "voboost");
            activity.getSupportFragmentManager().beginTransaction().add(container.getId(), fragment, "voboost").commitNow();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ScrollView page = (ScrollView) fragment.currentPage();
            View content = page.getChildAt(0);
            page.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
            page.layout(0, 0, 1920, 720);
            com.pateo.material.widgets.QGRadioGroup language = (com.pateo.material.widgets.QGRadioGroup) findRadio(content);
            java.util.List<View> originalControls = controls(content);
            assertEquals(ru.voboost.agents.GeneratedAgentCatalog.CHECKBOXES.length + 2, originalControls.size());
            android.widget.RadioButton chinese = (android.widget.RadioButton) language.getChildAt(2);
            if (rapid) {
                java.util.concurrent.CountDownLatch terminalPublished = new java.util.concurrent.CountDownLatch(1);
                try (AutoCloseable terminalTail = mutationTerminalListener(terminalPublished::countDown)) {
                    chinese.performClick();
                    publishSavedAndDesired(ack, request.get(), desired("zh", "none", 2));
                    assertTrue("hold the earlier real ACK terminal before its Settings publisher",
                            oldTerminalEntered.await(3, java.util.concurrent.TimeUnit.SECONDS));
                    assertEquals("none", AgentProfileState.latest().startup());
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    finishAnimation(language);
                    assertPanelCopy(page, "en");
                    ack.set(null);
                    ((android.widget.RadioButton) language.getChildAt(0)).performClick();
                    android.animation.ValueAnimator latest = (android.animation.ValueAnimator) radioField(language, "valueAnimator");
                    java.util.concurrent.atomic.AtomicBoolean canceled = new java.util.concurrent.atomic.AtomicBoolean();
                    latest.addListener(new android.animation.AnimatorListenerAdapter() {
                        @Override public void onAnimationCancel(android.animation.Animator value) { canceled.set(true); }
                    });
                    releaseOldTerminal.countDown();
                    assertTrue("earlier terminal reaches the real Settings publisher",
                            terminalPublished.await(3, java.util.concurrent.TimeUnit.SECONDS));
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    assertEquals("earlier ACK terminal cannot undo the newer pending choice", 1, language.getCheckedRadioButtonId());
                    assertSame(latest, radioField(language, "valueAnimator"));
                    assertFalse("earlier terminal cannot cancel the newer native transition", canceled.get());
                    assertEquals("pending input does not change the confirmed language", "none", AgentProfileState.latest().startup());
                    assertSame(content, page.getChildAt(0));
                    assertEquals(originalControls, controls(content));
                    assertEquals(java.util.Arrays.asList("voboost-startup:none", "voboost-startup:interface"), emitted);
                    publishSavedAndDesired(ack, request.get(), desired("ru", "interface", 3));
                    awaitConfirmed("ru", 3);
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    finishAnimation(language);
                    assertPanelCopy(page, "en");
                    assertEquals(1, language.getCheckedRadioButtonId());
                    assertEquals(2, emitted.size());
                }
                return;
            }
            float prior = (Float) radioField(language, "startDistance");
            chinese.performClick();
            assertEquals(java.util.Arrays.asList("voboost-startup:none"), emitted);
            assertEquals("interface", AgentProfileState.latest().startup());
            android.animation.ValueAnimator animator = (android.animation.ValueAnimator) radioField(language, "valueAnimator");
            assertEquals(prior, (Float) radioField(language, "startDistance"), 0.01f);
            assertEquals(400L, animator.getDuration());
            assertTrue("animator before ACK", animator.isRunning());
            java.util.concurrent.atomic.AtomicBoolean canceled = new java.util.concurrent.atomic.AtomicBoolean();
            animator.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationCancel(android.animation.Animator value) { canceled.set(true); }
            });
            animator.setCurrentPlayTime(100);
            assertNotEquals(prior, (Float) radioField(language, "startDistance"), 0.01f);
            publishSavedAndDesired(ack, request.get(), desired("zh", "none", 2));
            awaitConfirmed("zh", 2);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertSame(content, page.getChildAt(0));
            assertSame(language, findRadio(content));
            assertSame(animator, radioField(language, "valueAnimator"));
            assertFalse("ACK refresh must not cancel the OEM transition", canceled.get());
            assertTrue(contains(page, "Startup"));
            assertTrue(contains(page, ru.voboost.ui.UninstallCopy.group("en")));
            animator.end();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("Do not start", chinese.getText().toString());
            assertEquals(3, language.getCheckedRadioButtonId());
            assertEquals(1, emitted.size());
            assertEquals("none", AgentProfileState.latest().startup());
            assertEquals(2, AgentProfileState.latest().desiredRevision());
            assertNull(QingganExecutor.mountFor("settings", "voboost").panel().sections().get(0).description());
            ack.set(null);
            chinese.performClick();
            assertEquals("Retapping the confirmed selection emits nothing", 1, emitted.size());
            ru.voboost.ui.Panel savedPanel = QingganExecutor.mountFor("settings", "voboost").panel();
            java.util.concurrent.CountDownLatch terminal = new java.util.concurrent.CountDownLatch(1);
            AutoCloseable repaint = mutationTerminalListener(terminal::countDown);
            try {
                ((android.widget.RadioButton) language.getChildAt(1)).performClick();
                assertEquals(java.util.Arrays.asList("voboost-startup:none", "voboost-startup:hidden"), emitted);
                ack.set(saved(request.get(), 1, "hidden")); // An older Saved cannot replace the newer owner receipt.
                assertTrue("stale ACK must deliver its same-revision terminal repaint",
                        terminal.await(3, java.util.concurrent.TimeUnit.SECONDS));
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertSame(content, page.getChildAt(0));
                assertSame(language, findRadio(content));
                assertEquals("none", AgentProfileState.latest().startup());
                assertEquals(2, AgentProfileState.latest().desiredRevision());
                assertEquals(3, language.getCheckedRadioButtonId());
                assertTrue(chinese.isChecked());
                assertEquals(2, emitted.size());
                assertEquals("An older Saved is rejected with one transient notification", 1, errors.size());
                ack.set(null);
                failPipe.set(true);
                ((android.widget.RadioButton) language.getChildAt(1)).performClick();
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals("Startup mode: save setting — the request could not be sent to the service. Try again.", errors.get(errors.size() - 1));
                failPipe.set(false);
                ((android.widget.RadioButton) language.getChildAt(1)).performClick();
                assertNull(QingganExecutor.mountFor("settings", "voboost").panel().sections().get(0).description());
                publishSavedAndDesired(ack, request.get(), desired("en", "hidden", 3));
                awaitConfirmed("en", 3);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertSame(content, page.getChildAt(0));
                assertSame(language, findRadio(content));
                assertFalse(contains(page, "Startup mode: save setting — the request could not be sent to the service. Try again."));
                assertNull(QingganExecutor.mountFor("settings", "voboost").panel().sections().get(0).description());
                finishAnimation(language);
                assertPanelCopy(page, "en");
                int revision = 3;
                for (String locale : new String[] {"ru", "zh", "en"}) {
                    ack.set(null);
                    int selected = "ru".equals(locale) ? 0 : "en".equals(locale) ? 1 : 2;
                    int before = emitted.size();
                    ((android.widget.RadioButton) language.getChildAt(selected)).performClick();
                    assertEquals(before + 1, emitted.size());
                    assertEquals("voboost-startup:" + startupMode(locale), emitted.get(before));
                    android.animation.ValueAnimator transition = (android.animation.ValueAnimator) radioField(language, "valueAnimator");
                    assertTrue("each language click retains the OEM transition", transition.isRunning());
                    java.util.concurrent.atomic.AtomicBoolean interrupted = new java.util.concurrent.atomic.AtomicBoolean();
                    transition.addListener(new android.animation.AnimatorListenerAdapter() {
                        @Override public void onAnimationCancel(android.animation.Animator value) { interrupted.set(true); }
                    });
                    publishSavedAndDesired(ack, request.get(), desired(locale, startupMode(locale), ++revision));
                    awaitConfirmed(locale, revision);
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    assertSame(content, page.getChildAt(0));
                    assertEquals(originalControls, controls(content));
                    assertSame(transition, radioField(language, "valueAnimator"));
                    assertFalse("full-panel translation must preserve the OEM transition", interrupted.get());
                    finishAnimation(language);
                    assertPanelCopy(page, "en");
                    assertEquals(selected + 1, language.getCheckedRadioButtonId());
                    assertEquals(before + 1, emitted.size());
                }
            } finally { repaint.close(); }
        } finally {
            releaseOldTerminal.countDown();
            errorListener.close();
            if (terminalHold != null) terminalHold.close();
            clearMutations();
            hook.close();
            controller.close();
            ru.voboost.agents.AgentEvents.installNativeBridge(null);
            setEntryField("controller", oldController);
            setEntryField("generationId", oldGeneration);
            setEntryField("catalogSha256", oldCatalog);
            registryClear();
            AgentProfileState.clear();
            authority.set(null, previousAuthority);
            activity.finish();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static void clearMutations() throws Exception {
        Method clear = Class.forName("ru.voboost.agents.settings.SettingsMutations").getDeclaredMethod("clearForTest");
        clear.setAccessible(true);
        clear.invoke(null);
    }

    private static AutoCloseable mutationTerminalListener(Runnable callback) throws Exception {
        Class<?> mutations = Class.forName("ru.voboost.agents.settings.SettingsMutations");
        Class<?> listener = Class.forName("ru.voboost.agents.settings.SettingsMutations$Listener");
        Object instance = java.lang.reflect.Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener},
                (proxy, method, arguments) -> {
                    if ("onMutationTerminal".equals(method.getName())) { callback.run(); return null; }
                    if ("onMutationPending".equals(method.getName())) return null;
                    if ("equals".equals(method.getName())) return proxy == arguments[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "Settings terminal test observer";
                    throw new IllegalStateException(method.getName());
                });
        Method add = mutations.getDeclaredMethod("addTerminalListener", listener);
        Method remove = mutations.getDeclaredMethod("removeTerminalListener", listener);
        add.setAccessible(true);
        remove.setAccessible(true);
        add.invoke(null, instance);
        return () -> remove.invoke(null, instance);
    }

    private static String startupMode(String language) {
        return "zh".equals(language) ? "none" : "ru".equals(language) ? "interface" : "hidden";
    }

    private static String saved(long request, long revision, String startup) throws Exception {
        return new JSONObject().put("requestId", request).put("userRevision", revision)
                .put("disposition", "saved").put("field", new JSONObject().put("kind", "startup"))
                .put("value", startup).toString();
    }

    private static void publishSavedAndDesired(java.util.concurrent.atomic.AtomicReference<String> receipt,
            long request, String document) throws Exception {
        JSONObject desired = new JSONObject(document);
        assertTrue(ru.voboost.agents.AgentEntry.applyDesiredSnapshot(document));
        receipt.set(saved(request, desired.getLong("documentGeneration"),
                desired.getJSONObject("profile").getString("startup")));
    }

    private static void awaitConfirmed(String language, long revision) throws Exception {
        Field worker = Class.forName("ru.voboost.agents.settings.SettingsMutations")
                .getDeclaredField("WORKER_SCHEDULED");
        worker.setAccessible(true);
        java.util.concurrent.atomic.AtomicBoolean scheduled = (java.util.concurrent.atomic.AtomicBoolean) worker.get(null);
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            ru.voboost.agents.AgentProfile profile = AgentProfileState.latest();
            // Profile publication precedes the same-request terminal repaint.
            // Sequential clicks begin only after that real worker has finished both phases.
            if (profile != null && revision == profile.desiredRevision()
                    && startupMode(language).equals(profile.startup()) && !scheduled.get()) return;
            Thread.sleep(10);
        }
        fail("correlated production ACK did not commit the expected projection");
    }

    private static String desired(String language, String startup, int revision) throws Exception {
        String raw = "{\"schemaVersion\":1,\"generationId\":\"generation\",\"catalogSha256\":\"catalog\","
                + "\"documentGeneration\":" + revision + ",\"uninstallCleanup\":false,"
                + "\"runtimeFacts\":{\"chip\":{\"value\":\"8155\"},\"vehicle\":{\"value\":\"free\"},"
                + "\"android\":{\"value\":9},\"powertrain\":{\"value\":\"hybrid\"},\"market\":{\"value\":\"china\"}},"
                + "\"agents\":[{\"id\":\"settings\",\"enabled\":true,\"config\":{}}],"
                + "\"profile\":{\"startup\":\"" + startup + "\",\"entries\":[]}}";
        JSONObject profile = new JSONObject(SettingsPanelGeometryTest.profile(language).snapshotIdentity())
                .getJSONObject("profile").put("startup", startup);
        return new JSONObject(raw).put("profile", profile).toString();
    }

    private static void finishAnimation(com.pateo.material.widgets.QGRadioGroup group) throws Exception {
        android.animation.ValueAnimator animator = (android.animation.ValueAnimator) radioField(group, "valueAnimator");
        if (animator != null && animator.isRunning()) animator.end();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static java.util.List<View> controls(View view) {
        java.util.List<View> result = new java.util.ArrayList<>();
        if (view instanceof com.pateo.material.widgets.QGRadioGroup
                || view instanceof com.qinggan.app.setting.widget.rc4.ItemSwitcherView
                || (view instanceof android.widget.Button
                    && !(view instanceof android.widget.CompoundButton))) result.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view;
            for (int index = 0; index < parent.getChildCount(); index++) result.addAll(controls(parent.getChildAt(index)));
        }
        return result;
    }

    private static void assertPanelCopy(View page, String locale) {
        ru.voboost.ui.Panel panel = QingganExecutor.mountFor("settings", "voboost").panel();
        assertEquals(5, panel.sections().size());
        for (ru.voboost.ui.SectionSpec section : panel.sections()) {
            assertTrue(section.key(), contains(page, section.title().resolve(locale)));
            for (ru.voboost.ui.Field field : section.fields()) {
                if (field instanceof ru.voboost.ui.RadioSpec) {
                    ru.voboost.ui.RadioSpec radio = (ru.voboost.ui.RadioSpec) field;
                    assertTrue(radio.key(), contains(page, radio.title().resolve(locale)));
                    for (String option : radio.options()) assertTrue(option, contains(page, radio.label(option).resolve(locale)));
                    if (radio.description() != null) assertTrue(radio.key(), contains(page, radio.description().resolve(locale)));
                } else if (field instanceof ru.voboost.ui.CheckboxSpec) {
                    ru.voboost.ui.CheckboxSpec box = (ru.voboost.ui.CheckboxSpec) field;
                    assertTrue(box.key(), contains(page, box.label().resolve(locale)));
                    if (box.description() != null) assertTrue(box.key(), contains(page, box.description().resolve(locale)));
                } else if (field instanceof ru.voboost.ui.ButtonSpec) {
                    ru.voboost.ui.ButtonSpec button = (ru.voboost.ui.ButtonSpec) field;
                    assertTrue(button.key(), contains(page, button.label().resolve(locale)));
                    if (button.description() != null) assertTrue(button.key(), contains(page, button.description().resolve(locale)));
                }
            }
        }
    }

    private static void registryClear() throws Exception {
        Method clear = ru.voboost.agents.AgentRegistry.class.getDeclaredMethod("clear");
        clear.setAccessible(true);
        clear.invoke(null);
    }

    private static Object entryField(String name) throws Exception {
        Field field = ru.voboost.agents.AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }
    private static void setEntryField(String name, Object value) throws Exception {
        Field field = ru.voboost.agents.AgentEntry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
    private static Object radioField(com.pateo.material.widgets.QGRadioGroup group, String name) throws Exception {
        Field field = com.pateo.material.widgets.QGRadioGroup.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(group);
    }

    @Test
    public void unavailableNativeSelectionUsesDelayedOwnedReassertAndCloseFencesIt() throws Throwable {
        Field authority = ru.voboost.reflect.Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        Object previous = authority.get(null);
        authority.set(null, RuntimeEnvironment.getApplication().getClassLoader());
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        final java.util.Map<String, ru.voboost.agents.HookCallback> callbacks = new java.util.HashMap<>();
        AgentContext context = AgentFixtureContexts.createWithHooks("ui-qinggan", new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(), RuntimeEnvironment.getApplication().getClassLoader(),
                "com.qinggan.app.setting", new AgentFixtureContexts.Hooks() {
                    @Override public Method hook(Member target, Object callback, Method invocation) {
                        callbacks.put(target.getName(), (ru.voboost.agents.HookCallback) callback);
                        return (Method) target;
                    }
                    @Override public boolean unhook(Member target) { return true; }
                });
        HookSetting hook = HookSetting.open(context);
        android.widget.RadioButton owned = new android.widget.RadioButton(activity);
        try {
            assertTrue(hook.start());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            field("activity").set(hook, activity);
            field("currentTab").set(hook, "voboost");
            field("lastClickTabIdField").set(hook, null);
            @SuppressWarnings("unchecked") java.util.Map<String,View> buttons =
                    (java.util.Map<String,View>) field("buttons").get(hook);
            owned.setId(View.generateViewId());
            dispatchFocusAfter(callbacks.get("onWindowFocusChanged"), activity);
            buttons.put("voboost", owned);
            assertFalse("delayed callback has not run", owned.isChecked());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
            assertTrue("owned tab is reasserted after unavailable native state", owned.isChecked());
            owned.setChecked(false);
            dispatchFocusAfter(callbacks.get("onWindowFocusChanged"), activity);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
            assertFalse("an unchecked native button cancels the owned selection", owned.isChecked());
            assertNull(field("currentTab").get(hook));
            field("currentTab").set(hook, "voboost");
            buttons.remove("voboost");
            dispatchFocusAfter(callbacks.get("onWindowFocusChanged"), activity);
            buttons.put("voboost", owned);
            hook.close();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(150));
            assertFalse("a queued reassert cannot survive close", owned.isChecked());
        } finally { hook.close(); authority.set(null, previous); activity.finish(); }
    }

    /** Exercise unavailable state after the OEM focus callback; reconcile has separate tests. */
    private static void dispatchFocusAfter(ru.voboost.agents.HookCallback callback, MainActivity activity)
            throws Throwable {
        Field handler = ru.voboost.agents.HookCallback.class.getDeclaredField("hook");
        handler.setAccessible(true);
        ru.voboost.agents.HookParam param = (ru.voboost.agents.HookParam)
                java.lang.reflect.Proxy.newProxyInstance(ru.voboost.agents.HookParam.class.getClassLoader(),
                        new Class<?>[] {ru.voboost.agents.HookParam.class}, (proxy, method, arguments) -> {
                            if ("thiz".equals(method.getName())) return activity;
                            if ("args".equals(method.getName())) return new Object[] {activity, true};
                            if ("arg".equals(method.getName())) return Boolean.TRUE;
                            if ("throwable".equals(method.getName()) || "result".equals(method.getName())) return null;
                            throw new AssertionError(method.getName());
                        });
        ((ru.voboost.agents.HookMethod) handler.get(callback)).dispatchAfter(param);
    }

    private static View findRadio(View view) {
        if (view instanceof com.pateo.material.widgets.QGRadioGroup) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                View found = findRadio(group.getChildAt(index));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Field field(String name) throws Exception {
        Field field = HookSetting.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private static boolean contains(View view, String text) {
        if (view instanceof TextView && text.equals(((TextView) view).getText().toString())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++)
                if (contains(group.getChildAt(index), text)) return true;
        }
        return false;
    }
}
