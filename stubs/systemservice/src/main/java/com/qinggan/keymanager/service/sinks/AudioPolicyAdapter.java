package com.qinggan.keymanager.service.sinks;

/** Minimal exact-name fixture for the KeyManagerService audio-policy seam. */
public class AudioPolicyAdapter {
    private String runningMedia;
    private String topPackageName;
    private boolean inCall;

    public String getRunningMedia() {
        return runningMedia;
    }

    public String getmTopPackageName() {
        return topPackageName;
    }

    public boolean isInCall() {
        return inCall;
    }

    public void setRunningMedia(String packageName) {
        runningMedia = packageName;
    }

    public void setTopPackageName(String packageName) {
        topPackageName = packageName;
    }

    public void setInCall(boolean value) {
        inCall = value;
    }
}
