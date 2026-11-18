package com.qinggan.os;

import android.os.IBinder;

/*
 * tbox fixture (chain: settings-tbox-reboot) of the qinggan ServiceManager
 * reflection shim from Setting-93ecb87389b6-free-09-chinese-20260106-6.0.3
 * (source pin tbox uses it through TBoxManager.connectService).
 *
 * Boundary adapter (listed per the chain lock): the corpus reflectively
 * calls the hidden android.os.ServiceManager.getService(String); that
 * class is absent from the public SDK jar, so the extraction keeps the
 * same public surface but resolves through the test service registry
 * below — the JVM lane never consults the native servicemanager.
 */
public class ServiceManager {
    private static IBinder sTestService;

    /** Test boundary: the binder TBoxManager.connectService resolves. */
    public static void putTestService(IBinder binder) {
        sTestService = binder;
    }

    public static IBinder getService(String str) {
        return sTestService;
    }
}
