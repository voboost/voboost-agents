package com.qinggan.system;

import android.os.Binder;
import android.os.IInterface;

/*
 * keys free09-cn-603 slice: degenerate boundary adapter for the corpus
 * com.qinggan.system.IKeyManagerCallback referenced only as a typed
 * field of KeyManagerMessage (listener registration is off-chain for
 * the steering pins). Interface + inert Stub shape preserved.
 */
public interface IKeyManagerCallback extends IInterface {

    void onKeyEvent(android.view.KeyEvent event);

    abstract class Stub extends Binder implements IKeyManagerCallback {
        public static IKeyManagerCallback asInterface(android.os.IBinder binder) {
            return binder == null ? null : (IKeyManagerCallback) binder;
        }

        @Override
        public android.os.IBinder asBinder() {
            return this;
        }
    }
}
