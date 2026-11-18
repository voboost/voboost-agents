package ru.voboost.agents.font.cyrillic;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.TypedValue;

import org.json.JSONObject;

import ru.voboost.agents.AgentCleanup;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.HookEngine;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Process-wide, in-memory replacement for the exact defective OEM semibold bytes. */
public final class FontCyrillicSemiboldFix {
    static final int OEM_FONT_BYTES = FontCyrillicPatchPlan.generated().inputBytes();
    static final String OEM_FONT_SHA256 = FontCyrillicPatchPlan.generated().inputSha256();
    private static final FontCyrillicIdentityCache<Typeface> FIXED =
            new FontCyrillicIdentityCache<>();
    private static final Map<Resources, Map<Integer, NonRaw>> NON_RAW = new WeakHashMap<>();
    private static final ThreadLocal<Boolean> RESOLVING = new ThreadLocal<>();

    private static final List<HookHandle> hooks = new ArrayList<>();
    private static volatile boolean active;
    private static volatile AgentContext runtimeContext;
    private static boolean cleanupPending;
    private static int expectedHookCount;
    private static FontCyrillicAssetFix assetFix;

    private FontCyrillicSemiboldFix() {}

    public static void start(
            AgentContext context,
            Method resourcesGetFont,
            Method typedArrayGetFont,
            Method typedArrayGetResourceId,
            Method typedArrayGetResources,
            Method assetsCreateFont,
            Method optionalOemGetter,
            FontCyrillicTypefaceFactory typefaceFactory) {
        start(
                context,
                resourcesGetFont,
                typedArrayGetFont,
                typedArrayGetResourceId,
                typedArrayGetResources,
                assetsCreateFont,
                optionalOemGetter,
                typefaceFactory,
                new HookInstaller() {
                    private final HookEngine engine = new HookEngine(FontCyrillicAgent.AGENT_ID);

                    @Override
                    public HookHandle install(Method target, HookMethod callback) {
                        return engine.hook(target, callback);
                    }
                });
    }

    /** Installs public framework loaders and, when present, the guarded OEM helper. */
    public static void start(
            AgentContext context,
            Method resourcesGetFont,
            Method typedArrayGetFont,
            Method typedArrayGetResourceId,
            Method typedArrayGetResources,
            Method optionalOemGetter,
            FontCyrillicTypefaceFactory typefaceFactory) {
        start(
                context,
                resourcesGetFont,
                typedArrayGetFont,
                typedArrayGetResourceId,
                typedArrayGetResources,
                optionalOemGetter,
                typefaceFactory,
                new HookInstaller() {
                    private final HookEngine engine = new HookEngine(FontCyrillicAgent.AGENT_ID);

                    @Override
                    public HookHandle install(Method target, HookMethod callback) {
                        return engine.hook(target, callback);
                    }
                });
    }

    static synchronized void start(
            AgentContext context,
            Method resourcesGetFont,
            Method typedArrayGetFont,
            Method typedArrayGetResourceId,
            Method typedArrayGetResources,
            Method optionalOemGetter,
            FontCyrillicTypefaceFactory typefaceFactory,
            HookInstaller installer) {
        start(
                context,
                resourcesGetFont,
                typedArrayGetFont,
                typedArrayGetResourceId,
                typedArrayGetResources,
                null,
                optionalOemGetter,
                typefaceFactory,
                installer);
    }

