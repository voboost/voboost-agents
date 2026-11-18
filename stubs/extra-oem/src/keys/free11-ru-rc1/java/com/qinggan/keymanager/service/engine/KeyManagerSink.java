/*
 * keys free09-cn-603 slice: com.qinggan.keymanager.service.engine
 * .KeyManagerSink VERBATIM (the TranslatorSink superclass: priority 256
 * marks the translator inside KeyManagerSinkCollector, and the default
 * translate(List-of-itself) is the shape the production hook replaces).
 * Only the JADX self-import artifact is dropped.
 */

package com.qinggan.keymanager.service.engine;

import java.util.ArrayList;
import java.util.List;

import android.view.KeyEvent;

public abstract class KeyManagerSink extends KeyManagerModule {
    public static final int PLUGIN_DP_ALWAYS = 1;
    public static final int PLUGIN_DP_TEST_CAP = 2;
    public static final int PLUGIN_PR_ANDROID = 16;
    public static final int PLUGIN_PR_CAPTURE = 128;
    public static final int PLUGIN_PR_DEFAULT = 32;
    public static final int PLUGIN_PR_LISTENER = 64;
    public static final int PLUGIN_PR_TRANSLATOR = 256;
    int mDependence;
    int mPriority;

    @Override // com.qinggan.keymanager.service.engine.KeyManagerModule
    public abstract boolean onKeyEvent(KeyEvent keyEvent);

    public KeyManagerSink(String str, KeyManagerEngine keyManagerEngine, int i, int i2) throws Exception {
        super(str, keyManagerEngine);
        setKeyManagerSink(i, i2);
    }

    private void setKeyManagerSink(int i, int i2) {
        this.mPriority = i;
        this.mDependence = i2;
    }

    public String getSinkName() {
        return getName();
    }

    public int getSinkPriority() {
        return this.mPriority;
    }

    public int getDependence() {
        return this.mDependence;
    }

    public List<KeyEvent> translate(KeyEvent keyEvent) {
        ArrayList arrayList = new ArrayList();
        arrayList.add(keyEvent);
        return arrayList;
    }
}
