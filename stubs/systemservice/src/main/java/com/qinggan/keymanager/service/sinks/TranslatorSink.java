package com.qinggan.keymanager.service.sinks;

import java.util.Collections;
import java.util.List;

import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerSink;

/** Minimal TranslatorSink fixture with the verified default star mapping. */
public class TranslatorSink extends KeyManagerSink {
    public boolean onKeyEvent(KeyEvent event) {
        return false;
    }

    public List<KeyEvent> translate(KeyEvent event) {
        if (event == null) return null;
        int translatedCode = event.getKeyCode() == 3090 ? 65 : event.getKeyCode();
        return Collections.singletonList(
                new KeyEvent(
                        event.getDownTime(),
                        event.getEventTime(),
                        event.getAction(),
                        translatedCode,
                        event.getRepeatCount(),
                        event.getMetaState(),
                        event.getDeviceId(),
                        event.getScanCode(),
                        event.getFlags(),
                        event.getSource()));
    }
}
