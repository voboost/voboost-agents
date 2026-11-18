package com.qinggan.tbox;

import android.os.RemoteException;

/*
 * tbox fixture (chain: settings-tbox-reboot) of the locked TBoxListener
 * from Setting-93ecb87389b6-free-09-chinese-20260106-6.0.3 (source pin
 * tbox): the concrete OEM listener class an agent subclasses, with the
 * exact empty public bodies of the decompiled source (lines 5-31). The
 * agent's runtime listener overrides onRebootResponse/onTBoxConnected-
 * StateChanged/onTransferLogStateChanged; the facade pins this concrete
 * (non-abstract, non-interface) shape requirement.
 */
public class TBoxListener extends ITBoxListener.Stub {
    public void on5GSwitchResponse(int i) throws RemoteException {
    }

    @Override
    public void onCallStateChanged(int i, int i2) throws RemoteException {
    }

    @Override
    public void onNetworkSignalStrengthChanged(int i) throws RemoteException {
    }

    public void onNetworkStateChanged(int i, int i2, String str) throws RemoteException {
    }

    public void onRebootResponse(boolean z) throws RemoteException {
    }

    public void onTBoxConnectedStateChanged(boolean z) throws RemoteException {
    }

    public void onTransferLogStateChanged(int i, int i2) throws RemoteException {
    }

    public void onUpgradeStateChanged(int i, int i2) throws RemoteException {
    }
}
