package com.qinggan.util;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus
 * 93ecb…c44016601297-free-09-chinese-20260106-6.0.3, source pin
 * steering-translate/steering-collect): boundary adapter for the OEM
 * com.qinggan.util.Log wrappers. The corpus bodies route to the native
 * logd; on the JVM host every level prints to System.out and init()
 * (Log.init("KeyManagerService") in KeyManagerPlugin) is inert, so the
 * chain译文/collector bodies keep their exact call sites without a
 * native logging dependency.
 */
public class Log {

    private Log() {}

    public static void init(String tag) {}

    public static void v(String tag, String msg) {
        System.out.println("V/" + tag + ": " + msg);
    }

    public static void d(String tag, String msg) {
        System.out.println("D/" + tag + ": " + msg);
    }

    public static void i(String tag, String msg) {
        System.out.println("I/" + tag + ": " + msg);
    }

    public static void w(String tag, String msg) {
        System.out.println("W/" + tag + ": " + msg);
    }

    public static void e(String tag, String msg) {
        System.out.println("E/" + tag + ": " + msg);
    }
}
