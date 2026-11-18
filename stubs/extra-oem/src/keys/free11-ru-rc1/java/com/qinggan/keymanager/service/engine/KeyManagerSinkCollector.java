/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-collect, sha256
 * d2941b2335a6a06cb7d02763325875f45105b23e5bb3f986e0bfd8a48b102e90):
 * com.qinggan.keymanager.service.engine.KeyManagerSinkCollector. The
 * pin is onKeyEvent (source line 66: return onKeyEventAsync(keyEvent))
 * and the push(KeyEvent) flow that follows it: mTranslator.translate,
 * the null short-circuit, shouldDrop (forward/rewind dropped while the
 * audiopolicy in-call or the BT phone script is active), the
 * restriction gate (mUnrestrictedKeys plus the mUnprocessLongStop
 * LONG_STOP release) and the mSinks port fan-out — every one of those
 * bodies VERBATIM. The constructor keeps its exact sink list order
 * with TranslatorSink first and the priority-256 translator
 * identification; the four non-translator sinks are the degenerate
 * boundary adapters of this slice (their own headers). Boundary
 * adapters (listed): ReverseManager.getInstance keeps the corpus
 * factory call but records the listener inertly (no native reverse
 * service); CarSignalCommType switch labels are inlined as their int
 * constants. The JADX self-imports and bogus `import this.*` are
 * dropped.
 */
package com.qinggan.keymanager.service.engine;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import android.view.KeyEvent;

import com.qinggan.common.OnInitListener;
import com.qinggan.keymanager.service.sinks.AudioPolicyAdapter;
import com.qinggan.keymanager.service.sinks.DirectionEventSink;
import com.qinggan.keymanager.service.sinks.EventListenerSink;
import com.qinggan.keymanager.service.sinks.KtAndroidSink;
import com.qinggan.keymanager.service.sinks.KtQGSink;
import com.qinggan.keymanager.service.sinks.TranslatorSink;
import com.qinggan.system.QGKeyEvent;
import com.qinggan.system.ReverseManager;
import com.qinggan.util.Log;

public class KeyManagerSinkCollector extends KeyManagerModule {
    private static final String TAG = "KeyManagerSinkCollector";
    private boolean mRestrictionEnabled;
    private List<KeyManagerSink> mSinkPlugins;
    private KeyManagerSink mTranslator;
    private boolean mUnprocessLongStop;
    private int[] mUnrestrictedKeys;
    private ReverseManager reverseManager;

    public KeyManagerSinkCollector(KeyManagerEngine keyManagerEngine) throws Exception {
        super(TAG, keyManagerEngine, true);
        this.mSinkPlugins = new ArrayList();
        this.mRestrictionEnabled = false;
        this.mUnrestrictedKeys = null;
        this.mUnprocessLongStop = false;
        this.mSinkPlugins.add(new TranslatorSink(this.mEngine));
        this.mSinkPlugins.add(new EventListenerSink(this.mEngine));
        this.mSinkPlugins.add(new DirectionEventSink(this.mEngine));
        this.mSinkPlugins.add(new KtQGSink(this.mEngine));
        this.mSinkPlugins.add(new KtAndroidSink(this.mEngine));
        for (KeyManagerSink keyManagerSink : this.mSinkPlugins) {
            if (!connect(keyManagerSink)) {
                Log.e(TAG, "Connect " + getName() + " to " + keyManagerSink.getName() + " Failed");
                throw new IllegalStateException("Connect to " + keyManagerSink.getName() + " Failed");
            }
            if (keyManagerSink.getSinkPriority() == 256) {
                this.mTranslator = keyManagerSink;
            }
        }
        this.reverseManager = ReverseManager.getInstance(getContext(), new OnInitListener() {
            public void onConnectStatusChange(boolean z) {
                Log.d(KeyManagerSinkCollector.TAG, "onConnectStatusChange connected:" + z);
            }
        });
    }

    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    public boolean onKeyEvent(KeyEvent keyEvent) {
        return onKeyEventAsync(keyEvent);
    }

