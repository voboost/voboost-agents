package android.os;

import java.util.*;

public class LocaleList {
    private final Locale[] values;

    public LocaleList(Locale... v) {
        values = v.clone();
    }

    public Locale get(int i) {
        return values[i];
    }

    public boolean isEmpty() {
        return values.length == 0;
    }

    public String toLanguageTags() {
        String s = "";
        for (Locale v : values) s += (s.isEmpty() ? "" : ",") + v.toLanguageTag();
        return s;
    }

    public boolean equals(Object o) {
        return o instanceof LocaleList && Arrays.equals(values, ((LocaleList) o).values);
    }

    public int hashCode() {
        return Arrays.hashCode(values);
    }
}
