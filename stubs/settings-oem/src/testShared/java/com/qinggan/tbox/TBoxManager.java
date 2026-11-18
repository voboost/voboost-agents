package com.qinggan.tbox;

import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.RemoteException;
import android.util.Log;

import com.qinggan.os.ServiceManager;

/*
 * tbox fixture (chain: settings-tbox-reboot) of the locked TBoxManager from
 * Setting-93ecb87389b6-free-09-chinese-20260106-6.0.3 (source pin tbox,
 * sha256 f54fbeb17343485734fd5337c23a4aa47bca2ed5658f8bef5c9e91d0978b98
 * 0d). Test-owned exact A09 OEM shape, placed in testShared (not a profile
 * slice) because the oemSliceTest chain tests compile for EVERY profile.
 * The production facade resolves the EXACT stock contract on this
 * class: registerListener(TBoxListener) (source line 383), unregister-
 * Listener(TBoxListener) (source line 404), rebootTBox() (source line 948)
 * with their VERBATIM bodies, the onRebootResponse dispatch (source line
 * 199), isTBoxConnected()/getTBoxCallStatus(), static get(Context), the
 * CopyOnWriteArrayList mListeners and the volatile mService/mServiceBinder
 * fields read reflectively.
 *
 * Boundary adapters (JVM/Robolectric lane, listed because the chain lock
 * notes "extraction must preserve body and list boundary adapters"):
 *  - com.qinggan.os.ServiceManager.getService is the same reflection shim
 *    reduced to a test registry (see its own header); connectService keeps
 *    the VERBATIM binder lookup + startService retry path;
 *  - the ObtainServiceThread poll loop of the corpus is reduced to a
 *    bounded 10-attempt rely retry with the same connectService() body
 *    per attempt — the JVM lane may not spin a native service poller;
 *  - the ITBoxListener.Stub anonymous dispatch keeps the VERBATIM
 *    per-listener iteration of mListeners (including the onRebootResponse
 *    body at source line 199-203).
 */
public class TBoxManager {
    public static final String FN_HW_VERSION = "hwVersion";
    public static final String FN_ICCID = "ICCID";
    public static final String FN_IMEI = "imei";
    public static final String FN_IMSI = "IMSI";
    public static final String FN_KERNEL_VERSION = "kernelVersion";
    public static final String FN_MCU_VERSION = "mcuVersion";
    public static final String FN_MPU_VERSION = "mpuVersion";
    public static final String FN_MSISDN = "msisdn";
    public static final String FN_MSN = "serial number";
    public static final String FN_PDSN = "PDSN";
    public static final String FN_VIN = "vin";
    public static final String SERVICE_NAME = "dls_tbox_service";
    public static final int TBOX_CALL_STATE_UNKNOWN = 255;
    public static final int TBOX_LOG_IDLE = 0;
    public static final int TBOX_UPGRADE_IDLE = 0;
    private static final String TAG = "TBoxManager";
    private static final String TBOX_SERVICE_CLASS_NAME = "com.qinggan.tbox.service.TBoxService";
    private static final String TBOX_SERVICE_PACKAGE_NAME = "com.qinggan.tbox.service";

    public interface OnInitListener {
        void onResult(boolean z);
    }

    private static TBoxManager sTBoxManager;
    private Context mContext;
    private volatile ITBoxService mService;
    private volatile IBinder mServiceBinder = null;
    private HashMap<Context, OnInitListener> mConnectCallbacklist = new HashMap<>();
    private final List<TBoxListener> mListeners = new CopyOnWriteArrayList();
    private boolean mIsConnected = false;
    private ObtainServiceThread mObtainServiceThread = null;

    IBinder.DeathRecipient mDeathRecipient =
            new IBinder.DeathRecipient() {
                @Override
                public void binderDied() {
                    TBoxManager.this.mService = null;
                    TBoxManager.this.mIsConnected = false;
                    TBoxManager.this.connectService();
                    Log.d(TAG, "TBoxService is recreate !");
                }
            };

    private ITBoxListener.Stub mTBoxListener =
            new ITBoxListener.Stub() {
                @Override
                public void onNetworkStateChanged(int i, int i2, String str) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onNetworkStateChanged(i, i2, str);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void onTBoxConnectedStateChanged(boolean z) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onTBoxConnectedStateChanged(z);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void onTransferLogStateChanged(int i, int i2) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onTransferLogStateChanged(i, i2);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void onRebootResponse(boolean z) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onRebootResponse(z);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void onCallStateChanged(int i, int i2) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onCallStateChanged(i, i2);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void onUpgradeStateChanged(int i, int i2) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onUpgradeStateChanged(i, i2);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void on5GSwitchResponse(int i) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.on5GSwitchResponse(i);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }

