package com.qinggan.keymanager.service.engine;

import android.content.Context;

import com.qinggan.keymanager.service.sinks.AudioPolicyAdapter;
import com.qinggan.os.SystemProperties;
import com.qinggan.util.Log;

/*
 * keys free09-cn-603 slice (KeyManagerService corpus, source pins
 * steering-translate/steering-collect): boundary extract of
 * com.qinggan.keymanager.service.engine.KeyManagerEngine. The chain
 * touches exactly: the constructor's property read
 * (SystemProperties.get("ro.qg.key_vendor")), loadAudioSource()
 * (SystemProperties.get("ro.qg.mode_audio_source")), the
 * AudioPolicyAdapter.getInstance(this) wiring, getContext() (the
 * TranslatorSink SharedPreferences come from it) and isBtPhoneActive()
 * (SystemProperties.getBoolean("sys.qg.bt_phone_active", false)) read by
 * the collector's shouldDrop guard — every one of those bodies kept
 * VERBATIM. Boundary adapters listed: the module-graph members
 * (init/prepare/start/stop, getSourceByName, dump, message routing)
 * belong to the native-daemon wiring that never runs on the JVM host
 * and are reduced to inert shape; SystemProperties itself is the
 * scriptable registry of this slice.
 */
public class KeyManagerEngine {

    private final String TAG = "KeyManagerEngine";
    private AudioPolicyAdapter mAudioPolicy;
    private Context mContext;
    private String mKeyVendor;
    private int[] mAudioSource = {1, 2, 5};

    public KeyManagerEngine(Context context) {
        this.mKeyVendor = null;
        this.mContext = context;
        this.mKeyVendor = SystemProperties.get("ro.qg.key_vendor");
        loadAudioSource();
        if (this.mAudioPolicy == null) {
            this.mAudioPolicy = AudioPolicyAdapter.getInstance(this);
        }
    }

    public Context getContext() {
        return this.mContext;
    }

    private void loadAudioSource() {
        String str = SystemProperties.get("ro.qg.mode_audio_source");
        if (str == null || "".equals(str)) {
            return;
        }
        Log.d("KeyManagerEngine", "Audio Sources: " + str);
        String[] strArrSplit = str.split("-");
        try {
            this.mAudioSource = new int[strArrSplit.length];
            for (int i = 0; i < strArrSplit.length; i++) {
                this.mAudioSource[i] = Integer.parseInt(strArrSplit[i]);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public AudioPolicyAdapter getAudioPolicyAdapter() {
        return this.mAudioPolicy;
    }

    public int[] getAudioSource() {
        return this.mAudioSource;
    }

    public String getKeyVendor() {
        return this.mKeyVendor;
    }

    public boolean isBtPhoneActive() {
        boolean z = SystemProperties.getBoolean("sys.qg.bt_phone_active", false);
        Log.d("KeyManagerEngine", "isBtPhoneActive: " + z);
        return z;
    }
}
