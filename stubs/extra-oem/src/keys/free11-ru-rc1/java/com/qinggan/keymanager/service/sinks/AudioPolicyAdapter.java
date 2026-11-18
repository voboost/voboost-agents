package com.qinggan.keymanager.service.sinks;

import com.qinggan.audiopolicy.AudioPolicyManager;
import com.qinggan.keymanager.service.engine.KeyManagerEngine;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-collect): boundary adapter for the corpus
 * com.qinggan.keymanager.service.sinks.AudioPolicyAdapter. The chain
 * touches only the factory identity (KeyManagerEngine's constructor
 * calls AudioPolicyAdapter.getInstance(this)) and the
 * getAudioPolicy().isInCall() read inside KeyManagerSinkCollector
 * .shouldDrop. The corpus register/unregister listener plumbing toward
 * the native daemon stays off-chain and is replaced by the scriptable
 * boundary AudioPolicyManager (its own header).
 */
public class AudioPolicyAdapter {

    private static final Object LOCK = new Object();
    private static AudioPolicyAdapter instance;

    private final AudioPolicyManager audioPolicyManager;

    private AudioPolicyAdapter(KeyManagerEngine engine) {
        this.audioPolicyManager = new AudioPolicyManager();
    }

    public static AudioPolicyAdapter getInstance(KeyManagerEngine engine) {
        synchronized (LOCK) {
            if (instance == null) instance = new AudioPolicyAdapter(engine);
            return instance;
        }
    }

    public AudioPolicyManager getAudioPolicy() {
        return audioPolicyManager;
    }

    public static void resetForTest() {
        synchronized (LOCK) {
            instance = null;
        }
    }
}
