package ru.voboost.agents.keyboard;

import android.content.Context;

/** Runtime lookup of QGIME resources by the active package, type, and stable resource name. */
public final class KeyboardResources {
    private KeyboardResources() {}

    public static int required(Context context, String type, String name) {
        if (context == null) throw new IllegalStateException("keyboard-resource-context-missing");
        String packageName = context.getPackageName();
        int id = context.getResources().getIdentifier(name, type, packageName);
        if (id == 0) {
            throw new IllegalStateException(
                    "keyboard-resource-missing:" + packageName + ":" + type + "/" + name);
        }
        return id;
    }

    public static int optional(Context context, String type, String name) {
        if (context == null || type == null || name == null) return 0;
        return context.getResources().getIdentifier(name, type, context.getPackageName());
    }
}
