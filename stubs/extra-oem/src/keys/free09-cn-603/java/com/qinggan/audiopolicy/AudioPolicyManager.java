package com.qinggan.audiopolicy;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-collect): boundary adapter for the corpus
 * com.qinggan.audiopolicy.AudioPolicyManager. The real manager binds
 * the native audio policy daemon; the collector's shouldDrop guard
 * reads only isInCall() through it, so the JVM host keeps that one
 * observable scriptable and leaves every other corpus surface absent
 * (no guessed policy state).
 */
public class AudioPolicyManager {

    private static volatile boolean inCallScript;

    public static void setInCallForTest(boolean inCall) {
        inCallScript = inCall;
    }

    public boolean isInCall() {
        return inCallScript;
    }
}
