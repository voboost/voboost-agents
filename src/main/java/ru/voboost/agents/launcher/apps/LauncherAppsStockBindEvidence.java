package ru.voboost.agents.launcher.apps;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import android.content.Context;
import android.graphics.drawable.Drawable;

import ru.voboost.agents.*;

/** Bounded observations of the owned boundary and the actual OEM resource-to-View bind. */
final class LauncherAppsStockBindEvidence {
    private static final String AGENT_ID = "launcher-apps";
    private static final int LIMIT = 64;
    private final ThreadLocal<WeakReference<Binding>> active = new ThreadLocal<>();
    private final Map<HookParam, Binding> pending = new IdentityHashMap<>();
    private final Set<String> observed = new LinkedHashSet<>();
    private final Map<Integer, Inventory> inventories = new HashMap<>();
    private long generation = Long.MIN_VALUE;
    private long sequence;
    private int inventoriesEmitted;

    private static final class Inventory {
        final String id;
        final List<Object> beans = new ArrayList<>();
        final List<Bean> values = new ArrayList<>();

        Inventory(String id) {
            this.id = id;
        }
    }

    static final class Binding {
        final String id;
        final HookParam param;
        final Object bean;
        final LauncherAppsAndroidBindingTarget target;
        final Bean before;
        final String inventoryId;
        final LauncherAppsAndroidBindingTarget.Observation targetBefore;
        Bean boundary;
        LauncherAppsAndroidBindingTarget.Observation targetBoundary;
        final List<Drawable> themed = new ArrayList<>();

        Binding(
                String id,
                HookParam param,
                Object bean,
                LauncherAppsAndroidBindingTarget target,
                Bean before,
                String inventoryId) {
            this.id = id;
            this.param = param;
            this.bean = bean;
            this.target = target;
            this.before = before;
            this.inventoryId = inventoryId;
            targetBefore = target.observe();
        }
    }

    private static final class Bean {
        final String token, packageName, resourceName;
        final int resource;

        Bean(Context context, LauncherAppsCapabilities capabilities, Object bean) throws Throwable {
            Object tokenValue = read(capabilities, "bean-get-sub-type", bean);
            Object packageValue = read(capabilities, "bean-get-package-name", bean);
            Object iconValue = read(capabilities, "bean-get-icon", bean);
            if (!(tokenValue instanceof String)
                    || ((String) tokenValue).isEmpty()
                    || !(packageValue instanceof String)
                    || !(iconValue instanceof Integer)
                    || ((Integer) iconValue) == 0) {
                throw new IllegalStateException("stock-bean-identity-unavailable");
            }
            token = (String) tokenValue;
            packageName = (String) packageValue;
            resource = (Integer) iconValue;
            resourceName = context.getResources().getResourceName(resource);
            if (token.length() > 256 || packageName.length() > 256 || resourceName.length() > 256)
                throw new IllegalStateException("stock-bean-identity-overflow");
        }

        boolean same(Bean other) {
            return other != null
                    && token.equals(other.token)
                    && packageName.equals(other.packageName)
                    && resource == other.resource
                    && resourceName.equals(other.resourceName);
        }

        private static Object read(LauncherAppsCapabilities capabilities, String key, Object bean)
                throws Throwable {
            try {
                return capabilities.method(key).invoke(bean);
            } catch (InvocationTargetException failure) {
                throw failure.getCause() == null ? failure : failure.getCause();
            }
        }
    }

    private Binding current() {
        WeakReference<Binding> reference = active.get();
        Binding binding = reference == null ? null : reference.get();
        if (binding != null && pending.get(binding.param) == binding) return binding;
        active.remove();
        return null;
    }

    synchronized boolean active(long currentGeneration) {
        if (generation != currentGeneration) {
            pending.clear();
            observed.clear();
            inventories.clear();
            inventoriesEmitted = 0;
            generation = currentGeneration;
        }
        return current() != null;
    }

