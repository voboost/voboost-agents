/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-translate/steering-collect): the abstract module graph base VERBATIM: both constructors (with the mAsync Processor HandlerThread), getName/getContext, connect/push/pushMsg/pushMsgAsync/default, onKeyEventAsync and the Processor loop — exactly the bodies the collector pin routes key events through.
 * The JADX self-import (importing classes of this same package) and the
 * bogus `import this.DEBUG;` decompiler artifacts are dropped.
 */
package com.qinggan.keymanager.service.engine;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.view.KeyEvent;

import com.qinggan.util.Log;

public abstract class KeyManagerModule {
    private static final int MODULE_MID = 3;
    private static final int MODULE_SINK = 2;
    private static final int MODULE_SOURCE = 1;
    private boolean DEBUG;
    public boolean DEBUG_INFO;
    private final int MSG_ON_KEYEVENT;
    private final int MSG_ON_PUSHMSG;
    private String TAG;
    protected boolean mAsync;
    protected KeyManagerEngine mEngine;
    protected List<KeyManagerModule> mPeers;
    private KeyManagerModule.Processor mProcessor;
    protected List<KeyManagerPort> mSinks;
    protected List<KeyManagerPort> mSources;
    protected int mType;

    public boolean disconnect(KeyManagerModule keyManagerModule) {
        return true;
    }

    public boolean disconnect(KeyManagerPort keyManagerPort) {
        return true;
    }

    public void dump(FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr) {
    }

    public boolean init() {
        return true;
    }

    public abstract boolean onKeyEvent(KeyEvent keyEvent);

    public boolean start() {
        return true;
    }

    public boolean stop() {
        return true;
    }

    public KeyManagerModule(String str, KeyManagerEngine keyManagerEngine) throws Exception {
        DEBUG = false;
        DEBUG_INFO = false;
        this.mAsync = false;
        this.mSources = new ArrayList();
        this.mSinks = new ArrayList();
        this.mPeers = new ArrayList();
        MSG_ON_KEYEVENT = 1;
        MSG_ON_PUSHMSG = 2;
        if (str == null || keyManagerEngine == null) {
            throw new IllegalArgumentException("NULL arguments");
        }
        TAG = str;
        this.mEngine = keyManagerEngine;
    }

    public KeyManagerModule(String str, KeyManagerEngine keyManagerEngine, boolean z) throws Exception {
        DEBUG = false;
        DEBUG_INFO = false;
        this.mAsync = false;
        this.mSources = new ArrayList();
        this.mSinks = new ArrayList();
        this.mPeers = new ArrayList();
        MSG_ON_KEYEVENT = 1;
        MSG_ON_PUSHMSG = 2;
        if (str == null || keyManagerEngine == null) {
            throw new IllegalArgumentException("NULL arguments");
        }
        TAG = str;
        this.mEngine = keyManagerEngine;
        this.mAsync = z;
        if (this.mAsync) {
            HandlerThread handlerThread = new HandlerThread(TAG);
            handlerThread.start();
            this.mProcessor = new KeyManagerModule.Processor(handlerThread.getLooper());
        }
    }

    public String getName() {
        return TAG;
    }

    public Context getContext() {
        return this.mEngine.getContext();
    }

    public boolean connect(KeyManagerModule keyManagerModule) {
        if (DEBUG) {
            Log.i(TAG, TAG + " Connect to " + keyManagerModule.getName());
        }
        if (this.mPeers.contains(keyManagerModule)) {
            return true;
        }
        try {
            KeyManagerPort keyManagerPort = new KeyManagerPort(TAG, 2, this);
            boolean zConnect = keyManagerModule.connect(keyManagerPort);
            if (zConnect) {
                this.mPeers.add(keyManagerModule);
                this.mSinks.add(keyManagerPort);
            } else {
                Log.e(TAG, "Connect to " + keyManagerModule.getName() + " Failed");
            }
            return zConnect;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean connect(KeyManagerPort keyManagerPort) {
        try {
            KeyManagerPort keyManagerPort2 = new KeyManagerPort(TAG, 1, this);
            if (!keyManagerPort2.connect(keyManagerPort)) {
                Log.e(TAG, "Connect to " + keyManagerPort.getName() + " Failed");
                return false;
            }
            this.mSources.add(keyManagerPort2);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean push(KeyEvent keyEvent) {
        for (KeyManagerPort keyManagerPort : this.mSinks) {
            if (!keyManagerPort.push(keyEvent)) {
                Log.e(TAG, "Push " + keyEvent + " to " + keyManagerPort.getName() + " Failed");
                return false;
            }
        }
        return true;
    }

    public boolean pushMsg(KeyManagerMessage keyManagerMessage) {
        pushMsgDefault(keyManagerMessage);
        return true;
    }

    public boolean pushMsgAsync(KeyManagerMessage keyManagerMessage) {
        if (this.mAsync) {
            this.mProcessor.pushMsg(keyManagerMessage);
            return true;
        }
        pushMsgDefault(keyManagerMessage);
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean pushMsgDefault(KeyManagerMessage keyManagerMessage) {
        for (KeyManagerModule keyManagerModule : this.mPeers) {
            if (DEBUG) {
                Log.i(TAG, "Push " + keyManagerMessage + " to " + keyManagerModule.getName());
            }
            if (!keyManagerModule.pushMsg(keyManagerMessage)) {
                Log.e(TAG, "Push " + keyManagerMessage + " to " + keyManagerModule.getName() + " Failed");
                return false;
            }
        }
        return true;
    }

    public boolean onKeyEventAsync(KeyEvent keyEvent) {
        if (!this.mAsync) {
            return true;
        }
        this.mProcessor.onKeyEvent(keyEvent);
        return true;
    }

    private class Processor extends Handler {
        public Processor(Looper looper) {
            super(looper);
        }

        public void onKeyEvent(KeyEvent keyEvent) {
            Message messageObtainMessage = obtainMessage();
            messageObtainMessage.what = 1;
            messageObtainMessage.obj = keyEvent;
            sendMessage(messageObtainMessage);
        }

        public void pushMsg(KeyManagerMessage keyManagerMessage) {
            Message messageObtainMessage = obtainMessage();
            messageObtainMessage.what = 2;
            messageObtainMessage.obj = keyManagerMessage;
            sendMessage(messageObtainMessage);
        }

        @Override // android.os.Handler
        public void handleMessage(Message message) {
            int i = message.what;
            if (i == 1) {
                KeyManagerModule.this.push((KeyEvent) message.obj);
            } else {
                if (i != 2) {
                    return;
                }
                KeyManagerModule.this.pushMsgDefault((KeyManagerMessage) message.obj);
            }
        }
    }
}
