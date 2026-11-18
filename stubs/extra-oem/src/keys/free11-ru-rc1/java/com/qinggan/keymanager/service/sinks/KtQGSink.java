package com.qinggan.keymanager.service.sinks;

import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;
import com.qinggan.keymanager.service.engine.KeyManagerSink;

/*
 * keys free09-cn-603 slice: degenerate boundary adapter for the corpus
 * kotlin com.qinggan.keymanager.service.sinks.KtQGSink (collector slot
 * priority 32, dependence 1). The corpus body (QG media key dispatch
 * through AppLaunchManager/QGSink) is off-chain for the steering pins;
 * pushed events return false like an inert sink.
 */
public class KtQGSink extends KeyManagerSink {

    private static final String TAG = "KtQGSink";

    public KtQGSink(KeyManagerEngine engine) throws Exception {
        super(TAG, engine, 32, 1);
    }

    @Override
    public boolean onKeyEvent(KeyEvent keyEvent) {
        return false;
    }
}
