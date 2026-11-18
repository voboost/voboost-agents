package com.qinggan.system;

import android.os.Binder;
import android.os.IInterface;

/*
 * keys free09-cn-603 slice: degenerate boundary adapter for the corpus
 * com.qinggan.system.IDirectionEventListener referenced only as a typed
 * field of KeyManagerMessage (direction routing is off-chain for the
 * steering pins). Interface + inert Stub shape preserved.
 */
public interface IDirectionEventListener extends IInterface {

    void onDirectionEvent(int code, int action);

    abstract class Stub extends Binder implements IDirectionEventListener {
        public static IDirectionEventListener asInterface(android.os.IBinder binder) {
            return binder == null ? null : (IDirectionEventListener) binder;
        }

        @Override
        public android.os.IBinder asBinder() {
            return this;
        }
    }
}
