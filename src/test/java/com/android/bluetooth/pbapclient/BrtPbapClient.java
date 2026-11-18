package com.android.bluetooth.pbapclient;

import android.bluetooth.BluetoothCallLog;
import android.bluetooth.BluetoothContact;

public final class BrtPbapClient {
    private BluetoothContact contact;
    private BluetoothCallLog call;

    private String converter(String raw) {
        return "stock";
    }

    private void contact(int a, int b, String n, int c, String number, String raw, byte[] photo) {}

    private void call(int a, int b, String n, String number, String time, String raw) {}
}
