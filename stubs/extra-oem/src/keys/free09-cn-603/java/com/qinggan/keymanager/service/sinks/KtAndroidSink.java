package com.qinggan.keymanager.service.sinks;

import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;
import com.qinggan.keymanager.service.engine.KeyManagerSink;

import java.util.ArrayList;
import java.util.List;

/**
 * Retained KtAndroidSink media translation and DOWN/UP branch. InputManager injection is recorded
 * at its boundary.
 */
public class KtAndroidSink extends KeyManagerSink {
    public static final List<KeyEvent> MEDIA_EVENTS = new ArrayList<>();

    public KtAndroidSink(KeyManagerEngine engine) throws Exception {
        super("KtAndroidSink", engine, 16, 1);
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (event == null) return false;
        int key =
                event.getKeyCode() == 3
                        ? KeyEvent.KEYCODE_MEDIA_NEXT
                        : event.getKeyCode() == 4
                                ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                                : event.getKeyCode() == 6 ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE : 0;
        if (key != 0 && (event.getAction() == 4096 || event.getAction() == 65536)) {
            MEDIA_EVENTS.add(
                    new KeyEvent(
                            event.getAction() == 4096 ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
                            key));
        }
        return !(event instanceof com.qinggan.system.QGKeyEvent);
    }
}
