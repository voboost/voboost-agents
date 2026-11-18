package ru.voboost.agents.font.cyrillic;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import android.graphics.Typeface;

/** Bounded provenance for exact corrected objects, never family/style equality. */
final class FontCyrillicTypefaceRegistry {
    private static final int LIMIT = 128;
    private static final List<Entry> ENTRIES = new ArrayList<>();

    static final class Entry {
        final WeakReference<Typeface> face;
        final String loader;
        final String sourceSha;
        final String outputSha;

        Entry(Typeface face, String loader, String sourceSha, String outputSha) {
            this.face = new WeakReference<>(face);
            this.loader = loader;
            this.sourceSha = sourceSha;
            this.outputSha = outputSha;
        }
    }

    private FontCyrillicTypefaceRegistry() {}

    static synchronized void remember(Typeface face, String loader, String source, String output) {
        if (face == null) return;
        for (Iterator<Entry> it = ENTRIES.iterator(); it.hasNext(); ) {
            Typeface current = it.next().face.get();
            if (current == null || current == face) it.remove();
        }
        if (ENTRIES.size() == LIMIT) ENTRIES.remove(0);
        ENTRIES.add(new Entry(face, loader, source, output));
    }

    static synchronized Entry find(Typeface face) {
        if (face == null) return null;
        for (Iterator<Entry> it = ENTRIES.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            Typeface current = entry.face.get();
            if (current == null) it.remove();
            else if (current == face) return entry;
        }
        return null;
    }

    static synchronized void clear() {
        ENTRIES.clear();
    }
}
