package com.qinggan.app.qgime;

/**
 * Stage-062 (059b) DEX-verified holder {@code com.qinggan.app.qgime.KeyRecord}
 * (top-level class in the A09 dex): the default-key records of
 * {@link SkbTemplate} — {@code keyId:I} + {@code softKey:SoftKey}
 * (artifacts-task-062, addDefaultKey/getDefaultKey bytecode).
 */
public class KeyRecord {
    public int keyId;
    public SoftKey softKey;

    public KeyRecord() {}
}
