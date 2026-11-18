package com.qinggan.keymanager.service.sinks;

import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;
import com.qinggan.keymanager.service.engine.KeyManagerSink;

/*
 * keys free09-cn-603 slice: degenerate boundary adapter for the corpus
 * com.qinggan.keymanager.service.sinks.EventListenerSink. The
 * KeyManagerSinkCollector constructor instantiates it in its exact slot
 * (priority 64, dependence 1); its full corpus body (intercept listeners,
 * app-on-event dispatch, audiopolicy gating) never runs on the chain —
 * every pushed event reaching this sink returns false, so the collector
 * falls through to the remaining ports exactly like an inert sink.
 */
public class EventListenerSink extends KeyManagerSink {

    private static final String TAG = "EventListenerSink";

    public EventListenerSink(KeyManagerEngine keyManagerEngine) throws Exception {
        super(TAG, keyManagerEngine, 64, 1);
    }

    @Override
    public boolean onKeyEvent(KeyEvent keyEvent) {
        return false;
    }
}
