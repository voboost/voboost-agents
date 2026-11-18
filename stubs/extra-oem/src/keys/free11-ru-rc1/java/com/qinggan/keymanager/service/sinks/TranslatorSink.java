/*
 * keys free11-ru-rc1 host slice (KeyManagerService corpus 701227c1d5a3
 * free-11-russian-20260318-rc1, source pin steering-translate, corpus
 * TranslatorSink sha256
 * fd9d1f28ebc1d8226b75f7e696f394084a0ab6e066cd830ecfd73a87227eb3c6):
 * extracted VERBATIM from the A11 corpus — translate(KeyEvent),
 * mActions table, ActionFunc, pushMsg and the A11-specific
 * loadMappingCfg with the B50X product branch
 * (ro.build.product_3rdparty=="c3010h" -> mappingAll(3090, 3123),
 * else 3090->65). This is the actual A11 hook target for the steering
 * coordinator; the A9 slice stays beside it under free09-cn-603.
 * Boundary adapters (same as the A9 slice):
 *  - KeyManagerPluginLoader.load returns null on the JVM host (no
 *    /system/framework vendor plugin), so the stock mapping branch of
 *    translate() is the code under test by default and the plugin
 *    branch is driven by the test assigning the mPlugin field;
 *  - the JPGX self-import and kotlin ConstantsKt artifacts are dropped.
 * Host-slice only: the real 6.11.1 target runtime is NOT verified here.
 */
package com.qinggan.keymanager.service.sinks;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;

import com.qinggan.keymanager.service.engine.KeyManagerEngine;
import com.qinggan.keymanager.service.engine.KeyManagerMessage;
import com.qinggan.keymanager.service.engine.KeyManagerPlugin;
import com.qinggan.keymanager.service.engine.KeyManagerPluginLoader;
import com.qinggan.keymanager.service.engine.KeyManagerSink;
import com.qinggan.os.SystemProperties;
import com.qinggan.system.QGKeyEvent;
import com.qinggan.util.Log;

public class TranslatorSink extends KeyManagerSink {
    private static String B50X_PRODUCT = "c3010h";
    private static final String TAG = "TranslatorSink";
    private Map<TranslatorSink.ActionFunc, List<TranslatorSink.ActionFunc>> mActions;
    KeyManagerPlugin mPlugin;
    SharedPreferences preferences;
    private boolean qinglinkconnect;

    @Override // com.qinggan.keymanager.service.engine.KeyManagerSink, com.qinggan.keymanager.service.engine.KeyManagerModule
    public boolean onKeyEvent(KeyEvent keyEvent) {
        return false;
    }

    private class ActionFunc {
        int mAction;
        int mKeyCode;

        public ActionFunc(int i, int i2) {
            this.mKeyCode = i;
            this.mAction = i2;
        }

        public int getKeyCode() {
            return this.mKeyCode;
        }

        public int getAction() {
            return this.mAction;
        }