    static synchronized void start(
            AgentContext context,
            Method resourcesGetFont,
            Method typedArrayGetFont,
            Method typedArrayGetResourceId,
            Method typedArrayGetResources,
            Method assetsCreateFont,
            Method optionalOemGetter,
            FontCyrillicTypefaceFactory typefaceFactory,
            HookInstaller installer) {
        requireBindings(
                context,
                resourcesGetFont,
                typedArrayGetFont,
                typedArrayGetResourceId,
                typedArrayGetResources,
                typefaceFactory,
                installer);
        if (cleanupPending || !hooks.isEmpty()) {
            throw new IllegalStateException("font-hook-cleanup-pending");
        }

        FontCyrillicTypefaceRegistry.clear();
        NON_RAW.clear();
        runtimeContext = context;
        active = false;
        List<HookHandle> installed = new ArrayList<>();
        Throwable installFailure;
        try {
            logBinding("resources-get-font", resourcesGetFont);
            logBinding("typed-array-get-font", typedArrayGetFont);
            logBinding("typed-array-get-resource-id", typedArrayGetResourceId);
            logBinding("typed-array-get-resources", typedArrayGetResources);
            AgentDiagnostics.debug(
                    FontCyrillicAgent.AGENT_ID,
                    "contract.binding.optional",
                    "resolved",
                    "binding",
                    "typeface-factory",
                    "capability",
                    typefaceFactory == null ? "none" : typefaceFactory.capability());
            AgentDiagnostics.debug(
                    FontCyrillicAgent.AGENT_ID,
                    "contract.binding.optional",
                    optionalOemGetter == null ? "absent" : "resolved",
                    "binding",
                    "oem-typeface-getter",
                    "target",
                    optionalOemGetter == null ? "none" : optionalOemGetter.toString());

            installRequired(
                    installed,
                    installer,
                    resourcesGetFont,
                    resourcesCallback(context, typefaceFactory));
            installRequired(
                    installed,
                    installer,
                    typedArrayGetFont,
                    typedArrayCallback(
                            context,
                            typedArrayGetResourceId,
                            typedArrayGetResources,
                            typefaceFactory));
            FontCyrillicAssetFix installedAssetFix = null;
            if (assetsCreateFont != null) {
                installedAssetFix = new FontCyrillicAssetFix(context, typefaceFactory);
                installRequired(
                        installed, installer, assetsCreateFont, installedAssetFix.callback());
            }
            if (optionalOemGetter != null) {
                installRequired(
                        installed,
                        installer,
                        optionalOemGetter,
                        oemCallback(context, typefaceFactory));
            }

            hooks.addAll(installed);
            expectedHookCount = installed.size();
            active = true;
            assetFix = installedAssetFix;
            if (assetFix != null) assetFix.activate();
            cleanupPending = false;
            AgentDiagnostics.info(
                    FontCyrillicAgent.AGENT_ID,
                    "hook.install.transaction",
                    "committed",
                    "hook_count",
                    installed.size(),
                    "oem_guard_hook",
                    optionalOemGetter != null);
            return;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            installFailure = failure;
        }

        active = false;
        runtimeContext = null;
        expectedHookCount = 0;
        Throwable cleanupFailure = rollback(installed);
        if (!installed.isEmpty()) {
            hooks.addAll(installed);
            cleanupPending = true;
        }
        if (cleanupFailure != null) installFailure.addSuppressed(cleanupFailure);
        logFailure("hook.install.transaction", "rolled-back", installFailure);
        if (installFailure instanceof RuntimeException) {
            throw (RuntimeException) installFailure;
        }
        throw new IllegalStateException("font-hook-install-failed", installFailure);
    }

    public static synchronized void stop() {
        active = false;
        if (assetFix != null) assetFix.deactivate();
        FontCyrillicTypefaceRegistry.clear();
        NON_RAW.clear();
        runtimeContext = null;
        RESOLVING.remove();
        int cachedEntries = FIXED.size();
        FIXED.clear();
        AgentDiagnostics.debug(
                FontCyrillicAgent.AGENT_ID,
                "hook.stop",
                "requested",
                "hook_count",
                hooks.size(),
                "cache_entries",
                cachedEntries);

        Throwable cleanupFailure = rollback(hooks);
        if (assetFix != null) {
            try {
                assetFix.stop();
                assetFix = null;
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                if (cleanupFailure == null) cleanupFailure = failure;
                else cleanupFailure.addSuppressed(failure);
            }
        }
        expectedHookCount = 0;
        cleanupPending = !hooks.isEmpty() || assetFix != null;
        if (cleanupFailure != null) {
            logFailure(
                    "hook.stop",
                    "cleanup-pending",
                    cleanupFailure,
                    "remaining_hooks",
                    hooks.size());
            if (cleanupFailure instanceof RuntimeException) {
                throw (RuntimeException) cleanupFailure;
            }
            throw new IllegalStateException("font-hook-cleanup-pending", cleanupFailure);
        }
        AgentDiagnostics.info(
                FontCyrillicAgent.AGENT_ID,
                "hook.stop",
                "complete",
                "cache_entries_cleared",
                cachedEntries);
    }

    static synchronized boolean installed() {
        if (!active || cleanupPending || hooks.size() != expectedHookCount) return false;
        for (HookHandle hook : hooks) {
            if (hook == null || !hook.installed()) return false;
        }
        return expectedHookCount >= 2;
    }

