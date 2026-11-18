package com.android.vcard;

/** Synthetic descriptor fixture; not copied OEM implementation. */
public final class VCardEntry {
    private final NameData name;

    public VCardEntry(NameData name) {
        this.name = name;
    }

    public final NameData getNameData() {
        return name;
    }

    public static final class NameData {
        public String formatted, prefix, given, middle, family, suffix;

        public String getFormatted() {
            return formatted;
        }

        public String getPrefix() {
            return prefix;
        }

        public String getGiven() {
            return given;
        }

        public String getMiddle() {
            return middle;
        }

        public String getFamily() {
            return family;
        }

        public String getSuffix() {
            return suffix;
        }
    }
}
