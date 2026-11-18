package ru.voboost.agents.media.popupexternalapps;

import ru.voboost.agents.*;

/** Android-free metadata normalization for the island media popup agent. */
public final class MediaPopupExternalAppsIslandMetadataPolicy {

    private MediaPopupExternalAppsIslandMetadataPolicy() {}

    /** Strip control characters and trim (metadata normalization, doc 19). */
    public static String sanitize(String value) {
        if (value == null) return "";
        StringBuilder builder = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= ' ') builder.append(c);
        }
        return builder.toString().trim();
    }

    /** Stable dedupe key of one shown track. */
    public static String trackKey(String pkg, String mediaId, String title, String artist) {
        return pkg + "|" + mediaId + "|" + title + "|" + artist;
    }
}
