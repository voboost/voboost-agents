/*
 * keys free09-cn-603 slice: com.qinggan.keymanager.service.engine
 * .KeyManagerMessage VERBATIM from the chain-locked KeyManagerService
 * corpus (the typed message the collector's pushMsg restriction path
 * reads: mWhat==5 sets mRestrictionEnabled/mUnrestrictedKeys). Only the
 * JADX self-import artifact is dropped; every field keeps its exact
 * corpus type (AreaFocusModel/IDirectionEventListener/
 * IKeyManagerCallback are the boundary adapters of this slice).
 */

package com.qinggan.keymanager.service.engine;

import android.os.Bundle;
import android.os.IBinder;

import com.qinggan.system.AreaFocusModel;
import com.qinggan.system.IDirectionEventListener;
import com.qinggan.system.IKeyManagerCallback;
import com.qinggan.system.QGKeyEvent;

public class KeyManagerMessage {
    public AreaFocusModel areaFocus;
    public int areaId;
    public Bundle data;
    public IDirectionEventListener directionEventListener;
    public boolean focusAsSystem;
    public QGKeyEvent keyEvent;
    public String mCallingPackageName;
    public int mFlags;
    public IBinder mIBinder;
    public IKeyManagerCallback mIKeyManagerCallback;
    public int mKeyCode;
    public int mPriority;
    public boolean mRestrictionEnabled;
    public int[] mUnrestrictedKeys;
    public int mWhat;
    public int[] nextAreaIds;

    public String toString() {
        return "KeyManagerMessage{mWhat=" + this.mWhat + ", mCallingPackageName='" + this.mCallingPackageName + "', areaFocus=" + this.areaFocus + ", areaId=" + this.areaId + ", focusAsSystem=" + this.focusAsSystem + '}';
    }
}
