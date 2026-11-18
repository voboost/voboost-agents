package com.qinggan.audiopolicy;

public final class AudioPolicyInfo {
    private final String packageName;

    public AudioPolicyInfo(String packageName) {
        this.packageName = packageName;
    }

    public String getPackageName() {
        return packageName;
    }
}
