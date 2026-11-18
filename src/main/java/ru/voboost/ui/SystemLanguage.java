package ru.voboost.ui;

import java.util.Locale;

/** Resolves the observed system locale without a product-specific override. */
public final class SystemLanguage {
    private SystemLanguage() {}

    /** Process-local provider installed only after the owning agent verifies root admission. */
    public interface Availability {
        boolean supports(String language);
    }

    private static volatile Availability availability;
    private static long providerSequence;

    public static synchronized AutoCloseable registerAvailability(
            String generation, final Availability provider) {
        if (generation == null || !generation.matches("[0-9a-f]{64}") || provider == null)
            throw new IllegalArgumentException("translation-provider-input-invalid");
        if (availability != null)
            throw new IllegalStateException("translation-provider-already-owned");
        final long sequence = Math.addExact(providerSequence, 1L);
        providerSequence = sequence;
        availability = provider;
        return new AutoCloseable() {
            @Override
            public void close() {
                synchronized (SystemLanguage.class) {
                    if (providerSequence == sequence && availability == provider)
                        availability = null;
                }
            }
        };
    }

    public static boolean isTranslationAvailable(String language) {
        Availability current = availability;
        try {
            return current != null && current.supports(language);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    public static String current() {
        return resolve(Locale.getDefault());
    }

    /** Russian remains English until an admitted translation provider is available. */
    public static String resolve(Locale locale) {
        if (locale != null
                && "zh".equals(locale.getLanguage())
                && !"Hant".equals(locale.getScript())
                && !"TW".equals(locale.getCountry())
                && !"HK".equals(locale.getCountry())
                && !"MO".equals(locale.getCountry())) return "zh";
        if (locale != null && "ru".equals(locale.getLanguage()) && isTranslationAvailable("ru"))
            return "ru";
        return "en";
    }
}
