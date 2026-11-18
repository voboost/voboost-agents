package com.qinggan.os;

import java.util.HashMap;
import java.util.Map;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-collect): the OEM com.qinggan.os.SystemProperties wrapper the
 * engine reads (KeyManagerEngine: ro.qg.key_vendor,
 * ro.qg.mode_audio_source, sys.qg.bt_phone_active). Boundary adapter: the
 * corpus delegates to the native property area; on the JVM host the test
 * scripts the values through a plain registry (no android.os fallback —
 * the KeyManagerService reads vendor area properties Robolectric does
 * not model).
 */
public class SystemProperties {

    private static final Map<String, String> SCRIPT = new HashMap<>();

    private SystemProperties() {}

    public static void putForTest(String key, String value) {
        if (value == null) SCRIPT.remove(key);
        else SCRIPT.put(key, value);
    }

    public static void clearForTest() {
        SCRIPT.clear();
    }

    public static String get(String key) {
        return SCRIPT.get(key);
    }

    public static boolean getBoolean(String key, boolean def) {
        String value = SCRIPT.get(key);
        return value == null ? def : Boolean.parseBoolean(value);
    }
}
