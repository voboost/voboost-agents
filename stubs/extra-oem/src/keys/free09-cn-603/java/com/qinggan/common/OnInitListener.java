package com.qinggan.common;

/*
 * keys free09-cn-603 slice: the com.qinggan.common.OnInitListener
 * callback interface of the KeyManagerService corpus (used by the
 * ReverseManager/audiopolicy wiring inside KeyManagerSinkCollector and
 * AudioPolicyAdapter). Shape preserved verbatim; behavior lives in the
 * adapters that implement it.
 */
public interface OnInitListener {

    void onConnectStatusChange(boolean connected);
}