                @Override
                public void onNetworkSignalStrengthChanged(int i) {
                    for (TBoxListener tBoxListener : TBoxManager.this.mListeners) {
                        if (tBoxListener != null) {
                            try {
                                tBoxListener.onNetworkSignalStrengthChanged(i);
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }
            };

    private TBoxManager(Context context, OnInitListener onInitListener) {
        this.mContext = context;
        if (onInitListener != null) {
            this.mConnectCallbacklist.put(context, onInitListener);
        }
        connectService();
    }

    public static synchronized TBoxManager get(Context context) {
        return get(context, null);
    }

    public static synchronized TBoxManager get(Context context, OnInitListener onInitListener) {
        if (sTBoxManager == null) {
            sTBoxManager = new TBoxManager(context.getApplicationContext(), onInitListener);
        }
        return sTBoxManager;
    }

    /* Test boundary: the corpus keeps one singleton per process; the JVM
     * lane must reset it between tests. */
    public static synchronized void resetForTest() {
        sTBoxManager = null;
    }

    /* Boundary adapter: the corpus ObtainServiceThread spins an unbounded
     * native poll loop; the JVM lane keeps a bounded rely retry. */
    private class ObtainServiceThread extends Thread {
        @Override
        public void run() {
            for (int attempt = 0; attempt < 10; attempt++) {
                try {
                    Thread.sleep(10L);
                } catch (InterruptedException e) {
                    return;
                }
                TBoxManager.this.connectService();
                if (TBoxManager.this.mService != null) {
                    return;
                }
            }
        }
    }

    public synchronized void connectService() {
        this.mServiceBinder = ServiceManager.getService(SERVICE_NAME);
        if (this.mServiceBinder == null) {
            if (this.mContext == null) {
                Log.e(TAG, "Context is null!!!");
                return;
            }
            Intent intent = new Intent();
            intent.setClassName(TBOX_SERVICE_PACKAGE_NAME, TBOX_SERVICE_CLASS_NAME);
            this.mContext.startService(intent);
            if (this.mObtainServiceThread == null) {
                ObtainServiceThread obtainServiceThread = new ObtainServiceThread();
                this.mObtainServiceThread = obtainServiceThread;
                obtainServiceThread.start();
            } else if (!this.mObtainServiceThread.isAlive()) {
                this.mObtainServiceThread = null;
                ObtainServiceThread obtainServiceThread2 = new ObtainServiceThread();
                this.mObtainServiceThread = obtainServiceThread2;
                obtainServiceThread2.start();
            }
            return;
        }
        this.mIsConnected = true;
        this.mService = ITBoxService.Stub.asInterface(this.mServiceBinder);
        try {
            this.mServiceBinder.linkToDeath(this.mDeathRecipient, 0);
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    private boolean isServiceAvailable() {
        return this.mServiceBinder != null && this.mServiceBinder.isBinderAlive();
    }

    /** VERBATIM body (source lines 383-399). */
    public boolean registerListener(TBoxListener tBoxListener) {
        if (tBoxListener == null) {
            return false;
        }
        this.mListeners.add(tBoxListener);
        if (this.mListeners.size() != 1) {
            return false;
        }
        try {
            if (isServiceAvailable()) {
                Log.d(TAG, "registerListener:" + tBoxListener);
                return this.mService.registerListener(this.mContext.getPackageName(),
                        this.mTBoxListener);
            }
            connectService();
            return false;
        } catch (Exception e) {
            Log.e(TAG, "registerListener error:" + e.toString());
            return false;
        }
    }

    /** VERBATIM body (source lines 404-420). */
    public boolean unregisterListener(TBoxListener tBoxListener) {
        if (tBoxListener == null) {
            return false;
        }
        this.mListeners.remove(tBoxListener);
        this.mConnectCallbacklist.remove(this.mContext);
        if (!this.mListeners.isEmpty()) {
            return false;
        }
        try {
            if (isServiceAvailable()) {
                return this.mService.unregisterListener(this.mContext.getPackageName(),
                        this.mTBoxListener);
            }
            connectService();
            return false;
        } catch (Exception e) {
            Log.e(TAG, "unregisterListener error:" + e.toString());
            return false;
        }
    }

    /** VERBATIM body (source lines 948-957). */
    public void rebootTBox() {
        try {
            if (isServiceAvailable()) {
                this.mService.rebootTBox();
            } else {
                connectService();
            }
        } catch (Exception e) {
            Log.e(TAG, "rebootTBox error:" + e.toString());
        }
    }

    /** VERBATIM body of the corpus availability getter. */
    public boolean isTBoxConnected() {
        try {
            if (isServiceAvailable()) {
                return this.mService.isTBoxConnected();
            }
            connectService();
            return false;
        } catch (Exception e) {
            Log.e(TAG, "isTBoxConnected error:" + e.toString());
            return false;
        }
    }

    /** VERBATIM body of the corpus call-status getter. */
    public int getTBoxCallStatus() {
        try {
            if (isServiceAvailable()) {
                return this.mService.getTBoxCallStatus();
            }
            connectService();
            return TBOX_CALL_STATE_UNKNOWN;
        } catch (Exception e) {
            Log.e(TAG, "getTBoxCallStatus error:" + e.toString());
            return TBOX_CALL_STATE_UNKNOWN;
        }
    }
}
