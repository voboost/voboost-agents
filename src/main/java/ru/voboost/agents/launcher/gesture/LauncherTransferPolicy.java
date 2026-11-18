package ru.voboost.agents.launcher.gesture;

import java.util.List;

/** Extends only a live OEM allowlist; an A11 H97X denylist stays authoritative. */
public final class LauncherTransferPolicy {
    private LauncherTransferPolicy() {}

    public interface OemCheck {
        boolean admits(String packageName) throws Throwable;
    }

    public static boolean extend(
            int sdk,
            String product,
            Integer threeScreen,
            List<?> oemList,
            String packageName,
            boolean installedThirdParty,
            OemCheck original)
            throws Throwable {
        if ((sdk != 28 && sdk != 30)
                || product == null
                || product.isEmpty()
                || oemList == null
                || packageName == null
                || packageName.isEmpty()
                || !installedThirdParty
                || original == null
                || oemList.contains(packageName)) return false;
        if ("f0505h".equals(product) && (threeScreen == null || threeScreen <= 0)) return false;
        // A9 and A11 CN allow listed members. A11 RU H97X rejects every listed member,
        // while an unlisted app is already accepted by OEM. Probe the pure original predicate
        // rather than guessing semantics from SDK/product or mutating its shared list.
        for (Object item : oemList) {
            if (item instanceof String
                    && !((String) item).isEmpty()
                    && original.admits((String) item)) return true;
        }
        return false;
    }
}
