package com.qinggan.tbox;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;

/*
 * tbox fixture (chain: settings-tbox-reboot) of the locked ITBoxService
 * AIDL surface from Setting-93ecb87389b6-free-09-chinese-20260106-6.0.3
 * (source pin tbox). The tbox reboot wire touches exactly these members:
 * registerListener(String, ITBoxListener), unregisterListener(String,
 * ITBoxListener), rebootTBox() (void request), isTBoxConnected(),
 * getTBoxCallStatus(), getUpgradeStatus().
 *
 * Boundary adapter (listed per the chain lock): like ITBoxListener, the
 * native wire Stub/asInterface pair is reduced to a local identity cast —
 * the "test Binder" of the plan row. Every other corpus getter of the
 * decompiled interface is omitted: the chain never calls it, and the
 * production facade resolves only the members above.
 */
public interface ITBoxService extends IInterface {
    int getTBoxCallStatus() throws RemoteException;

    int getUpgradeStatus() throws RemoteException;

    boolean isTBoxConnected() throws RemoteException;

    void rebootTBox() throws RemoteException;

    boolean registerListener(String str, ITBoxListener iTBoxListener) throws RemoteException;

    boolean unregisterListener(String str, ITBoxListener iTBoxListener) throws RemoteException;

    /** Boundary adapter: identity-cast asInterface of the AIDL corpus. */
    abstract class Stub extends Binder implements ITBoxService {
        public static ITBoxService asInterface(IBinder binder) {
            if (binder == null) return null;
            return (ITBoxService) binder;
        }

        @Override
        public IBinder asBinder() {
            return this;
        }
    }
}
