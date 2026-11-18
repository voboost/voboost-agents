/*
 * keys free09-cn-603 slice: com.qinggan.keymanager.service.engine
 * .KeyManagerPlugin VERBATIM (the reflective plugin wrapper whose
 * translate() result the VERBATIM TranslatorSink.translate prefers —
 * the null/empty/multiple-list negative lane drives exactly this
 * branch). Only the JADX self-import artifact is dropped.
 */

package com.qinggan.keymanager.service.engine;

import java.lang.reflect.Method;
import java.util.List;

import android.view.KeyEvent;

import com.qinggan.util.Log;

public class KeyManagerPlugin {
    private String TAG;
    private Class mClass;
    private Object mObj;
    private Method mOnKeyEvent;
    private Method mTranslateKeyEvent;

    public KeyManagerPlugin(String str, Class cls, Object obj) {
        TAG = "KeyManagerPlugin";
        TAG = str;
        this.mClass = cls;
        this.mObj = obj;
        Log.init("KeyManagerService");
    }

    public String getName() {
        return TAG;
    }

    public boolean onKeyEvent(KeyEvent keyEvent) {
        if (this.mOnKeyEvent == null) {
            try {
                this.mOnKeyEvent = this.mClass.getMethod("onKeyEvent", KeyEvent.class);
            } catch (NoSuchMethodException e) {
                Log.e(TAG, "onKeyEvent() Exception : " + e);
                return false;
            }
        }
        try {
            return ((Boolean) this.mOnKeyEvent.invoke(this.mObj, keyEvent)).booleanValue();
        } catch (Exception e2) {
            Log.e(TAG, "onKeyEvent() Exception : " + e2);
            return false;
        }
    }

    public List<KeyEvent> translate(KeyEvent keyEvent) {
        if (this.mTranslateKeyEvent == null) {
            try {
                this.mTranslateKeyEvent = this.mClass.getMethod("translate", KeyEvent.class);
            } catch (NoSuchMethodException e) {
                Log.e(TAG, "translate() Exception : " + e);
                return null;
            }
        }
        try {
            return (List) this.mTranslateKeyEvent.invoke(this.mObj, keyEvent);
        } catch (Exception e2) {
            Log.e(TAG, "translate() Exception : " + e2);
            return null;
        }
    }
}
