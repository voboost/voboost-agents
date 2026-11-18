package com.qinggan.keymanager.service.sinks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import android.view.KeyEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Pins the exact KeyManagerService seam consumed by the steering agents. */
@RunWith(RobolectricTestRunner.class)
public class KeyManagerSinkContractTest {
    @Test
    public void translatorSink_hasExactTranslateDescriptorAndDefaultStarMapping()
            throws Exception {
        Method translate = TranslatorSink.class.getMethod("translate", KeyEvent.class);
        assertEquals(List.class, translate.getReturnType());
        assertEquals(
                boolean.class,
                TranslatorSink.class.getMethod("onKeyEvent", KeyEvent.class).getReturnType());

        KeyEvent raw = new KeyEvent(0, 0, 8192, 3090, 0);
        List<KeyEvent> translated = new TranslatorSink().translate(raw);
        assertEquals(1, translated.size());
        assertEquals(65, translated.get(0).getKeyCode());
        assertEquals(8192, translated.get(0).getAction());
    }

    @Test
    public void eventListenerSink_exposesVerifiedStringReturnAndAudioPolicyField()
            throws Exception {
        Method handle =
                EventListenerSink.class.getMethod("handleOrientedKey", int.class, int.class);
        assertEquals(String.class, handle.getReturnType());
        Field audioPolicy = EventListenerSink.class.getDeclaredField("mAudioPolicy");
        assertEquals(AudioPolicyAdapter.class, audioPolicy.getType());

        AudioPolicyAdapter adapter = new AudioPolicyAdapter();
        EventListenerSink sink = new EventListenerSink(adapter);
        assertNull(sink.handleOrientedKey(3, 8192));
        adapter.setTopPackageName("pkg.top");
        assertEquals("pkg.top", sink.handleOrientedKey(3, 8192));
        adapter.setRunningMedia("pkg.media");
        assertEquals("pkg.media", sink.handleOrientedKey(3, 8192));
        adapter.setInCall(true);
        assertTrue(adapter.isInCall());
        assertNotNull(adapter.getRunningMedia());
    }
}
