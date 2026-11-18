package com.qinggan.tbox;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;

/*
 * tbox fixture (chain: settings-tbox-reboot) of the locked ITBoxListener
 * AIDL surface from Setting-93ecb87389b6-free-09-chinese-20260106-6.0.3
 * (source pin tbox, sha256 f54fbeb17343485734fd5337c23a4aa47bca2ed5658f8b
 * efc5c9e91d0978b980d).
 *
 * Boundary adapters (JVM/Robolectric lane, the chain lock requires them
 * listed): the decompiled classes2.dex AIDL implementation is reduced to
 * the exact interface the locked TBoxManager body dispatches over plus a
 * local Stub whose asInterface does a plain Binder identity cast — the
 * real wire marshalling is native; on the JVM lane a local Binder runs
 * onTransact synchronously in the caller thread, which is exactly the
 * "test Binder" transport the plan row pins. No physical connectivity
 * module is contacted.
 */
public interface ITBoxListener extends IInterface {
    void on5GSwitchResponse(int i) throws RemoteException;

    void onCallStateChanged(int i, int i2) throws RemoteException;

    void onNetworkSignalStrengthChanged(int i) throws RemoteException;

    void onNetworkStateChanged(int i, int i2, String str) throws RemoteException;

    void onRebootResponse(boolean z) throws RemoteException;

    void onTBoxConnectedStateChanged(boolean z) throws RemoteException;

    void onTransferLogStateChanged(int i, int i2) throws RemoteException;

    void onUpgradeStateChanged(int i, int i2) throws RemoteException;

    /** Boundary adapter: the AIDL Stub/asInterface pair of the corpus. */
    abstract class Stub extends Binder implements ITBoxListener {
        public static ITBoxListener asInterface(IBinder binder) {
            if (binder == null) return null;
            return (ITBoxListener) binder;
        }

        @Override
        public IBinder asBinder() {
            return this;
        }
    }
}
