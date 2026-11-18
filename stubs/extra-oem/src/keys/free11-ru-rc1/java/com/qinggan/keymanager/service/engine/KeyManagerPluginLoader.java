package com.qinggan.keymanager.service.engine;

import android.content.Context;

import com.qinggan.util.Log;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pin
 * steering-translate): boundary adapter for
 * com.qinggan.keymanager.service.engine.KeyManagerPluginLoader. The
 * corpus loader scans /system/framework/KMP_<tag>_<proj>.jar and
 * PathClassLoader-loads a vendor plugin; on the JVM host no vendor jar
 * exists, so load() keeps its exact signature but returns null — the
 * VERBATIM corpus contract (TranslatorSink constructor: mPlugin stays
 * null unless a plugin loads) and thereby the stock mapping branch of
 * translate() stays the code under test. The PathClassLoader discovery
 * bodies are the only omitted surface.
 */
public class KeyManagerPluginLoader {

    private final Context mContext;
    private final String TAG = "KeyManagerPluginLoader";

    public KeyManagerPluginLoader(Context context) {
        this.mContext = context;
    }

    public KeyManagerPlugin load(String tag) {
        Log.i(TAG, "Finding Plugin KMP_" + tag + " (JVM boundary: no vendor plugin)");
        return null;
    }
}