    private static HookMethod resourcesCallback(
            final AgentContext owner, final FontCyrillicTypefaceFactory typefaceFactory) {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) {
                Resources resources =
                        param.thiz() instanceof Resources ? (Resources) param.thiz() : null;
                Integer id = param.arg(0);
                replaceFromCallback(
                        param, resources, id, owner, typefaceFactory, "resources-get-font");
            }
        };
    }

    private static HookMethod typedArrayCallback(
            final AgentContext owner,
            final Method getResourceId,
            final Method getResources,
            final FontCyrillicTypefaceFactory typefaceFactory) {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) {
                if (!isActiveOwner(owner) || resolving()) return;
                if (param.throwable() != null) {
                    AgentDiagnostics.debug(
                            FontCyrillicAgent.AGENT_ID,
                            "font.callback.typed-array",
                            "stock-threw",
                            "error_type",
                            AgentDiagnostics.failureClass(param.throwable()));
                    return;
                }
                Object typedArray = param.thiz();
                Integer index = param.arg(0);
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.callback.typed-array",
                        "received",
                        "index",
                        index,
                        "has_receiver",
                        typedArray != null,
                        "has_stock_result",
                        param.result() instanceof Typeface);
                if (typedArray == null || index == null) return;
                try {
                    Integer id = (Integer) getResourceId.invoke(typedArray, index, 0);
                    Resources resources = (Resources) getResources.invoke(typedArray);
                    AgentDiagnostics.debug(
                            FontCyrillicAgent.AGENT_ID,
                            "font.callback.typed-array",
                            "resource-derived",
                            "index",
                            index,
                            "resource_id",
                            id,
                            "has_resources",
                            resources != null);
                    replaceFromCallback(
                            param, resources, id, owner, typefaceFactory, "typed-array-get-font");
                } catch (Throwable failure) {
                    Throwable cause = invocationCause(failure);
                    AgentContractFailures.rethrowIfFatal(cause);
                    logFailure(
                            "font.callback.typed-array", "stock-fallback", cause, "index", index);
                }
            }
        };
    }

    private static HookMethod oemCallback(
            final AgentContext owner, final FontCyrillicTypefaceFactory typefaceFactory) {
        return new HookMethod() {
            @Override
            protected void after(HookParam param) {
                try {
                    Context context = param.arg(0);
                    Resources resources = context == null ? null : context.getResources();
                    replaceFromCallback(
                            param,
                            resources,
                            param.<Integer>arg(1),
                            owner,
                            typefaceFactory,
                            "oem-typeface-getter");
                } catch (Throwable failure) {
                    AgentContractFailures.rethrowIfFatal(failure);
                    logFailure("font.callback.oem", "stock-fallback", failure);
                }
            }
        };
    }

    private static void replaceFromCallback(
            HookParam param,
            Resources resources,
            Integer id,
            AgentContext owner,
            FontCyrillicTypefaceFactory typefaceFactory,
            String hookName) {
        AgentDiagnostics.debug(
                FontCyrillicAgent.AGENT_ID,
                "font.callback",
                "received",
                "hook",
                hookName,
                "resource_id",
                id,
                "has_resources",
                resources != null,
                "has_stock_result",
                param.result() instanceof Typeface,
                "recursion_guard",
                resolving());
        if (!isActiveOwner(owner) || resolving()) return;
        if (param.throwable() != null) {
            AgentDiagnostics.debug(
                    FontCyrillicAgent.AGENT_ID,
                    "font.callback.result",
                    "stock-threw",
                    "hook",
                    hookName,
                    "error_type",
                    AgentDiagnostics.failureClass(param.throwable()));
            return;
        }
        RESOLVING.set(Boolean.TRUE);
        try {
            Resolution resolution =
                    fixedTypeface(
                            resources,
                            id,
                            param.result() instanceof Typeface ? (Typeface) param.result() : null,
                            owner,
                            typefaceFactory);
            if (resolution.fixed && resolution.value != null && isActiveOwner(owner)) {
                param.setResult(resolution.value);
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.callback.result",
                        "replaced",
                        "hook",
                        hookName,
                        "resource_id",
                        id);
            } else {
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.callback.result",
                        "stock",
                        "hook",
                        hookName,
                        "resource_id",
                        id);
            }
        } finally {
            RESOLVING.remove();
        }
    }

    private static Resolution fixedTypeface(
            Resources resources,
            Integer id,
            Typeface original,
            AgentContext callbackOwner,
            FontCyrillicTypefaceFactory typefaceFactory) {
        AgentDiagnostics.debug(
                FontCyrillicAgent.AGENT_ID,
                "font.qualify",
                "requested",
                "resource_id",
                id,
                "has_resources",
                resources != null);
        if (!shouldAttemptResolution(resources, id)) return Resolution.stock();

        synchronized (FontCyrillicSemiboldFix.class) {
            if (!isActiveOwner(callbackOwner)) return Resolution.stock();
            Map<Integer, NonRaw> rejected = NON_RAW.get(resources);
            NonRaw previous = rejected == null ? null : rejected.get(id);
            NonRaw currentResource = previous == null ? null : NonRaw.capture(resources, id);
            if (currentResource != null && currentResource.same(previous)) {
                return Resolution.stock();
            }
            if (rejected != null) rejected.remove(id);
            String breakerKey = "resource-id#" + id;
            String resourceKey = "resource-id#" + id;
            try {
                String qualifiedIdentity = FIXED.qualifiedIdentity(resources, resourceKey);
                byte[] currentBytes = null;
                if (qualifiedIdentity != null) {
                    FontCyrillicIdentityCache.LookupDecision<Typeface> qualified =
                            FIXED.lookup(
                                    resources,
                                    qualifiedIdentity,
                                    original,
                                    SystemClock.elapsedRealtime());
                    AgentDiagnostics.debug(
                            FontCyrillicAgent.AGENT_ID,
                            "font.cache.qualified",
                            qualified.attempt
                                    ? "value-collected"
                                    : qualified.fixed ? "fixed-hit" : "stock-hit",
                            "resource_id",
                            id);
                    // review-069 R5: a byte-qualified identity is NEVER
                    // authoritative — the resource table can swap the
                    // bytes under the SAME id across a qualifier change
                    // (raw/ vs raw-ru/). A qualified hit (stock or fixed)
                    // is honored ONLY after re-reading the current bytes
                    // and confirming they still hash to the recorded
                    // identity; otherwise the full read path below runs
                    // with the fresh bytes and the stale identity is
                    // replaced by retainIdentity/putQualifiedIdentity.
                    // The re-read also keeps the explicit read counter of
                    // the owner honest: bytes are observed per resolution.
                    if (!qualified.attempt) {
                        FontRead qualifiedRead =
                                readBoundedFont(FontCyrillicReadDiagnostics.open(resources, id));
                        if (qualifiedRead.bytes == null) return Resolution.stock();
                        String currentKey = identityCacheKey(resourceKey, qualifiedRead.bytes);
                        if (currentKey.equals(qualifiedIdentity)) {
                            return qualified.fixed && qualified.value != null
                                    ? Resolution.fixed(qualified.value)
                                    : Resolution.stock();
                        }
                        currentBytes = qualifiedRead.bytes;
                    }
                }
                FontCyrillicIdentityCache.LookupDecision<Typeface> breakerDecision =
                        FIXED.lookupTransient(
                                resources, breakerKey, original, SystemClock.elapsedRealtime());
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.breaker",
                        breakerDecision.attempt ? "attempt" : "suppressed",
                        "resource_id",
                        id);
                if (!breakerDecision.attempt) return Resolution.stock();

                FontRead sourceRead =
                        currentBytes != null
                                ? new FontRead(currentBytes, currentBytes.length)
                                : readBoundedFont(FontCyrillicReadDiagnostics.open(resources, id));
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.read",
                        "complete",
                        "resource_id",
                        id,
                        "bytes",
                        sourceRead.observedBytes,
                        "within_size_bound",
                        sourceRead.bytes != null);
                if (sourceRead.bytes == null) return Resolution.stock();

                byte[] source = sourceRead.bytes;
                String cacheKey = identityCacheKey(resourceKey, source);
                FIXED.retainIdentity(resources, resourceKey, cacheKey);
                FIXED.putQualifiedIdentity(resources, resourceKey, cacheKey);
                FontCyrillicIdentityCache.LookupDecision<Typeface> cached =
                        FIXED.lookup(resources, cacheKey, original, SystemClock.elapsedRealtime());
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.cache",
                        cached.attempt ? "miss" : cached.fixed ? "fixed-hit" : "stock-hit",
                        "resource_id",
                        id);
                if (!cached.attempt) {
                    return cached.fixed && cached.value != null
                            ? Resolution.fixed(cached.value)
                            : Resolution.stock();
                }

                boolean exactInput = FontCyrillicPatchPlan.matchesInput(source);
                AgentDiagnostics.debug(
                        FontCyrillicAgent.AGENT_ID,
                        "font.identity",
                        exactInput ? "matched" : "unknown",
                        "resource_id",
                        id,
                        "bytes",
                        source.length,
                        "expected_bytes",
                        OEM_FONT_BYTES,
                        "expected_sha256",
                        OEM_FONT_SHA256);
                if (!exactInput) {
                    FIXED.putStock(resources, cacheKey);
                    FIXED.putQualifiedIdentity(resources, resourceKey, cacheKey);
                    return Resolution.stock();
                }

                FontCyrillicTrueTypeAdvanceFix.Result structural =
                        FontCyrillicTrueTypeAdvanceFix.patch(source);
                if (!structural.changed()
                        || structural.glyphsPatched != 63
                        || structural.bytes == source) {
                    throw new IllegalStateException(
                            "font-structural-precheck-failed:" + structural.reason);
                }
                byte[] patched = FontCyrillicPatchPlan.apply(source);
                if (!FontCyrillicPatchPlan.generated().matchesOutput(patched)
                        || !Arrays.equals(patched, structural.bytes)
                        || FontCyrillicTrueTypeAdvanceFix.patch(patched).changed()) {
                    throw new IllegalStateException("font-structural-postcheck-failed");
                }
                Typeface fixed = typefaceFactory.create(patched, cacheDir(callbackOwner));
                if (fixed == null) {
                    throw new IllegalStateException("typeface factory returned null");
                }
                if (!isActiveOwner(callbackOwner)) return Resolution.stock();
                FontCyrillicTypefaceRegistry.remember(
                        fixed,
                        "resource-semibold",
                        FontCyrillicPatchPlan.generated().inputSha256(),
                        FontCyrillicPatchPlan.generated().outputSha256());
                FIXED.putFixed(resources, cacheKey, fixed);
                FIXED.putQualifiedIdentity(resources, resourceKey, cacheKey);
                FIXED.clearTransientFailure(resources, breakerKey);
                callbackOwner.clearFault("font-patch");
                AgentDiagnostics.info(
                        FontCyrillicAgent.AGENT_ID,
                        "font.patch",
                        "applied",
                        "resource_id",
                        id,
                        "glyphs_patched",
                        structural.glyphsPatched);
                return Resolution.fixed(fixed);
            } catch (Throwable failure) {
                Throwable cause = invocationCause(failure);
                AgentContractFailures.rethrowIfFatal(cause);
                // Framework string/font-family references cannot be opened raw.
                // Remember the rejection for this resource generation without spending
                // the font patch failure budget or disabling a successfully patched font.
                if (cause instanceof android.content.res.Resources.NotFoundException) {
                    Map<Integer, NonRaw> values = NON_RAW.get(resources);
                    if (values == null) {
                        values = new HashMap<>();
                        NON_RAW.put(resources, values);
                    }
                    values.put(
                            id,
                            currentResource == null
                                    ? NonRaw.capture(resources, id)
                                    : currentResource);
                    AgentDiagnostics.debug(
                            FontCyrillicAgent.AGENT_ID,
                            "font.patch",
                            "not-a-raw-resource",
                            "resource_id",
                            id);
                    return Resolution.stock();
                }
                FontCyrillicIdentityCache.FailureState breaker =
                        rememberTransientFailureIfActive(
                                callbackOwner,
                                resources,
                                breakerKey,
                                SystemClock.elapsedRealtime());
                if (breaker == null) return Resolution.stock();
                logFailure(
                        "font.patch",
                        breaker.exhausted ? "failure-budget-exhausted" : "retryable-failure",
                        cause,
                        "resource_id",
                        id,
                        "failure_attempt",
                        breaker.failures,
                        "failure_budget",
                        breaker.maxFailures,
                        "retry_delay_ms",
                        breaker.retryDelayMs,
                        "breaker_open",
                        breaker.exhausted);
                if (breaker.exhausted) {
                    active = false;
                    if (assetFix != null) assetFix.deactivate();
                    runtimeContext = null;
                    reportTerminalFault(
                            callbackOwner,
                            "font-patch",
                            "font-cyrillic-breaker-exhausted",
                            cause,
                            breaker.failures,
                            breaker.maxFailures,
                            breaker.retryDelayMs);
                } else {
                    callbackOwner.reportRetryableFault(
                            "font-patch",
                            "font-cyrillic-patch-retryable",
                            faultDetails(
                                    cause,
                                    breaker.failures,
                                    breaker.maxFailures,
                                    breaker.retryDelayMs));
                }
                return Resolution.stock();
            }
        }
    }

    /** Negative decisions expire when configuration, asset owner or resolved value changes. */
    private static final class NonRaw {
        final Configuration configuration;
        final AssetManager assets;
        final String value;

        NonRaw(Resources resources, String value) {
            configuration = new Configuration(resources.getConfiguration());
            assets = resources.getAssets();
            this.value = value;
        }

        static NonRaw capture(Resources resources, int id) {
            TypedValue value = new TypedValue();
            String identity;
            try {
                resources.getValue(id, value, true);
                identity =
                        value.type
                                + ":"
                                + value.data
                                + ":"
                                + value.assetCookie
                                + ":"
                                + value.resourceId
                                + ":"
                                + value.changingConfigurations
                                + ":"
                                + value.density
                                + ":"
                                + value.string;
            } catch (Resources.NotFoundException absent) {
                identity = "missing";
            }
            return new NonRaw(resources, identity);
        }

        boolean same(NonRaw previous) {
            return previous != null
                    && assets == previous.assets
                    && configuration.equals(previous.configuration)
                    && value.equals(previous.value);
        }
    }

    /** Font eligibility is byte-based; the resource ID is only a bounded lookup key. */
    static boolean shouldAttemptResolution(Object resources, Integer id) {
        return resources != null && id != null && id != 0;
    }

    static synchronized FontCyrillicIdentityCache.FailureState rememberTransientFailureIfActive(
            AgentContext callbackOwner, Object owner, String key, long nowMs) {
        if (!isActiveOwner(callbackOwner)) return null;
        return FIXED.putTransientFailure(owner, key, nowMs);
    }

    static String identityCacheKey(String resourceKey, byte[] bytes) {
        if (resourceKey == null || bytes == null) {
            throw new IllegalArgumentException("font-cache-identity-required");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder identity = new StringBuilder(digest.length * 2);
            for (byte value : digest) identity.append(String.format("%02x", value & 0xff));
            return resourceKey + ":bytes=" + bytes.length + ":sha256=" + identity;
        } catch (Exception failure) {
            throw new IllegalStateException("font-cache-sha256-unavailable", failure);
        }
    }

    private static void requireBindings(
            AgentContext context,
            Method resourcesGetFont,
            Method typedArrayGetFont,
            Method typedArrayGetResourceId,
            Method typedArrayGetResources,
            FontCyrillicTypefaceFactory typefaceFactory,
            HookInstaller installer) {
        if (context == null
                || resourcesGetFont == null
                || typedArrayGetFont == null
                || typedArrayGetResourceId == null
                || typedArrayGetResources == null
                || typefaceFactory == null
                || installer == null) {
            throw new IllegalArgumentException("font-agent-contract-binding-required");
        }
    }

    private static void installRequired(
            List<HookHandle> installed,
            HookInstaller installer,
            Method target,
            HookMethod callback) {
        HookHandle handle = installer.install(target, callback);
        if (handle == null || !handle.installed()) {
            throw new IllegalStateException("font-hook-not-installed:" + target);
        }
        installed.add(handle);
        AgentDiagnostics.debug(
                FontCyrillicAgent.AGENT_ID,
                "hook.install.step",
                "installed",
                "target",
                target.toString(),
                "ordinal",
                installed.size() - 1);
    }

    /** Unhooks in reverse order and retains only handles whose cleanup failed. */
    private static Throwable rollback(List<HookHandle> installed) {
        Throwable first = null;
        for (int index = installed.size() - 1; index >= 0; index--) {
            HookHandle handle = installed.get(index);
            try {
                AgentCleanup.unhook(handle);
                installed.remove(index);
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                if (first == null) first = failure;
                else first.addSuppressed(failure);
            }
        }
        return first;
    }

    private static boolean isActiveOwner(AgentContext owner) {
        return active && owner != null && runtimeContext == owner;
    }

    private static boolean resolving() {
        return Boolean.TRUE.equals(RESOLVING.get());
    }

    private static FontRead readBoundedFont(InputStream input) throws Exception {
        try (InputStream source = input;
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            FontCyrillicReadDiagnostics.readFrontier(source, "enter", null);
            try {
                byte[] buffer = new byte[8192];
                int total = 0;
                int read;
                while ((read = source.read(buffer)) >= 0) {
                    if (read == 0) continue;
                    total += read;
                    if (total > FontCyrillicTrueTypeAdvanceFix.MAX_FONT_BYTES) {
                        FontCyrillicReadDiagnostics.readFrontier(source, "returned", null);
                        return new FontRead(null, total);
                    }
                    output.write(buffer, 0, read);
                }
                FontCyrillicReadDiagnostics.readFrontier(source, "returned", null);
                return new FontRead(output.toByteArray(), total);
            } catch (Exception | Error failure) {
                FontCyrillicReadDiagnostics.readFrontier(source, "failure", failure);
                throw failure;
            }
        }
    }

    private static Throwable invocationCause(Throwable failure) {
        if (failure instanceof InvocationTargetException
                && ((InvocationTargetException) failure).getCause() != null) {
            return ((InvocationTargetException) failure).getCause();
        }
        return failure;
    }

    private static void reportTerminalFault(
            AgentContext owner,
            String key,
            String reason,
            Throwable failure,
            int attempt,
            int maxAttempts,
            long retryDelayMs) {
        if (owner == null) return;
        owner.reportTerminalFault(
                key, reason, faultDetails(failure, attempt, maxAttempts, retryDelayMs));
    }

    private static JSONObject faultDetails(
            Throwable failure, int attempt, int maxAttempts, long retryDelayMs) {
        JSONObject details = new JSONObject();
        try {
            if (failure != null) {
                details.put("exception", AgentDiagnostics.failureClass(failure));
                details.put("message", AgentDiagnostics.failureMessage(failure));
            }
            if (attempt > 0) details.put("failureAttempt", attempt);
            if (maxAttempts > 0) details.put("failureMaxAttempts", maxAttempts);
            if (retryDelayMs > 0) details.put("retryDelayMs", retryDelayMs);
        } catch (Throwable ignored) {
            AgentContractFailures.rethrowIfFatal(ignored);
        }
        return details;
    }

    /** Private agent-owned scratch directory for the FD-backed capability. */
    private static java.io.File cacheDir(AgentContext context) {
        try {
            return context.androidContext().getCacheDir();
        } catch (Throwable unavailable) {
            return null;
        }
    }

    private static void logBinding(String name, Object target) {
        AgentDiagnostics.debug(
                FontCyrillicAgent.AGENT_ID,
                "contract.binding.use",
                "resolved",
                "binding",
                name,
                "target",
                target.toString());
    }

    private static final class FontRead {
        final byte[] bytes;
        final int observedBytes;

        FontRead(byte[] bytes, int observedBytes) {
            this.bytes = bytes;
            this.observedBytes = observedBytes;
        }
    }

    private static final class Resolution {
        final boolean fixed;
        final Typeface value;

        private Resolution(boolean fixed, Typeface value) {
            this.fixed = fixed;
            this.value = value;
        }

        static Resolution stock() {
            return new Resolution(false, null);
        }

        static Resolution fixed(Typeface value) {
            return new Resolution(true, value);
        }
    }

    interface HookInstaller {
        HookHandle install(Method target, HookMethod callback);
    }

    private static void logFailure(String event, String outcome, Throwable failure) {
        logFailure(event, outcome, failure, new Object[0]);
    }

    private static void logFailure(
            String event, String outcome, Throwable failure, Object... leadingFields) {
        int leadingLength = leadingFields == null ? 0 : leadingFields.length;
        Object[] fields = new Object[leadingLength + 6];
        if (leadingLength > 0) System.arraycopy(leadingFields, 0, fields, 0, leadingLength);
        fields[leadingLength] = "error_type";
        fields[leadingLength + 1] = AgentDiagnostics.failureClass(failure);
        fields[leadingLength + 2] = "error_message";
        fields[leadingLength + 3] = AgentDiagnostics.failureMessage(failure);
        fields[leadingLength + 4] = "stack";
        fields[leadingLength + 5] = AgentDiagnostics.failureStack(failure);
        AgentDiagnostics.error(FontCyrillicAgent.AGENT_ID, event, outcome, fields);
    }
}
