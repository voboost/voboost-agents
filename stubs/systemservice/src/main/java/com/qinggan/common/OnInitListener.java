package com.qinggan.common;

/** Connection callback used by process-local service manager initialization. */
public interface OnInitListener {
    void onConnectStatusChange(boolean connected);
}