        public boolean equals(Object obj) {
            if (obj == null) {
                return false;
            }
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof TranslatorSink.ActionFunc)) {
                return false;
            }
            TranslatorSink.ActionFunc actionFunc = (TranslatorSink.ActionFunc) obj;
            return actionFunc.getKeyCode() == this.mKeyCode && actionFunc.getAction() == this.mAction;
        }

        public int hashCode() {
            return this.mKeyCode | this.mAction;
        }

        public String toString() {
            return QGKeyEvent.keyCodeToStr(this.mKeyCode) + "(" + QGKeyEvent.keyActionToStr(this.mAction) + ")";
        }
    }

    public TranslatorSink(KeyManagerEngine keyManagerEngine) throws Exception {
        super(TAG, keyManagerEngine, 256, 1);
        this.mPlugin = null;
        this.preferences = null;
        this.qinglinkconnect = false;
        this.mActions = new HashMap();
        this.preferences = getContext().getSharedPreferences("key_mapping", 0);
        initActions();
        loadMappingCfg();
        if (this.mPlugin == null) {
            this.mPlugin = new KeyManagerPluginLoader(getContext()).load(TAG);
        }
    }

    void initActions() {
        this.mActions.put(new TranslatorSink.ActionFunc(3, 32768), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.1
            {
                add(TranslatorSink.this.new ActionFunc(14, 32768));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(3, 524288), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.2
            {
                add(TranslatorSink.this.new ActionFunc(14, 524288));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(4, 32768), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.3
            {
                add(TranslatorSink.this.new ActionFunc(13, 32768));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(4, 524288), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.4
            {
                add(TranslatorSink.this.new ActionFunc(13, 524288));
            }
        });
    }

    private void loadMappingCfg() {
        Map<String, ?> all = this.preferences.getAll();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            mappingAll(QGKeyEvent.getKeyCodeByName(entry.getKey()), QGKeyEvent.getKeyCodeByName((String) entry.getValue()));
        }
        if (all.containsKey(QGKeyEvent.keyCodeToStr(3090))) {
            return;
        }
        String str = SystemProperties.get("ro.build.product_3rdparty", "msmnile_gvmq");
        if (B50X_PRODUCT.equals(str)) {
            mappingAll(3090, 3123);
        } else {
            mappingAll(3090, 65);
        }
        SharedPreferences.Editor editorEdit = this.preferences.edit();
        if (B50X_PRODUCT.equals(str)) {
            editorEdit.putString(QGKeyEvent.keyCodeToStr(3090), QGKeyEvent.keyCodeToStr(3123));
        } else {
            editorEdit.putString(QGKeyEvent.keyCodeToStr(3090), QGKeyEvent.keyCodeToStr(65));
        }
        editorEdit.apply();
    }

    private int getMappingKey(int i) {
        int keyCodeByName = QGKeyEvent.getKeyCodeByName(this.preferences.getString(QGKeyEvent.keyCodeToStr(i), QGKeyEvent.keyCodeToStr(i)));
        return keyCodeByName == 0 ? i : keyCodeByName;
    }

    private void mappingAll(int i, final int i2) {
        this.mActions.put(new TranslatorSink.ActionFunc(i, 4096), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.5
            {
                add(TranslatorSink.this.new ActionFunc(i2, 4096));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 65536), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.6
            {
                add(TranslatorSink.this.new ActionFunc(i2, 65536));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 8192), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.7
            {
                add(TranslatorSink.this.new ActionFunc(i2, 8192));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 16384), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.8
            {
                add(TranslatorSink.this.new ActionFunc(i2, 16384));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 262144), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.9
            {
                add(TranslatorSink.this.new ActionFunc(i2, 262144));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 131072), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.10
            {
                add(TranslatorSink.this.new ActionFunc(i2, 131072));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 32768), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.11
            {
                add(TranslatorSink.this.new ActionFunc(i2, 32768));
            }
        });
        this.mActions.put(new TranslatorSink.ActionFunc(i, 524288), new ArrayList<TranslatorSink.ActionFunc>() { // from class: com.qinggan.keymanager.service.sinks.TranslatorSink.12
            {
                add(TranslatorSink.this.new ActionFunc(i2, 524288));
            }
        });
    }

    @Override // com.qinggan.keymanager.service.engine.KeyManagerSink
    public List<KeyEvent> translate(KeyEvent keyEvent) {
        List<KeyEvent> listTranslate;
        KeyManagerPlugin keyManagerPlugin = this.mPlugin;
        if (keyManagerPlugin != null && (listTranslate = keyManagerPlugin.translate(keyEvent)) != null) {
            Log.i(TAG, "translate() : Translated by Plugin " + this.mPlugin.getName());
            Log.i(TAG, "translate() : Translate from keyCode " + QGKeyEvent.keyCodeToStr(keyEvent.getKeyCode()) + ", action " + QGKeyEvent.keyActionToStr(keyEvent.getAction()) + "  To : ");
            for (KeyEvent keyEvent2 : listTranslate) {
                Log.i(TAG, "     keyCode " + QGKeyEvent.keyCodeToStr(keyEvent2.getKeyCode()) + ", action " + QGKeyEvent.keyActionToStr(keyEvent2.getAction()));
            }
            return listTranslate;
        }
        ArrayList arrayList = new ArrayList();
        List<TranslatorSink.ActionFunc> list = this.mActions.get(new TranslatorSink.ActionFunc(keyEvent.getKeyCode(), keyEvent.getAction()));
        if (list != null) {
            for (TranslatorSink.ActionFunc actionFunc : list) {
                arrayList.add(new QGKeyEvent(actionFunc.getKeyCode(), actionFunc.getAction()));
            }
        } else {
            arrayList.add(keyEvent);
        }
        return arrayList;
    }

    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    public boolean pushMsg(KeyManagerMessage keyManagerMessage) {
        Bundle bundle;
        if (keyManagerMessage.mWhat == 16 && (bundle = keyManagerMessage.data) != null) {
            int i = bundle.getInt("from");
            int i2 = bundle.getInt("to");
            SharedPreferences.Editor editorEdit = this.preferences.edit();
            Log.d(TAG, "qinglinkconnect =" + this.qinglinkconnect);
            if (this.qinglinkconnect && i2 == 3122) {
                editorEdit.putString(QGKeyEvent.keyCodeToStr(i), QGKeyEvent.keyCodeToStr(3090));
                mappingAll(3090, 3090);
                Log.d(TAG, "change KEYCODE_WECHAT to KEYCODE_SWC_USER_DEFINE");
            } else {
                editorEdit.putString(QGKeyEvent.keyCodeToStr(i), QGKeyEvent.keyCodeToStr(i2));
                mappingAll(i, i2);
            }
            editorEdit.apply();
        }
        return true;
    }

    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    public void dump(FileDescriptor fileDescriptor, PrintWriter printWriter, String[] strArr) {
        printWriter.println("TranslatorSink:");
        for (Map.Entry<TranslatorSink.ActionFunc, List<TranslatorSink.ActionFunc>> entry : this.mActions.entrySet()) {
            printWriter.println(entry.getKey().toString() + "-->" + entry.getValue());
        }
    }
}
