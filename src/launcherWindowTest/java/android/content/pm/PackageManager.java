package android.content.pm;

import java.util.*;

import android.content.Intent;

public class PackageManager {
    public Intent getLaunchIntentForPackage(String p) {
        return new Intent("launch");
    }

    public List<ResolveInfo> queryIntentServices(Intent i, int flags) {
        return Collections.emptyList();
    }
}
