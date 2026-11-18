package com.qinggan.keymanager.service.sinks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * A11 keys host-slice mapping contract (M08): the free11-ru-rc1 corpus
 * TranslatorSink carries the B50X product branch in loadMappingCfg that
 * the A9 corpus does not have. The slice MUST keep that verbatim
 * difference so a future promotion cannot silently treat the corpora as
 * interchangeable. Target runtime 6.11.1 is NOT verified here — this is
 * the decompiled-corpus host slice only.
 *
 * <ul>
 *   <li>B50X product (ro.build.product_3rdparty == "c3010h"): a 3090 SHORT
 *       press maps to 3123, not the A9's 65;
 *   <li>default product: 3090 SHORT maps to 65 — byte-equal to the A9
 *       slice mapping line;
 *   <li>the shared steering-translate surface (translate(KeyEvent), the
 *       3/4 volume action table) matches the A9 contract, because the
 *       production coordinator hooks the same member shape.
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class SteeringA11TranslatorMappingOemChainTest {

    private TranslatorSink sink;

    private static boolean a11SliceSelected() {
        return "free11-ru-rc1".equals(
                System.getProperty("oemProfile", ""));
    }

    private static void assumeA11() {
        org.junit.Assume.assumeTrue(
                "A11 branch contract needs the free11-ru-rc1 slice",
                a11SliceSelected());
    }

    @Before
    public void setUp() throws Exception {
        assumeA11();
        android.app.Application application = RuntimeEnvironment.getApplication();
        com.qinggan.os.SystemProperties.clearForTest();
        application.getSharedPreferences("key_mapping", 0).edit().clear().commit();
        sink = new TranslatorSink(
                new com.qinggan.keymanager.service.engine.KeyManagerEngine(
                        application));
    }

    @After
    public void tearDown() {
        com.qinggan.os.SystemProperties.clearForTest();
    }

    private static final int STAR = 3090; // KEYCODE_SWC_USER_DEFINE
    private static final int B50X_TARGET = 3123; // A11 B50X branch target
    private static final int SOURCE = 65; // KEYCODE_SRC
    private static final int SHORT = 8192; // KEYACTION_SHORT

    private static List<KeyEvent> translate(TranslatorSink sink, int code, int action) {
        KeyEvent event = new com.qinggan.system.QGKeyEvent(code, action);
        return sink.translate(event);
    }

    @Test
    public void b50xProductMapsWechatToSwcUserDefine3123() throws Exception {
        com.qinggan.os.SystemProperties.putForTest(
                "ro.build.product_3rdparty", "c3010h");
        android.app.Application application = RuntimeEnvironment.getApplication();
        application.getSharedPreferences("key_mapping", 0).edit().clear().commit();
        TranslatorSink b50x = new TranslatorSink(
                new com.qinggan.keymanager.service.engine.KeyManagerEngine(
                        application));
        List<KeyEvent> out = translate(b50x, STAR, SHORT);
        assertEquals(1, out.size());
        assertEquals(B50X_TARGET, out.get(0).getKeyCode());
    }

    @Test
    public void defaultProductKeepsA9MappingLine3090To65() {
        List<KeyEvent> out = translate(sink, STAR, SHORT);
        assertEquals(1, out.size());
        assertEquals(SOURCE, out.get(0).getKeyCode());
    }

    @Test
    public void sharedVolumeContractMatchesA9Table() {
        // initActions maps the volume LONG presses (32768) to source/next
        // (14/13); SHORT passes through unmapped — byte-equal to the A9 table.
        List<KeyEvent> upLong = translate(sink, 3,
                com.qinggan.system.QGKeyEvent.KEYACTION_LONG);
        assertEquals(1, upLong.size());
        assertEquals(14, upLong.get(0).getKeyCode());
        List<KeyEvent> downLong = translate(sink, 4,
                com.qinggan.system.QGKeyEvent.KEYACTION_LONG);
        assertEquals(1, downLong.size());
        assertEquals(13, downLong.get(0).getKeyCode());
    }

    @Test
    public void b50xFieldIsPrivateAndPinned() throws Exception {
        Field product = TranslatorSink.class.getDeclaredField("B50X_PRODUCT");
        product.setAccessible(true);
        assertEquals("c3010h", product.get(null));
        Member hookTarget = TranslatorSink.class.getDeclaredMethod(
                "translate", KeyEvent.class);
        assertTrue(hookTarget instanceof Method);
    }
}