    /* JADX WARN: Removed duplicated region for block: B:46:0x0090 A[SYNTHETIC] */
    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    /*
        Code decompiled incorrectly, please refer to instructions dump.
    */
    public boolean push(KeyEvent keyEvent) {
        boolean z;
        List<KeyEvent> listTranslate = this.mTranslator.translate(keyEvent);
        if (listTranslate == null) {
            return true;
        }
        for (KeyEvent keyEvent2 : listTranslate) {
            if (!shouldDrop(keyEvent2)) {
                Log.d(TAG, "push: keycode = " + keyEvent2.getKeyCode() + ", keyAction = " + keyEvent2.getAction());
                if (this.mRestrictionEnabled) {
                    if (this.mUnrestrictedKeys != null) {
                        int i = 0;
                        z = false; // decompiler artifact: definite-assignment repair
                        while (true) {
                            int[] iArr = this.mUnrestrictedKeys;
                            if (i >= iArr.length) {
                                break;
                            }
                            if (iArr[i] == keyEvent2.getKeyCode()) {
                                Log.i(TAG, "onKeyEvent() : Unrestricted " + keyEvent2.getKeyCode());
                                z = true;
                                break;
                            }
                            i++;
                        }
                        if (this.mUnprocessLongStop && keyEvent2.getAction() == 524288) {
                            Log.d(TAG, "mUnprocessLongStop && QGKeyEvent.KEYACTION_LONG_STOP");
                            z = true;
                        }
                        if (!z) {
                            Log.w(TAG, "Restricted Mode. Drop this key event!!!");
                            return true;
                        }
                    } else {
                        z = false;
                        if (this.mUnprocessLongStop) {
                            Log.d(TAG, "mUnprocessLongStop && QGKeyEvent.KEYACTION_LONG_STOP");
                            z = true;
                        }
                        if (!z) {
                        }
                    }
                }
                if (keyEvent2.getAction() == 32768) {
                    this.mUnprocessLongStop = true;
                } else if (keyEvent2.getAction() == 524288) {
                    this.mUnprocessLongStop = false;
                }
                Iterator<KeyManagerPort> it = this.mSinks.iterator();
                while (true) {
                    if (it.hasNext()) {
                        KeyManagerPort next = it.next();
                        if (next.push(keyEvent2)) {
                            Log.i(TAG, QGKeyEvent.keyCodeToStr(keyEvent2.getKeyCode()) + "--" + QGKeyEvent.keyActionToStr(keyEvent2.getAction()) + " Consumed by " + next.getName());
                            break;
                        }
                    }
                }
            }
        }
        return true;
    }

    private boolean shouldDrop(KeyEvent keyEvent) {
        if (keyEvent == null) {
            return true;
        }
        AudioPolicyAdapter audioPolicyAdapter = this.mEngine.getAudioPolicyAdapter();
        int keyCode = keyEvent.getKeyCode();
        keyEvent.getAction();
        if (keyCode != 14 && keyCode != 13) {
            return false;
        }
        if (!audioPolicyAdapter.getAudioPolicy().isInCall() && !this.mEngine.isBtPhoneActive()) {
            return false;
        }
        Log.w(TAG, "Drop forward or rewind key when calling...");
        return true;
    }

    private boolean isDirectionKeyAction(KeyEvent keyEvent) {
        switch (keyEvent.getKeyCode()) {
            case 194:
            case 195:
            case 196:
            case 197:
            case 198:
            case 199:
            case 200:
                return true;
            default:
                return false;
        }
    }

    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    public boolean pushMsg(KeyManagerMessage keyManagerMessage) {
        if (keyManagerMessage.mWhat == 5) {
            this.mRestrictionEnabled = keyManagerMessage.mRestrictionEnabled;
            this.mUnrestrictedKeys = keyManagerMessage.mUnrestrictedKeys;
        }
        return super.pushMsgAsync(keyManagerMessage);
    }

    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    public void dump(FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr) {
        printWriter.println("");
        printWriter.println("KeyManagerSinkCollector state:");
        printWriter.println("    Key Restriction Enabled : " + this.mRestrictionEnabled);
        printWriter.println("    Unrestricted Keys : ");
        if (this.mUnrestrictedKeys != null) {
            for (int i = 0; i < this.mUnrestrictedKeys.length; i++) {
                printWriter.println("        " + QGKeyEvent.keyCodeToStr(this.mUnrestrictedKeys[i]));
            }
        }
        Iterator<KeyManagerSink> it = this.mSinkPlugins.iterator();
        while (it.hasNext()) {
            it.next().dump(fileDescriptor, printWriter, strArr);
        }
    }
}
