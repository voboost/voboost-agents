package com.qinggan.os;

import java.util.HashMap;
import java.util.Map;

/*
 * keys free11-ru-rc1 host slice (KeyManagerService corpus 701227c1d5a3,
 * source pin steering-collect/steering-translate): same OEM
 * com.qinggan.os.SystemProperties wrapper contract as the A9 slice —
 * the engine reads ro.qg.key_vendor / ro.qg.mode_audio_source /
 * sys.qg.bt_phone_active, and the A11 TranslatorSink additionally reads
 * ro.build.product_3rdparty for its B50X mapping branch. Boundary
 * adapter: the corpus delegates to the native property area; on the JVM
 * host the test scripts the values through a plain registry (no
 * android.os fallback — the KeyManagerService reads vendor area
 * properties Robolectric does not model).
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

    public static String get(String key, String def) {
        String value = SCRIPT.get(key);
        return value == null ? def : value;
    }

    public static String get(String key) {
        return SCRIPT.get(key);
    }

    public static boolean getBoolean(String key, boolean def) {
        String value = SCRIPT.get(key);
        return value == null ? def : Boolean.parseBoolean(value);
    }
}
