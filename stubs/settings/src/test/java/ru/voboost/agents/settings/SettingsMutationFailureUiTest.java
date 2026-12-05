package ru.voboost.agents.settings;

import static org.junit.Assert.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentProfileState;
import ru.voboost.ui.Panel;
import ru.voboost.ui.qinggan.Composer;

/** Production bounded poller and OEM composition without runtime fault injection. */
@RunWith(RobolectricTestRunner.class)
public class SettingsMutationFailureUiTest {
    @Test public void failureRetryAndSupersededAckRenderInPlaceInEveryLocale() throws Exception {
        AtomicLong now = new AtomicLong(), request = new AtomicLong();
        ConcurrentHashMap<Long,String> acks = new ConcurrentHashMap<>();
        SettingsAgent settings = new SettingsAgent();
        java.util.Locale previous = java.util.Locale.getDefault();
        java.util.List<String> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        ru.voboost.ui.Registration errorListener = ru.voboost.ui.Events.get().on("ui-qinggan", "toast", errors::add);
        SettingsMutations.clearForTest();
        SettingsMutations.installSeams(now::get, acks::get);
        AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
            public void emit(long id, String source, String type, String payload) { request.set(id); }
            public String takeMutationAck(long id) { return null; }
        });
        try {
            for (String locale : new String[] {"en", "ru", "zh"}) {
                java.util.Locale.setDefault(new java.util.Locale(locale));
                String observed = ru.voboost.ui.SystemLanguage.current();
                errors.clear();
                now.set(0); SettingsMutations.clearForTest();
                AgentProfileState.publish(SettingsPanelGeometryTest.profile(locale));
                settings.start(AgentContext.create("settings", new org.json.JSONObject()));
                Panel normal = panel(locale);
                assertNull(normal.sections().get(0).description());
                View root = Composer.compose(RuntimeEnvironment.getApplication(), locale, "settings", normal);
                View radio = findRadio(root);
                assertTrue(SettingsMutations.submit("radio", "voboost-startup:interface"));
                now.set(10001);
                awaitFailure(errors, 1);
                assertTrue(refresh(root, locale, panel(locale)));
                assertSame(radio, findRadio(root));
                assertEquals(SettingsMutationFailure.message(observed, "radio/voboost-startup:none", SettingsMutationFailure.Reason.CONFIRMATION_TIMEOUT), errors.get(errors.size() - 1));
                assertEquals("interface", ((ru.voboost.ui.RadioSpec) panel(locale).sections().get(0).fields().get(0)).selected());
                assertTrue(SettingsMutations.submit("radio", "voboost-startup:hidden"));
                long stale = request.get();
                assertTrue(SettingsMutations.submit("radio", "voboost-startup:none"));
                assertNull(panel(locale).sections().get(0).description());
                assertTrue(refresh(root, locale, panel(locale)));
                assertSame(radio, findRadio(root));
                assertFalse(contains(root, SettingsMutationFailure.message(locale, "radio/voboost-startup:none", SettingsMutationFailure.Reason.CONFIRMATION_TIMEOUT)));
                acks.put(stale, "not-json");
                Thread.sleep(600);
                assertNull(panel(locale).sections().get(0).description());
                assertTrue(SettingsMutations.inFlight("radio", "voboost-startup:none"));
                acks.put(request.get(), "not-json");
                awaitFailure(errors, 2);
                assertTrue(refresh(root, locale, panel(locale)));
                assertEquals(SettingsMutationFailure.message(observed, "radio/voboost-startup:none", SettingsMutationFailure.Reason.SNAPSHOT_REJECTED), errors.get(errors.size() - 1));
                assertSame(radio, findRadio(root));
                settings.stop();
            }
        } finally {
            errorListener.close(); java.util.Locale.setDefault(previous);
            settings.stop();
            AgentProfileState.clear();
            SettingsMutations.clearForTest();
            SettingsMutations.installSeams(() -> System.nanoTime() / 1_000_000L, AgentEvents::pollMutationAck);
            AgentEvents.installNativeBridge(null);
        }
    }
    @Test
    public void immediateEmitFailureAndQueueLimitShowActualCopyWithoutTreatingDedupeAsError() throws Exception {
        AtomicLong now = new AtomicLong(), request = new AtomicLong();
        java.util.concurrent.atomic.AtomicBoolean failEmit = new java.util.concurrent.atomic.AtomicBoolean();
        ConcurrentHashMap<Long, String> acks = new ConcurrentHashMap<>();
        SettingsAgent settings = new SettingsAgent();
        java.util.Locale previous = java.util.Locale.getDefault();
        java.util.List<String> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        ru.voboost.ui.Registration errorListener = ru.voboost.ui.Events.get().on("ui-qinggan", "toast", errors::add);
        SettingsMutations.clearForTest();
        SettingsMutations.installSeams(now::get, acks::get);
        AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
            public void emit(long id, String source, String type, String payload) {
                if ("desired-read".equals(type) || failEmit.get()) {
                    throw new IllegalStateException("pipe-unavailable");
                }
                request.set(id);
            }
            public String takeMutationAck(long id) { return null; }
        });
        try {
            for (String locale : new String[] {"en", "ru", "zh"}) {
                java.util.Locale.setDefault(new java.util.Locale(locale));
                String observed = ru.voboost.ui.SystemLanguage.current();
                errors.clear();
                SettingsMutations.clearForTest();
                AgentProfileState.publish(SettingsPanelGeometryTest.profile(locale));
                settings.start(AgentContext.create("settings", new org.json.JSONObject()));
                View root = Composer.compose(RuntimeEnvironment.getApplication(), locale, "settings", panel(locale));
                View radio = findRadio(root);
                assertTrue(SettingsMutations.submit("radio", "voboost-startup:interface"));
                long old = request.get();
                assertFalse(SettingsMutations.submit("radio", "voboost-startup:interface"));
                assertNull(panel(locale).sections().get(0).description());
                failEmit.set(true);
                assertFalse(SettingsMutations.submit("radio", "voboost-startup:none"));
                assertFalse(SettingsMutations.inFlight("radio", "voboost-startup:interface"));
                assertTrue(refresh(root, locale, panel(locale)));
                assertEquals(SettingsMutationFailure.message(observed, "radio/voboost-startup:none", SettingsMutationFailure.Reason.TRANSPORT_UNAVAILABLE), errors.get(errors.size() - 1));
                acks.put(old, "not-json");
                Thread.sleep(600);
                assertEquals("Older completion cannot clear the latest failure receipt", 1, errors.size());
                failEmit.set(false);
                assertTrue(SettingsMutations.submit("radio", "voboost-startup:none"));
                assertNull(panel(locale).sections().get(0).description());
                assertTrue(refresh(root, locale, panel(locale)));
                assertSame(radio, findRadio(root));
                assertFalse(contains(root, SettingsMutationFailure.message(locale, "radio/voboost-startup:none", SettingsMutationFailure.Reason.CONFIRMATION_TIMEOUT)));
                SettingsMutations.clearForTest();
                for (int index = 0; index < 64; index++) {
                    assertTrue("queued checkbox " + index, SettingsMutations.submit("checkbox", "row-" + index + ":true"));
                }
                assertFalse(SettingsMutations.submit("radio", "voboost-startup:interface"));
                assertTrue(refresh(root, locale, panel(locale)));
                assertEquals(SettingsMutationFailure.message(observed, "radio/voboost-startup:interface", SettingsMutationFailure.Reason.BUSY), errors.get(errors.size() - 1));
                assertSame(radio, findRadio(root));
                settings.stop();
            }
        } finally {
            errorListener.close(); java.util.Locale.setDefault(previous);
            settings.stop(); AgentProfileState.clear(); SettingsMutations.clearForTest();
            SettingsMutations.installSeams(() -> System.nanoTime() / 1_000_000L, AgentEvents::pollMutationAck);
            AgentEvents.installNativeBridge(null);
        }
    }

    private static Panel panel(String locale) throws Exception {
        for (ru.voboost.ui.Mount mount : ru.voboost.ui.State.get().latest()) {
            if ("settings".equals(mount.owner()) && "voboost".equals(mount.tab())) return mount.panel();
        }
        throw new AssertionError("Settings publisher must own the real panel");
    }
    private static void awaitFailure(java.util.List<String> errors, int count) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (errors.size() == count) return;
            Thread.sleep(10);
        }
        fail("Current mutation failure must emit the actual production toast copy");
    }
    private static boolean refresh(View root, String locale, Panel panel) throws Exception {
        Method method = Composer.class.getDeclaredMethod("refresh", View.class, String.class, String.class, Panel.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(null, root, locale, "settings", panel);
    }
    private static View findRadio(View view) {
        if (view instanceof com.pateo.material.widgets.QGRadioGroup) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findRadio(group.getChildAt(i)); if (found != null) return found;
            }
        }
        return null;
    }
    private static boolean contains(View view, String text) {
        if (view instanceof TextView && text.equals(((TextView) view).getText().toString())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (contains(group.getChildAt(i), text)) return true;
        }
        return false;
    }
}
