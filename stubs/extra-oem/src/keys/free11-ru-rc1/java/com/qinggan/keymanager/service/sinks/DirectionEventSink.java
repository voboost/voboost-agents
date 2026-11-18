package com.qinggan.keymanager.service.sinks;

import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;
import com.qinggan.keymanager.service.engine.KeyManagerSink;

/*
 * keys free09-cn-603 slice: degenerate boundary adapter for the corpus
 * com.qinggan.keymanager.service.sinks.DirectionEventSink (collector
 * slot priority 128, dependence 1). Direction routing is off-chain:
 * pushed events return false like an inert sink.
 */
public class DirectionEventSink extends KeyManagerSink {

    private static final String TAG = "DirectionEventSink";

    public DirectionEventSink(KeyManagerEngine keyManagerEngine) throws Exception {
        super(TAG, keyManagerEngine, 128, 1);
    }

    @Override
    public boolean onKeyEvent(KeyEvent keyEvent) {
        return false;
    }
}
