package com.qinggan.keymanager.service.sinks;

/** Minimal exact-signature fixture for the legacy oriented-key sink. */
public class EventListenerSink {
    private final AudioPolicyAdapter mAudioPolicy;

    public EventListenerSink(AudioPolicyAdapter audioPolicy) {
        mAudioPolicy = audioPolicy;
    }

    public String handleOrientedKey(int keyCode, int phase) {
        String running = mAudioPolicy.getRunningMedia();
        return running != null ? running : mAudioPolicy.getmTopPackageName();
    }
}