    synchronized Binding begin(
            HookParam param,
            Object bean,
            long currentGeneration,
            int screenId,
            LauncherAppsAndroidBindingTarget target,
            Context context,
            LauncherAppsCapabilities capabilities,
            List<?> beans,
            LauncherAppsItemRegistry registry)
            throws Throwable {
        if (active(currentGeneration) || screenId < 0) return null;
        Bean before = new Bean(context, capabilities, bean);
        Inventory inventory =
                inventory(screenId, beans, registry, context, capabilities, bean, before);
        if (inventory == null || observed.size() >= LIMIT) return null;
        int index = -1;
        for (int at = 0; at < inventory.beans.size(); at++)
            if (inventory.beans.get(at) == bean) index = at;
        if (index < 0 || !before.same(inventory.values.get(index))) return null;
        String key = inventory.id + ":" + identity(bean);
        if (observed.contains(key)) return null;
        Binding binding =
                new Binding(
                        Long.toHexString(System.nanoTime()) + ":" + ++sequence,
                        param,
                        bean,
                        target,
                        before,
                        inventory.id);
        observed.add(key);
        AgentDiagnostics.debug(
                AGENT_ID,
                "stock.bind.identity",
                "observed",
                "bind_id",
                binding.id,
                "code_generation",
                AgentEntry.codeGenerationId(),
                "target_pid",
                android.os.Process.myPid(),
                "process",
                context.getPackageName(),
                "launcher_generation",
                currentGeneration,
                "screen_id",
                screenId,
                "contract",
                capabilities.contractId(),
                "inventory_id",
                inventory.id);
        emitBean(binding, "before", before);
        emitTarget(binding, "before", binding.targetBefore);
        return binding;
    }

