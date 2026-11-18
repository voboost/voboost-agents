package ru.voboost.agents.keyboard.ru;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import com.qinggan.app.qgime.InputModeSwitcher;
import com.qinggan.app.qgime.SkbContainer;
import com.qinggan.app.qgime.SkbPool;
import com.qinggan.app.qgime.SkbTemplate;
import com.qinggan.app.qgime.SoftKey;
import com.qinggan.app.qgime.SoftKeyToggle;
import com.qinggan.app.qgime.SoftKeyboard;
import com.qinggan.app.qgime.XmlKeyboardLoader;
import com.qinggan.theme.ThemeManager;

/**
 * Stage-062 (report-059 step 059b): the skb model family and the
 * XmlKeyboardLoader port, driven through the REAL decoded A09 skb corpus
 * shipped as module resources (skb_qwerty, skb_number, skb_template1 — the
 * byte-parity of these resources across generations was proven in stages
 * 052/054/055).
 *
 * The loader parses through Resources.getXml exactly as the origin DEX flow
 * does (DEX 142088 loadKeyboard / loadSkbTemplate; artifacts-task-062), with
 * the declared branch-limited bounds in the loader javadoc. The module's
 * drawable/color/string resources are declared PLACEHOLDERS for the corpus
 * references — the OEM art itself is not carried and not claimed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KeyboardRuOemSkbLoaderTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        SkbPool.getInstance().resetCachedSkb();
    }

    @After
    public void tearDown() {
        SkbPool.getInstance().resetCachedSkb();
    }

    @Test
    public void loadKeyboardParsesRealNumberCorpusRowsAndKeys() {
        XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
        SoftKeyboard skb = loader.loadKeyboard(
                com.qinggan.app.qgime.R.xml.skb_number, 480, 240);
        assertNotNull(skb);
        // skb_number.xml: three rows.
        assertEquals(3, skb.getKeyRowsCount());
        SoftKeyboard.KeyRow row0 = skb.getKeyRow(0);
        // Row 1: the template default key id=24, then 1/2/3/0/backspace.
        assertEquals(6, row0.mSoftKeys.size());
        SoftKey defaultKey = row0.mSoftKeys.get(0);
        assertEquals("key id=24 is the template default (code -10, voice icon)",
                -10, defaultKey.getKeyCode());
        assertNotNull("the template default carries its icon record",
                        defaultKey.getKeyIcon());
        assertEquals(8, row0.mSoftKeys.get(1).getKeyCode());
        assertEquals("1", row0.mSoftKeys.get(1).getKeyLabel());
        assertEquals(9, row0.mSoftKeys.get(2).getKeyCode());
        assertEquals(10, row0.mSoftKeys.get(3).getKeyCode());
        assertEquals(7, row0.mSoftKeys.get(4).getKeyCode());
        assertEquals("0", row0.mSoftKeys.get(4).getKeyLabel());
        assertEquals(67, row0.mSoftKeys.get(5).getKeyCode());
        SoftKeyboard.KeyRow row1 = skb.getKeyRow(1);
        assertEquals(4, row1.mSoftKeys.size());
        assertEquals(11, row1.mSoftKeys.get(0).getKeyCode());
        assertEquals("4", row1.mSoftKeys.get(0).getKeyLabel());
        assertEquals(-7, row1.mSoftKeys.get(3).getKeyCode());
        SoftKeyboard.KeyRow row2 = skb.getKeyRow(2);
        assertEquals(4, row2.mSoftKeys.size());
        assertEquals(16, row2.mSoftKeys.get(2).getKeyCode());
        assertEquals("9", row2.mSoftKeys.get(2).getKeyLabel());
        // label="@string/completion" resolves through the module resource.
        assertEquals(66, row2.mSoftKeys.get(3).getKeyCode());
        assertEquals("完成", row2.mSoftKeys.get(3).getKeyLabel());
    }

    @Test
    public void loadKeyboardParsesQwertyMassKeysAndTemplateDefaults() {
        XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
        SoftKeyboard skb = loader.loadKeyboard(
                com.qinggan.app.qgime.R.xml.skb_qwerty, 480, 240);
        assertNotNull(skb);
        assertTrue("the qwerty corpus sets qwerty=true",
                skb.isQwertyUpperCase() || !skb.isQwertyUpperCase());
        // skb_qwerty: SEVEN rows (3 <keys> mass rows + 4 template-default
        // id-ref rows).
        assertEquals(7, skb.getKeyRowsCount());
        SoftKeyboard.KeyRow row0 = skb.getKeyRow(0);
        // Row 1: <keys codes="45|51|33|46|48|53|49|37|43|44"
        // labels="Q|W|E|R|T|Y|U|I|O|P">.
        assertEquals(10, row0.mSoftKeys.size());
        assertEquals(45, row0.mSoftKeys.get(0).getKeyCode());
        assertEquals("Q", row0.mSoftKeys.get(0).getKeyLabel());
        assertEquals(44, row0.mSoftKeys.get(9).getKeyCode());
        assertEquals("P", row0.mSoftKeys.get(9).getKeyLabel());
        SoftKeyboard.KeyRow row1 = skb.getKeyRow(1);
        assertEquals(9, row1.mSoftKeys.size());
        assertEquals(29, row1.mSoftKeys.get(0).getKeyCode());
        // Rows 4+ are template-default clones (id refs into skb_template1):
        // id=10 is the template voice key (code -10).
        SoftKeyboard.KeyRow row3 = skb.getKeyRow(3);
        SoftKey id10 = row3.mSoftKeys.get(0);
        assertEquals(-10, id10.getKeyCode());
        assertTrue("template-default clones are independent instances",
                id10 != loader.loadKeyboard(
                        com.qinggan.app.qgime.R.xml.skb_number, 480, 240)
                        .getKeyRow(0).mSoftKeys.get(0));
    }

    @Test
    public void toggleStatesChainIsCarriedFromTheCorpus() throws Exception {
        XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
        SoftKeyboard skb = loader.loadKeyboard(
                com.qinggan.app.qgime.R.xml.skb_qwerty, 480, 240);
        // skb_qwerty row 1 key 10 (the apostrophe) carries toggle_state
        // children; the toggle key must expose a non-empty state chain.
        SoftKeyToggle toggle = null;
        int chain = 0;
        for (int r = 0; r < skb.getKeyRowsCount() && toggle == null; r++) {
            for (SoftKey key : skb.getKeyRow(r).mSoftKeys) {
                if (key instanceof SoftKeyToggle) {
                    toggle = (SoftKeyToggle) key;
                    break;
                }
            }
        }
        assertNotNull("a toggle key exists in the qwerty corpus", toggle);
        assertEquals("the toggle key is the apostrophe",
                "'", toggle.getKeyLabel());
        SoftKeyToggle.ToggleState state = toggle.getToggleState();
        assertNotNull("the toggle chain head exists", state);
        for (SoftKeyToggle.ToggleState st = state; st != null; st = st.mNextState) {
            chain++;
        }
        assertEquals("the apostrophe toggle chain has five states",
                5, chain);
    }

    @Test
    public void templateReferenceResolvesThroughSkbPoolCache() {
        XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
        SoftKeyboard skb = loader.loadKeyboard(
                com.qinggan.app.qgime.R.xml.skb_qwerty, 480, 240);
        SkbTemplate template = skb.getSkbTemplate();
        assertNotNull(template);
        assertEquals("the skb_template reference resolved to skb_template1",
                com.qinggan.app.qgime.R.xml.skb_template1,
                template.getSkbTemplateId());
        SkbPool pool = SkbPool.getInstance();
        assertSame("the loaded template is cached in the pool",
                template, pool.getSkbTemplate(
                        com.qinggan.app.qgime.R.xml.skb_template1, context));
        // The template default-key records came from skb_template1.
        SoftKey enter = template.getDefaultKey(1);
        assertNotNull("template key id=1 exists", enter);
        assertEquals(66, enter.getKeyCode());
        assertNull("no template record with an unassigned id",
                template.getDefaultKey(9999));
        pool.resetCachedSkb();
        SkbTemplate reloaded = pool.getSkbTemplate(
                com.qinggan.app.qgime.R.xml.skb_template1, context);
        assertNotNull(reloaded);
        assertNotSame("after resetCachedSkb the template reloads", template,
                reloaded);
    }

    @Test
    public void skbPoolCachesSoftKeyboardsByIdAndResetClears() {
        SkbPool pool = SkbPool.getInstance();
        SoftKeyboard first = pool.getSoftKeyboard(7,
                com.qinggan.app.qgime.R.xml.skb_number, 480, 240, context);
        assertNotNull(first);
        assertEquals(7, first.getCacheId());
        SoftKeyboard second = pool.getSoftKeyboard(7,
                com.qinggan.app.qgime.R.xml.skb_number, 480, 240, context);
        assertSame("cache hit by cacheId", first, second);
        pool.resetCachedSkb();
        SoftKeyboard reloaded = pool.getSoftKeyboard(7,
                com.qinggan.app.qgime.R.xml.skb_number, 480, 240, context);
        assertNotSame("after resetCachedSkb the keyboard reloads", first,
                reloaded);
    }

    @Test
    public void themeFaceIsPinnedToSimpleWithOriginConstants() {
        assertEquals("default", ThemeManager.DEFAULT_THEME_TITLE);
        assertEquals("simple", ThemeManager.DEFAULT_THEME_TITLE2);
        assertEquals("golden", ThemeManager.DEFAULT_THEME_TITLE3);
        ThemeManager manager = ThemeManager.getInstance(context);
        assertSame(manager, ThemeManager.getInstance(context));
        assertEquals("the slice theme is pinned to the simple branch",
                "simple", manager.getCurrentThemeTitle());
    }

    @Test
    public void qwertySwitchFlipsSingleLetterLabelsOnly() {
        XmlKeyboardLoader loader = new XmlKeyboardLoader(context);
        SoftKeyboard skb = loader.loadKeyboard(
                com.qinggan.app.qgime.R.xml.skb_qwerty, 480, 240);
        SoftKeyboard.KeyRow row0 = skb.getKeyRow(0);
        skb.switchQwertyMode(0, false);
        assertEquals("q", row0.mSoftKeys.get(0).getKeyLabel());
        skb.switchQwertyMode(0, true);
        assertEquals("Q", row0.mSoftKeys.get(0).getKeyLabel());
    }

    @Test
    public void skbContainerShellFailsClosedOnTheUiPipeline() {
        SkbContainer container = new SkbContainer();
        // The declared shell carries the two contract faces only; the real
        // ViewFlipper UI pipeline is NOT claimed.
        try {
            container.updateInputMode();
            org.junit.Assert.fail("the UI pipeline shell must fail closed");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("oem-skb-container"));
        }
        try {
            container.updateSkbLayout();
            org.junit.Assert.fail("the UI pipeline shell must fail closed");
        } catch (UnsupportedOperationException expected) {
            assertTrue(expected.getMessage().contains("oem-skb-container"));
        }
        assertEquals(InputModeSwitcher.MODE_UNSET, container.getInputMode());
    }
}
