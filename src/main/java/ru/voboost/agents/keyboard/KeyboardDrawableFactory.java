package ru.voboost.agents.keyboard;

import java.util.HashMap;
import java.util.Map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Base64;

import org.json.JSONObject;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.reflect.Reflect;

/**
 * Decodes generated base64 PNG icons into {@link BitmapDrawable}s keyed by
 * resource name.
 *
 * <p>The icon-config schema is {@code { drawable: { name: "<base64 PNG>" } }};
 * an empty-string value means "unused variant" and is skipped. The {@link Base64}/{@link BitmapFactory}/{@link BitmapDrawable}
 * types are on the bootstrap classpath (android.jar).
 *
 * <p>Every step is wrapped so an unavailable OEM contract or malformed icon is
 * reported and omitted; the owning keyboard agent rejects an incomplete
 * required icon set before activation.
 */
public final class KeyboardDrawableFactory {
    /** JSON key of the icon-name&rarr;base64 map inside the icon config. */
    private static final String KEY_DRAWABLE = "drawable";

    private final Reflect reflect;
    private final String agentId;

    public KeyboardDrawableFactory(Reflect reflect, String agentId) {
        this.reflect = reflect;
        this.agentId = agentId;
    }

    /**
     * Decode every requested icon from the config.
     *
     * @param config the parsed icon-config document, or {@code null}.
     * @param context the host application {@link Context} (for {@link BitmapDrawable}'s
     *     {@link android.content.res.Resources} reference).
     * @param names the config names to extract (e.g.
     *     {@link KeyboardConstants#EN_INPUT_METHOD_NAME}). Names absent from the
     *     config or set to an empty string are skipped.
     * @return a defensive, possibly-empty map of config name to drawable.
     */
    public Map<String, Drawable> createDrawableIcons(
            JSONObject config, Context context, String[] names) {
        Map<String, Drawable> out = new HashMap<>();
        if (config == null || context == null || names == null) {
            AgentDiagnostics.debug(
                    agentId,
                    "icons.create",
                    "input-unavailable",
                    "config_available",
                    config != null,
                    "context_available",
                    context != null,
                    "names_available",
                    names != null);
            return out;
        }
        JSONObject drawable;
        try {
            drawable = config.optJSONObject(KEY_DRAWABLE);
        } catch (Throwable t) {
            reportFailure("icons.config-read", t);
            return out;
        }
        if (drawable == null) {
            AgentDiagnostics.debug(agentId, "icons.create", "drawable-section-unavailable");
            return out;
        }

        for (String name : names) {
            if (name == null) {
                AgentDiagnostics.debug(agentId, "icon.create", "name-unavailable");
                continue;
            }
            if (!drawable.has(name)) {
                AgentDiagnostics.debug(
                        agentId, "icon.create", "config-entry-unavailable", "icon", name);
                continue;
            }
            Object raw;
            try {
                raw = drawable.get(name);
            } catch (Throwable t) {
                reportFailure("icon.config-read", t, "icon", name);
                continue;
            }
            // An empty string marks an unused icon variant.
            if (raw == null || (raw instanceof String && ((String) raw).isEmpty())) {
                AgentDiagnostics.debug(agentId, "icon.create", "config-entry-empty", "icon", name);
                continue;
            }
            if (!(raw instanceof String)) {
                AgentDiagnostics.debug(
                        agentId,
                        "icon.create",
                        "config-entry-invalid",
                        "icon",
                        name,
                        "value_type",
                        raw.getClass().getName());
                continue;
            }

            Drawable icon = decodeBase64Drawable((String) raw, context, name);
            if (icon != null) {
                out.put(name, icon);
                AgentDiagnostics.debug(agentId, "icon.create", "created", "icon", name);
            }
        }
        AgentDiagnostics.debug(
                agentId,
                "icons.create",
                "completed",
                "requested_count",
                names.length,
                "created_count",
                out.size());
        return out;
    }

    /** Resolve the {@link Base64#DEFAULT} constant without a compile-time link. */
    private int base64DefaultFlag() {
        try {
            Class<?> base64 = reflect.use("android.util.Base64");
            if (base64 == null) {
                AgentDiagnostics.debug(agentId, "base64.flag-resolve", "target-unavailable");
                return 0;
            }
            Integer flag = reflect.getStaticField(base64, "DEFAULT");
            if (flag == null) {
                AgentDiagnostics.debug(agentId, "base64.flag-resolve", "field-unavailable");
                return 0;
            }
            AgentDiagnostics.debug(agentId, "base64.flag-resolve", "resolved", "value", flag);
            return flag;
        } catch (Throwable t) {
            reportFailure("base64.flag-resolve", t);
            return 0;
        }
    }

    /** Decode a base64 PNG string into a {@link BitmapDrawable}. */
    private Drawable decodeBase64Drawable(String base64, Context context, String name) {
        try {
            byte[] bytes = Base64.decode(base64, base64DefaultFlag());
            if (bytes == null) {
                reportFailure(
                        "icon.decode",
                        "bitmap-bytes-unavailable",
                        "Base64.decode returned null",
                        "icon",
                        name);
                return null;
            }
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bmp == null) {
                reportFailure(
                        "icon.decode",
                        "bitmap-unavailable",
                        "BitmapFactory.decodeByteArray returned null",
                        "icon",
                        name);
                return null;
            }
            return new BitmapDrawable(context.getResources(), bmp);
        } catch (Throwable t) {
            reportFailure("icon.decode", t, "icon", name);
            return null;
        }
    }

    private void reportFailure(String event, Throwable failure, Object... fields) {
        Object[] diagnostics = new Object[fields.length + 6];
        System.arraycopy(fields, 0, diagnostics, 0, fields.length);
        int offset = fields.length;
        diagnostics[offset] = "error_type";
        diagnostics[offset + 1] = AgentDiagnostics.failureClass(failure);
        diagnostics[offset + 2] = "error_message";
        diagnostics[offset + 3] = AgentDiagnostics.failureMessage(failure);
        diagnostics[offset + 4] = "stack";
        diagnostics[offset + 5] = AgentDiagnostics.failureStack(failure);
        AgentDiagnostics.error(agentId, event, "failed", diagnostics);
    }

    private void reportFailure(
            String event, String errorType, String errorMessage, Object... fields) {
        Object[] diagnostics = new Object[fields.length + 6];
        System.arraycopy(fields, 0, diagnostics, 0, fields.length);
        int offset = fields.length;
        diagnostics[offset] = "error_type";
        diagnostics[offset + 1] = errorType;
        diagnostics[offset + 2] = "error_message";
        diagnostics[offset + 3] = errorMessage;
        diagnostics[offset + 4] = "stack";
        diagnostics[offset + 5] = "no-frames";
        AgentDiagnostics.error(agentId, event, "failed", diagnostics);
    }
}