    private Inventory inventory(
            int screenId,
            List<?> beans,
            LauncherAppsItemRegistry registry,
            Context context,
            LauncherAppsCapabilities capabilities,
            Object currentBean,
            Bean currentValue)
            throws Throwable {
        List<Object> stock = new ArrayList<>();
        for (Object bean : beans) if (bean != null && registry.find(bean) == null) stock.add(bean);
        Inventory previous = inventories.get(screenId);
        boolean same = previous != null && previous.beans.size() == stock.size();
        if (same) {
            for (int index = 0; index < stock.size(); index++) {
                if (previous.beans.get(index) != stock.get(index)
                        || (stock.get(index) == currentBean
                                && !previous.values.get(index).same(currentValue))) {
                    same = false;
                    break;
                }
            }
        }
        if (same) return previous;
        List<Bean> values = new ArrayList<>();
        try {
            if (stock.size() <= LIMIT)
                for (Object bean : stock)
                    values.add(
                            bean == currentBean
                                    ? currentValue
                                    : new Bean(context, capabilities, bean));
        } catch (Throwable failure) {
            invalidate(screenId, previous);
            throw failure;
        }
        invalidate(screenId, previous);
        if (stock.size() > LIMIT
                || stock.isEmpty()
                || observed.size() >= LIMIT
                || inventoriesEmitted >= LIMIT) return null;
        Inventory inventory = new Inventory(Long.toHexString(System.nanoTime()) + ":" + ++sequence);
        inventory.beans.addAll(stock);
        inventory.values.addAll(values);
        inventories.put(screenId, inventory);
        inventoriesEmitted++;
        for (int index = 0; index < inventory.beans.size(); index++) {
            Bean value = inventory.values.get(index);
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "stock.bind.inventory.item",
                    "observed",
                    "inventory_id",
                    inventory.id,
                    "index",
                    index,
                    "bean_id",
                    identity(inventory.beans.get(index)),
                    "token",
                    value.token,
                    "package_name",
                    value.packageName,
                    "icon_resource",
                    value.resource,
                    "icon_resource_name",
                    value.resourceName);
        }
        AgentDiagnostics.debug(
                AGENT_ID,
                "stock.bind.inventory",
                "observed",
                "inventory_id",
                inventory.id,
                "code_generation",
                AgentEntry.codeGenerationId(),
                "target_pid",
                android.os.Process.myPid(),
                "process",
                context.getPackageName(),
                "launcher_generation",
                generation,
                "screen_id",
                screenId,
                "contract",
                capabilities.contractId(),
                "count",
                inventory.beans.size());
        return inventory;
    }

    private void invalidate(int screenId, Inventory previous) {
        if (previous == null) return;
        inventories.remove(screenId);
        AgentDiagnostics.debug(
                AGENT_ID,
                "stock.bind.inventory",
                "invalidated",
                "inventory_id",
                previous.id,
                "screen_id",
                screenId,
                "launcher_generation",
                generation);
    }

    synchronized void boundary(
            Binding binding,
            boolean passThrough,
            Context context,
            LauncherAppsCapabilities capabilities)
            throws Throwable {
        if (binding == null) return;
        binding.boundary = new Bean(context, capabilities, binding.bean);
        binding.targetBoundary = binding.target.observe();
        emitBean(binding, "boundary", binding.boundary);
        emitTarget(binding, "boundary", binding.targetBoundary);
        if (passThrough) {
            pending.put(binding.param, binding);
            active.set(new WeakReference<>(binding));
        }
    }

    /** Runs only after the real theme getter; no resource is loaded by the observer. */
    synchronized void theme(HookParam param) {
        Binding binding = current();
        if (binding == null || param.throwable() != null) return;
        Object resource = param.arg(0);
        Object drawable = param.result();
        if (!(resource instanceof Integer)
                || ((Integer) resource) != binding.before.resource
                || !(drawable instanceof Drawable)) return;
        if (binding.themed.size() >= LIMIT) {
            cancel();
            return;
        }
        binding.themed.add((Drawable) drawable);
        AgentDiagnostics.debug(
                AGENT_ID,
                "stock.bind.theme",
                "returned",
                "bind_id",
                binding.id,
                "icon_resource",
                resource,
                "drawable_id",
                identity(drawable),
                "drawable_class",
                drawable.getClass().getName());
    }

    /** HookCallback dispatches after only after invoking the actual original backup. */
    synchronized void complete(
            HookParam param, Context context, LauncherAppsCapabilities capabilities)
            throws Throwable {
        Binding binding = current();
        if (binding == null || binding.param != param) return;
        try {
            Bean after = new Bean(context, capabilities, binding.bean);
            LauncherAppsAndroidBindingTarget.Observation targetAfter = binding.target.observe();
            emitBean(binding, "after", after);
            emitTarget(binding, "after", targetAfter);
            boolean completed = param.throwable() == null;
            boolean themeMatches = false;
            for (Drawable drawable : binding.themed)
                if (drawable == targetAfter.drawable) themeMatches = true;
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "stock.bind.complete",
                    completed ? "completed" : "failed",
                    "bind_id",
                    binding.id,
                    "boundary_unchanged",
                    binding.before.same(binding.boundary)
                            && binding.targetBefore.same(binding.targetBoundary),
                    "token_unchanged",
                    binding.before.token.equals(after.token),
                    "resource_unchanged",
                    binding.before.resource == after.resource,
                    "original_completed",
                    completed,
                    "tag_matches_bean",
                    targetAfter.itemTag == binding.bean,
                    "theme_matches_background",
                    themeMatches,
                    "managed_drawable",
                    targetAfter.drawable instanceof LauncherAppsIconDrawable);
        } finally {
            pending.remove(param);
            active.remove();
        }
    }

    synchronized void cancel() {
        Binding binding = current();
        if (binding != null) pending.remove(binding.param);
        active.remove();
    }

    synchronized void close() {
        active.remove();
        pending.clear();
        observed.clear();
        inventories.clear();
        inventoriesEmitted = 0;
        generation = Long.MIN_VALUE;
    }

    static String identity(Object value) {
        return value == null
                ? "null"
                : value.getClass().getName()
                        + "@"
                        + Integer.toHexString(System.identityHashCode(value));
    }

    private static void emitBean(Binding binding, String phase, Bean bean) {
        AgentDiagnostics.debug(
                AGENT_ID,
                "stock.bind.bean",
                phase,
                "bind_id",
                binding.id,
                "bean_id",
                identity(binding.bean),
                "token",
                bean.token,
                "package_name",
                bean.packageName,
                "icon_resource",
                bean.resource,
                "icon_resource_name",
                bean.resourceName,
                "registration",
                "oem-unregistered");
    }

    private static void emitTarget(
            Binding binding, String phase, LauncherAppsAndroidBindingTarget.Observation value) {
        AgentDiagnostics.debug(
                AGENT_ID,
                "stock.bind.target",
                phase,
                "bind_id",
                binding.id,
                "item_view",
                identity(value.item),
                "icon_view",
                identity(value.icon),
                "name_view",
                identity(value.name),
                "item_tag",
                identity(value.itemTag),
                "icon_tag",
                identity(value.iconTag),
                "drawable_id",
                identity(value.drawable),
                "drawable_class",
                value.drawable == null ? "null" : value.drawable.getClass().getName(),
                "geometry",
                value.geometry,
                "state",
                value.state,
                "label",
                value.label,
                "drawable_state",
                value.drawableState);
    }
}
