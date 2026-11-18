/*
 * keys free09-cn-603 slice: com.qinggan.keymanager.service.engine
 * .KeyManagerPort VERBATIM (the port graph edge the collector's push
 * dispatch iterates: type-1 ports call module.onKeyEvent, type-2 ports
 * fan out to peers). Only the JADX self-import and bogus
 * `import this.*` artifacts are dropped.
 */

package com.qinggan.keymanager.service.engine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import android.view.KeyEvent;

import com.qinggan.util.Log;

public class KeyManagerPort {
    public static final int PORT_SINK = 2;
    public static final int PORT_SOURCE = 1;
    private String TAG;
    private KeyManagerModule mModule;
    private int mType;
    private boolean DEBUG = false;
    private final String[] mPortTypeName = {"", "Source", "Sink"};
    private List<KeyManagerPort> mPeers = new ArrayList();

    public KeyManagerPort(String str, int i, KeyManagerModule keyManagerModule) throws Exception {
        if (i != 2 && i != 1) {
            throw new IllegalArgumentException("Unknown type " + i);
        }
        if (str == null || keyManagerModule == null) {
            throw new IllegalArgumentException("NULL arguments");
        }
        TAG = str + "-" + this.mPortTypeName[i];
        this.mType = i;
        this.mModule = keyManagerModule;
    }

    public String getName() {
        return TAG;
    }

    public boolean connect(KeyManagerPort keyManagerPort) {
        if (this.mPeers.contains(keyManagerPort)) {
            return true;
        }
        if (DEBUG) {
            Log.i(TAG, TAG + " connected to " + keyManagerPort.getName());
        }
        this.mPeers.add(keyManagerPort);
        boolean zConnect = keyManagerPort.connect(this);
        if (!zConnect) {
            if (DEBUG) {
                Log.i(TAG, TAG + " connect to " + keyManagerPort.getName() + " Failed");
            }
            this.mPeers.remove(keyManagerPort);
        }
        return zConnect;
    }

    public boolean disconnect(KeyManagerPort keyManagerPort) {
        if (!this.mPeers.contains(keyManagerPort)) {
            Log.e(TAG, "No peer port " + keyManagerPort.getName() + " connected");
            return false;
        }
        if (DEBUG) {
            Log.i(TAG, TAG + " disconnected to " + keyManagerPort.getName());
        }
        this.mPeers.remove(keyManagerPort);
        return true;
    }

    public boolean push(KeyEvent keyEvent) {
        int i = this.mType;
        if (i == 1) {
            return this.mModule.onKeyEvent(keyEvent);
        }
        if (i != 2) {
            return false;
        }
        Iterator<KeyManagerPort> it = this.mPeers.iterator();
        while (it.hasNext()) {
            if (!it.next().push(keyEvent)) {
                return false;
            }
        }
        return true;
    }
}
