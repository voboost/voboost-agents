package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Vector;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import com.qinggan.app.qgime.EnglishInputProcessor;
import com.qinggan.app.qgime.ImeHookAdapter;
import com.qinggan.app.qgime.ImeResponseSoftKeyHookAdapter;
import com.qinggan.app.qgime.InputModeSwitcher;
import com.qinggan.app.qgime.QingganIME;
import com.qinggan.app.qgime.SkbContainer;
import com.qinggan.app.qgime.SkbContainerUpdateHookAdapter;
import com.qinggan.app.qgime.SkbPool;
import com.qinggan.app.qgime.SoftKey;
import com.qinggan.app.qgime.SoftKeyboard;
import com.qinggan.app.qgime.SoftKeyPoolHookAdapter;
import com.qinggan.app.qgime.SwitchModeForUserKeyHookAdapter;

import ru.voboost.agents.keyboard.KeyboardHostWait;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.AgentStartHandle;
import ru.voboost.agents.HookCallback;

/**
 * Remediation 2026-10-04 T2/R15: the CONNECTED host chain driven by the ONE
 * real OEM entry the user presses — {@code QingganIME.responseSoftKeyEvent}
 * with the template language key (code -2) — through the production
 * callbacks, exactly the role LSPlant plays on the device:
 *
 * <ol>
 *   <li>public startAsync on the complete variant → terminal ready;</li>
 *   <li>ONE entry: the fixture OEM {@code responseSoftKeyEvent} transfers the
 *       retained DEX user-def-key branch (compare mode → switch key → reset
 *       idle → update container iff mode changed); the production response
 *       hook is routed through the fixture bridge;</li>
 *   <li>the production response-after refresh runs {@code updateInputMode}
 *       (routed), whose production after-hook runs the REAL OEM
 *       {@code updateSkbLayout};</li>
 *   <li>the REAL OEM {@code SkbPool.getSoftKeyboard} slice entry dispatches
 *       the production pool hook, which builds the Russian keyboard through
 *       {@link KeyboardRuBuilder}, stores it in the REAL pool cache Vector
 *       with cacheId 999999 and returns it as the visible keyboard — no
 *       manual pool, switcher or container invocation from the test;</li>
 *   <li>typing the same keyCode commits the RU glyph through the REAL OEM
 *       processKey member into a REAL InputConnection (the visible-keyboard
 *       observable binds to actual input semantics);</li>
 *   <li>stop(): dispatch registrations cleared, hooks removed, and the RU
 *       object is GONE from the pool cache (resetCachedSkb ran through the
 *       production stop path).</li>
 * </ol>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuVisibleKeyboardChainTest {

    private static final int KEY_Q = 45; // KeyEvent.KEYCODE_Q

    /**
     * Fixture NativeBridge: records every install like the stage-064 double
     * and routes the FIVE production-dispatched members (processKey,
     * switchModeForUserKey, getSoftKeyboard, responseSoftKeyEvent,
     * updateInputMode) to the slice adapters exactly as the slice dispatch
     * expects. No private agent state is touched.
     */
    private static final class NativeBridgeHooks implements AgentFixtureContexts.Hooks {
        final Map<String, HookCallback> callbacks = new LinkedHashMap<>();

        @Override
        public Method hook(Member target, Object callback, Method callbackMethod) {
            try {
                HookCallback cb = (HookCallback) callback;
                cb.setBackup((Method) target);
                callbacks.put(target.getName(), cb);
                String member = target.getName();
                if ("processKey".equals(member)) {
                    ImeHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("switchModeForUserKey".equals(member)) {
                    SwitchModeForUserKeyHookAdapter.install(
                            target, cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("getSoftKeyboard".equals(member)) {
                    SoftKeyPoolHookAdapter.Registry.install(
                            cb, HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("responseSoftKeyEvent".equals(member)) {
                    ImeResponseSoftKeyHookAdapter.install(
                            target, cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
                if ("updateInputMode".equals(member)) {
                    SkbContainerUpdateHookAdapter.install(
                            target, cb,
                            HookCallback.class.getMethod("invoke", Object[].class));
                }
                return (Method) target;
            } catch (NoSuchMethodException missing) {
                throw new IllegalStateException("chain-callback-missing", missing);
            }
        }

        @Override
        public boolean unhook(Member target) {
            String member = target.getName();
            if ("processKey".equals(member)) {
                ImeHookAdapter.Registry.clear();
            }
            if ("switchModeForUserKey".equals(member)) {
                SwitchModeForUserKeyHookAdapter.clear();
            }
            if ("getSoftKeyboard".equals(member)) {
                SoftKeyPoolHookAdapter.Registry.clear();
            }
            if ("responseSoftKeyEvent".equals(member)) {
                ImeResponseSoftKeyHookAdapter.clear();
            }
            if ("updateInputMode".equals(member)) {
                SkbContainerUpdateHookAdapter.clear();
            }
            return true;
        }
    }

    private static final class LifecycleReadiness implements AgentReadinessCallback {
        final CountDownLatch terminal = new CountDownLatch(1);
        volatile int readyCalls;
        volatile int failedCalls;

        @Override
        public void ready(JSONObject d) {
            readyCalls++;
            terminal.countDown();
        }

        @Override
        public void failed(String why, JSONObject d) {
            failedCalls++;
            terminal.countDown();
        }
    }

    private android.view.View editor;
    private android.content.Context context;
    private EnglishInputProcessor processor;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        SkbPool.getInstance().resetCachedSkb();
        // The switcher singleton is JVM-static: restore the slice's declared
        // initial mode so the agent's own activation normalization performs
        // the real Chinese → English startup path, exactly like the previous
        // class-initializer state did for the single-class run.
        java.lang.reflect.Field modeField =
                InputModeSwitcher.class.getDeclaredField("mInputMode");
        modeField.setAccessible(true);
        modeField.setInt(InputModeSwitcher.getInstance(), InputModeSwitcher.MODE_SKB_CHINESE);
        editor = new android.view.View(context);
        editor.requestFocus();
        Robolectric.flushForegroundThreadScheduler();
        processor = new EnglishInputProcessor();
    }

    @After
    public void tearDown() throws Exception {
        ImeHookAdapter.Registry.clear();
        SwitchModeForUserKeyHookAdapter.clear();
        SoftKeyPoolHookAdapter.Registry.clear();
        ImeResponseSoftKeyHookAdapter.clear();
        SkbContainerUpdateHookAdapter.clear();
        SkbPool.getInstance().resetCachedSkb();
        java.lang.reflect.Field modeField =
                InputModeSwitcher.class.getDeclaredField("mInputMode");
        modeField.setAccessible(true);
        modeField.setInt(InputModeSwitcher.getInstance(), InputModeSwitcher.MODE_SKB_CHINESE);
        java.lang.reflect.Field iconField =
                InputModeSwitcher.class.getDeclaredField("mInputIcon");
        iconField.setAccessible(true);
        iconField.setInt(InputModeSwitcher.getInstance(), 0);
        Robolectric.flushForegroundThreadScheduler();
    }

    @SuppressWarnings("unchecked")
    private static Vector<Object> poolKeyboards(SkbPool pool) throws Exception {
        java.lang.reflect.Field field = SkbPool.class.getDeclaredField("mSoftKeyboards");
        field.setAccessible(true);
        return (Vector<Object>) field.get(pool);
    }

    private KeyboardRuAgent startedAgent(
            NativeBridgeHooks hooks, LifecycleReadiness readiness) throws Exception {
        KeyboardRuAgent agent = new KeyboardRuAgent();
        AgentContext ctx = AgentFixtureContexts.createWithHooks(
                "keyboard-ru",
                new JSONObject(),
                AgentRuntimeFacts.allUnknown(AgentRuntimeFacts.UnknownReason.PROBE_UNAVAILABLE),
                RuntimeEnvironment.getApplication(),
                KeyboardRuVisibleKeyboardChainTest.class.getClassLoader(),
                "com.qinggan.app.qgime",
                hooks);
        AgentStartHandle handle = agent.startAsync(ctx, 0L, readiness);
        assertNotNull(handle);
        assertTrue("public startAsync did not publish a terminal outcome",
                KeyboardHostWait.await(readiness.terminal, 20, TimeUnit.SECONDS));
        Robolectric.flushForegroundThreadScheduler();
        assertEquals("terminal ready outcome required",
                1, readiness.readyCalls);
        assertEquals(0, readiness.failedCalls);
        assertTrue("production getSoftKeyboard hook must be installed",
                SoftKeyPoolHookAdapter.Registry.installed());
        assertTrue("production responseSoftKeyEvent hook must be installed",
                ImeResponseSoftKeyHookAdapter.installed());
        assertTrue("production updateInputMode hook must be installed",
                SkbContainerUpdateHookAdapter.installed());
        return agent;
    }

    private String pressKey(int keyCode, boolean upper) {
        BaseInputConnection connection = new BaseInputConnection(editor, true);
        KeyEvent event = new KeyEvent(1000L, 1000L, KeyEvent.ACTION_DOWN, keyCode, 0);
        boolean consumed = processor.processKey(connection, event, upper, true);
        assertTrue("the OEM processKey member must consume the letter press", consumed);
        return String.valueOf(connection.getEditable());
    }

    @Test
    public void productionDeleteKeyUsesATypeDeclaredByItsOemTemplate() throws Exception {
        java.nio.file.Path root = java.nio.file.Paths.get(System.getProperty("voboostAgentsRoot"));
        JSONObject layout = new JSONObject(new String(java.nio.file.Files.readAllBytes(
                root.resolve("src/main/java/ru/voboost/agents/keyboard/ru/KeyboardRuLayout.json")),
                java.nio.charset.StandardCharsets.UTF_8));
        JSONObject keyboard = layout.getJSONObject("keyboard");
        JSONObject attrs = keyboard.getJSONObject("attrs");
        String templateName = attrs.getString("skb_template").substring("@xml/".length());
        int templateId = context.getResources().getIdentifier(templateName, "xml", context.getPackageName());
        com.qinggan.app.qgime.SkbTemplate template = SkbPool.getInstance().getSkbTemplate(templateId, context);
        assertNotNull(template);
        int deletes = 0;
        org.json.JSONArray rows = keyboard.getJSONArray("rows");
        for (int row = 0; row < rows.length(); row++) {
            org.json.JSONArray keys = rows.getJSONObject(row).getJSONArray("keys");
            for (int key = 0; key < keys.length(); key++) {
                JSONObject definition = keys.getJSONObject(key);
                if (definition.optInt("code") != android.view.KeyEvent.KEYCODE_DEL) continue;
                deletes++;
                int type = definition.optInt("key_type", attrs.optInt("key_type", 0));
                assertNotNull("delete style must exist in the selected OEM template", template.getKeyType(type));
            }
        }
        assertTrue("layout must exercise delete keys", deletes > 0);
    }

    @Test
    public void oneLanguageKeyEntryBuildsAndShowsTheVisibleRussianKeyboard()
            throws Exception {
        NativeBridgeHooks hooks = new NativeBridgeHooks();
        LifecycleReadiness readiness = new LifecycleReadiness();
        KeyboardRuAgent agent = startedAgent(hooks, readiness);
        SkbPool pool = SkbPool.getInstance();

        // The slice keyboard surfaces: the retained DEX wiring the origin
        // constructors resolve against the real environment (declared test
        // adaptation — attachEnvironment/attachKeyboardSurfaces).
        InputModeSwitcher switcher = InputModeSwitcher.getInstance();
        SkbContainer container = new SkbContainer();
        container.attachEnvironment(switcher, context);
        QingganIME ime = new QingganIME();
        ime.attachKeyboardSurfaces(switcher, container);
        assertEquals("the started agent must hold the OEM English mode",
                InputModeSwitcher.MODE_SKB_ENGLISH_LOWER, switcher.getInputMode());

        // ONE entry only: the template language key through the REAL OEM
        // responseSoftKeyEvent member. The retained DEX user-def branch hands
        // -2 to the switcher (production hook owns it, stock transition is
        // never reached), the stock original sees an unchanged mode so the
        // container update comes from the production response-after refresh,
        // whose production after-hook runs the REAL updateSkbLayout → pool —
        // the production pool hook builds and returns the RU keyboard. The
        // test never invokes the switcher, container or pool directly.
        SoftKey languageKey = new SoftKey();
        languageKey.setKeyAttribute(-2, "lang", false, false);
        ime.responseSoftKeyEvent(languageKey);
        Robolectric.flushForegroundThreadScheduler();

        SoftKeyboard visible = container.getVisibleSoftKeyboard();
        assertNotNull("the connected chain must make a keyboard visible", visible);
        assertEquals(999999, visible.getCacheId());
        assertTrue("the visible keyboard must be the hook-built RU object in the pool cache",
                poolKeyboards(pool).contains(visible));

        // The visible RU keyboard carries the JCUKEN mapping: the first key
        // of the first row is Й on the Q keycode — the same committed glyph
        // the real processKey member produces for that keycode.
        assertTrue("the built RU keyboard has rows", visible.getKeyRowsCount() > 0);
        SoftKey firstKey = visible.getKeyRow(0).mSoftKeys.get(0);
        assertEquals("й", firstKey.getKeyLabel());
        assertEquals(KEY_Q, firstKey.getKeyCode());

        // The same keyCode through the REAL OEM processKey and a REAL
        // InputConnection commits the matching RU glyph: the visible keyboard
        // and the input semantics agree.
        assertEquals("the typed RU glyph matches the visible RU key label",
                "й", pressKey(KEY_Q, false));

        // stop(): dispatch registrations cleared, hooks unhooked, the
        // production stop path runs resetCachedSkb, so the RU object is gone
        // from the pool cache.
        agent.stop();
        Robolectric.flushForegroundThreadScheduler();
        ImeHookAdapter.Registry.clear();
        assertFalse("the getSoftKeyboard dispatch registration must be gone after stop",
                SoftKeyPoolHookAdapter.Registry.installed());
        assertFalse("the responseSoftKeyEvent dispatch registration must be gone after stop",
                ImeResponseSoftKeyHookAdapter.installed());
        assertFalse("the updateInputMode dispatch registration must be gone after stop",
                SkbContainerUpdateHookAdapter.installed());
        assertFalse("the RU keyboard must be gone from the pool cache after stop",
                poolKeyboards(pool).contains(visible));
        assertSame("the visible observable keeps the stopped-session object (no new loads)",
                visible, container.getVisibleSoftKeyboard());
    }
}
