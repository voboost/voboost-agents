package ru.voboost.agents.steering.mediasession;

import static org.junit.Assert.*;

import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;
import com.qinggan.keymanager.service.sinks.KtAndroidSink;
import com.qinggan.system.QGKeyEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Real production press state + translator adapter + retained OEM injection branch; physical input
 * and transport IPC remain outside the host boundary.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SteeringMediaSessionPressOemChainTest {
    @Test
    public void successfulShortExecutesOnceWhileFailureReplaysBothOemEdges() throws Exception {
        for (boolean success : new boolean[] {true, false}) {
            SteeringMediaSessionPress press = new SteeringMediaSessionPress();
            SteeringMediaSessionTranslatorAdapter adapter =
                    new SteeringMediaSessionTranslatorAdapter();
            KtAndroidSink sink =
                    new KtAndroidSink(new KeyManagerEngine(RuntimeEnvironment.getApplication()));
            KtAndroidSink.MEDIA_EVENTS.clear();
            AtomicInteger commands = new AtomicInteger();
            for (int phase : new int[] {4096, 8192, 65536}) {
                QGKeyEvent raw = new QGKeyEvent(3, phase);
                SteeringMediaSessionTranslatorAdapter.Event event =
                        adapter.adapt(raw, Collections.singletonList(raw));
                assertNotNull(event);
                java.util.List<?> result =
                        press.handle(
                                raw.getKeyCode(),
                                raw.getAction(),
                                Collections.singletonList(raw),
                                event != null,
                                code -> {
                                    commands.incrementAndGet();
                                    return success;
                                });
                if (result != null)
                    for (Object translated : result) sink.onKeyEvent((KeyEvent) translated);
            }
            assertEquals(1, commands.get());
            assertEquals(success ? 0 : 2, KtAndroidSink.MEDIA_EVENTS.size());
            if (!success) {
                assertEquals(KeyEvent.ACTION_DOWN, KtAndroidSink.MEDIA_EVENTS.get(0).getAction());
                assertEquals(KeyEvent.ACTION_UP, KtAndroidSink.MEDIA_EVENTS.get(1).getAction());
                assertEquals(
                        KeyEvent.KEYCODE_MEDIA_NEXT,
                        KtAndroidSink.MEDIA_EVENTS.get(0).getKeyCode());
            }
        }
    }

    @Test
    public void oemLongMappingReplaysBufferedDownWithoutAnExtraTransportCommand() throws Exception {
        com.qinggan.keymanager.service.sinks.TranslatorSink translator =
                new com.qinggan.keymanager.service.sinks.TranslatorSink(
                        new KeyManagerEngine(RuntimeEnvironment.getApplication()));
        SteeringMediaSessionTranslatorAdapter adapter = new SteeringMediaSessionTranslatorAdapter();
        SteeringMediaSessionPress press = new SteeringMediaSessionPress();
        AtomicInteger commands = new AtomicInteger();
        QGKeyEvent down = new QGKeyEvent(3, 4096);
        java.util.List<?> translated = translator.translate(down);
        assertNull(
                press.handle(
                        3,
                        4096,
                        translated,
                        adapter.adapt(down, translated) != null,
                        code -> {
                            commands.incrementAndGet();
                            return true;
                        }));
        QGKeyEvent longer = new QGKeyEvent(3, 32768);
        translated = translator.translate(longer);
        assertEquals(14, ((KeyEvent) translated.get(0)).getKeyCode());
        java.util.List<?> replay =
                press.handle(
                        3,
                        32768,
                        translated,
                        adapter.adapt(longer, translated) != null,
                        code -> {
                            commands.incrementAndGet();
                            return true;
                        });
        assertEquals(2, replay.size());
        assertEquals(3, ((KeyEvent) replay.get(0)).getKeyCode());
        assertEquals(4096, ((KeyEvent) replay.get(0)).getAction());
        assertEquals(14, ((KeyEvent) replay.get(1)).getKeyCode());
        assertEquals(32768, ((KeyEvent) replay.get(1)).getAction());
        assertEquals(0, commands.get());
    }
}
