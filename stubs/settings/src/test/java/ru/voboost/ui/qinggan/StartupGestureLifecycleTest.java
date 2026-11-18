package ru.voboost.ui.qinggan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.reflect.Reflect;

import com.qinggan.app.setting.R;
import com.qinggan.app.setting.module.system.SystemFragment;

/** Drive the production lifecycle callbacks around the fixture's stock methods. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 30})
public final class StartupGestureLifecycleTest {
    private final Map<String, Object> callbacks = new HashMap<>();
    private final AtomicInteger emissions = new AtomicInteger();
    private HookSystemStartupGesture gesture;
    private Field authority;
    private Object previous;

    @Before
    public void setUp() throws Exception {
        authority = Reflect.class.getDeclaredField("hostAuthority");
        authority.setAccessible(true);
        previous = authority.get(null);
        authority.set(null, RuntimeEnvironment.getApplication().getClassLoader());
        AgentContext context = AgentFixtureContexts.createWithHooks("ui-qinggan", new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(), RuntimeEnvironment.getApplication().getClassLoader(),
                "com.qinggan.app.setting", new AgentFixtureContexts.Hooks() {
                    @Override
                    public Method hook(Member member, Object callback, Method invocation) {
                        callbacks.put(member.getName(), callback);
                        return (Method) member;
                    }
                    @Override
                    public boolean unhook(Member member) { return callbacks.remove(member.getName()) != null; }
                });
        gesture = HookSystemStartupGesture.open(context);
        AgentEvents.installNativeBridge(new AgentEvents.NativeBridge() {
            @Override
            public void emit(long id, String source, String type, String payload) {
                assertEquals("ui-qinggan", source);
                assertEquals("radio", type);
                assertEquals("voboost-startup:interface", payload);
                emissions.incrementAndGet();
            }
            @Override
            public String takeMutationAck(long id) { return null; }
        });
    }

    @After
    public void tearDown() throws Exception {
        gesture.close();
        AgentEvents.installNativeBridge(null);
        authority.set(null, previous);
    }

    @Test
    public void fiveTapsEmitOnceAndCloseRevokesTheRowAndBothHooks() throws Throwable {
        assertTrue(gesture.start());
        FixtureFragment fragment = new FixtureFragment();
        invoke("onCreateView", fragment, LayoutInflater.from(RuntimeEnvironment.getApplication()),
                new FrameLayout(RuntimeEnvironment.getApplication()), null);
        for (int i = 0; i < 10; i++) fragment.row.performClick();
        assertEquals(1, emissions.get());
        gesture.close();
        assertEquals(0, callbacks.size());
        assertFalse(fragment.row.hasOnClickListeners());
        assertFalse(fragment.row.isClickable());
        fragment.row.performClick();
        assertEquals(1, emissions.get());
    }

    @Test
    public void resumingACachedSystemViewAttachesTheGestureWithoutRecreation() throws Throwable {
        FixtureFragment fragment = new FixtureFragment();
        fragment.onCreateView(LayoutInflater.from(RuntimeEnvironment.getApplication()),
                new FrameLayout(RuntimeEnvironment.getApplication()), null);
        assertTrue(gesture.start());
        invoke("onResume", fragment);
        for (int i = 0; i < 5; i++) fragment.row.performClick();
        assertEquals(1, emissions.get());
    }

    @Test
    public void aStockRowListenerIsNeverReplacedOrRemoved() throws Throwable {
        FixtureFragment fragment = new FixtureFragment();
        fragment.onCreateView(LayoutInflater.from(RuntimeEnvironment.getApplication()),
                new FrameLayout(RuntimeEnvironment.getApplication()), null);
        final AtomicInteger stock = new AtomicInteger();
        fragment.row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View ignored) { stock.incrementAndGet(); }
        });
        assertTrue(gesture.start());
        invoke("onResume", fragment);
        gesture.close();
        fragment.row.performClick();
        assertEquals(1, stock.get());
        assertEquals(0, emissions.get());
    }

    private void invoke(String name, Object receiver, Object... arguments) throws Throwable {
        Object[] raw = new Object[arguments.length + 1];
        raw[0] = receiver;
        System.arraycopy(arguments, 0, raw, 1, arguments.length);
        ((ru.voboost.agents.HookCallback) callbacks.get(name)).invoke(raw);
    }

    public static final class FixtureFragment extends SystemFragment {
        View root;
        View row;
        @Override
        public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
            FrameLayout container = new FrameLayout(parent.getContext());
            row = new View(parent.getContext());
            row.setId(R.id.kv_tbox_mpu_res_version);
            container.addView(row);
            root = container;
            return root;
        }
        @Override
        public View getView() { return root; }
    }
}
