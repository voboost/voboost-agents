package com.qinggan.system;

import android.content.Context;

import com.qinggan.common.OnInitListener;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-collect): boundary adapter for the corpus
 * com.qinggan.system.ReverseManager whose KeyManagerSinkCollector
 * constructor wires (ReverseManager.getInstance(getContext(),
 * onConnectStatusChange)). The corpus manager binds the native reverse
 * gear service; on the JVM host the singleton keeps the exact factory
 * signature and merely records the listener, never invoking it.
 */
public class ReverseManager {

    private static ReverseManager instance;
    private static OnInitListener lastListener;

    public static ReverseManager getInstance(Context context, OnInitListener listener) {
        if (instance == null) instance = new ReverseManager();
        lastListener = listener;
        return instance;
    }

    public static OnInitListener recordedListenerForTest() {
        return lastListener;
    }

    public static void resetForTest() {
        instance = null;
        lastListener = null;
    }

    private ReverseManager() {}
}
