package ru.voboost.agents.font.cyrillic;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;

import android.content.res.AssetManager;
import android.graphics.Typeface;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Repairs the byte-qualified OEM regular asset and its existing SERIF alias. */
final class FontCyrillicAssetFix {
    static final String REGULAR_ASSET = "font/regular.ttf";
    private final AgentContext owner;
    private final FontCyrillicTypefaceFactory factory;
    private WeakReference<AssetManager> cachedAssets = new WeakReference<>(null);
    private WeakReference<Typeface> cachedFixed = new WeakReference<>(null);
    private final Map<Typeface, Typeface> aliases = new WeakHashMap<>();
    private volatile boolean active;
    private final Field aliasField;

    FontCyrillicAssetFix(AgentContext owner, FontCyrillicTypefaceFactory factory) {
        this(owner, factory, null);
    }

    FontCyrillicAssetFix(
            AgentContext owner, FontCyrillicTypefaceFactory factory, Field aliasField) {
        this.owner = owner;
        this.factory = factory;
        this.aliasField = aliasField;
    }

    private Field serifField() throws Exception {
        Field serif = aliasField != null ? aliasField : Typeface.class.getDeclaredField("SERIF");
        serif.setAccessible(true);
        return serif;
    }

    HookMethod callback() {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) {
                handle(param);
            }
        };
    }

    private synchronized void handle(HookParam param) {
        if (!active || param.throwable() != null || !(param.result() instanceof Typeface)) return;
        AssetManager assets = param.arg(0);
        String path = param.arg(1);
        if (assets == null || !REGULAR_ASSET.equals(path)) return;
        try {
            Typeface fixed = resolve(assets);
            if (fixed == null || !active) return;
            rememberAlias((Typeface) param.result(), fixed);
            param.setResult(fixed);
        } catch (Throwable failure) {
            stockFallback(failure);
        }
    }

    /** Runs with this callback disabled, so comparison uses the genuine stock asset Typeface. */
    synchronized void activate() {
        try {
            AssetManager assets = owner.androidContext().getAssets();
            Typeface fixed = resolve(assets);
            if (fixed != null) {
                Typeface stock = Typeface.createFromAsset(assets, REGULAR_ASSET);
                Field serif = serifField();
                Typeface current = (Typeface) serif.get(null);
                if (sameTypeface(current, stock)) {
                    rememberAlias(current, fixed);
                    serif.set(null, fixed);
                    AgentDiagnostics.info(
                            FontCyrillicAgent.AGENT_ID, "font.asset.alias", "replaced");
                }
            }
        } catch (Throwable failure) {
            stockFallback(failure);
        }
        active = true;
    }

    synchronized void deactivate() {
        active = false;
    }

    synchronized void stop() throws Exception {
        deactivate();
        if (!aliases.isEmpty()) {
            Field serif = serifField();
            Object current = serif.get(null);
            for (Map.Entry<Typeface, Typeface> alias : aliases.entrySet()) {
                if (current == alias.getKey()) {
                    serif.set(null, alias.getValue());
                    break;
                }
            }
        }
        aliases.clear();
        cachedAssets.clear();
        cachedFixed.clear();
    }

    private synchronized Typeface resolve(AssetManager assets) throws Exception {
        byte[] bytes;
        try (InputStream input = assets.open(REGULAR_ASSET);
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) continue;
                total += read;
                if (total > FontCyrillicTrueTypeAdvanceFix.MAX_FONT_BYTES) return null;
                output.write(buffer, 0, read);
            }
            bytes = output.toByteArray();
        }
        // Requalify even a live cache hit: an AssetManager may acquire a different source.
        if (!FontCyrillicRegularFix.matchesInput(bytes)) return null;
        Typeface cached = cachedAssets.get() == assets ? cachedFixed.get() : null;
        if (cached != null) return cached;
        byte[] corrected = FontCyrillicRegularFix.patch(bytes);
        Typeface fixed = factory.create(corrected, owner.androidContext().getCacheDir());
        if (fixed == null) throw new IllegalStateException("regular-font-factory-returned-null");
        FontCyrillicTypefaceRegistry.remember(
                fixed,
                "asset-regular",
                FontCyrillicRegularFix.INPUT_SHA256,
                FontCyrillicRegularFix.OUTPUT_SHA256);
        cachedAssets = new WeakReference<>(assets);
        cachedFixed = new WeakReference<>(fixed);
        AgentDiagnostics.info(
                FontCyrillicAgent.AGENT_ID, "font.asset.patch", "applied", "glyphs_patched", 64);
        return fixed;
    }

    private synchronized void rememberAlias(Typeface stock, Typeface fixed) {
        if (!aliases.containsKey(fixed)) aliases.put(fixed, stock);
    }

    static boolean sameTypeface(Typeface current, Typeface stock) {
        return current != null && stock != null && current.equals(stock);
    }

    private static void stockFallback(Throwable failure) {
        AgentContractFailures.rethrowIfFatal(failure);
        if (failure instanceof FileNotFoundException) return;
        AgentDiagnostics.debug(
                FontCyrillicAgent.AGENT_ID,
                "font.asset",
                "stock-fallback",
                "error_type",
                AgentDiagnostics.failureClass(failure));
    }
}
